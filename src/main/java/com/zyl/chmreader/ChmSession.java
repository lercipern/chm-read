/*
 * CHM Reader
 * Author: Yolo Zhang
 * Copyright (c) 2026 Yolo Zhang
 * SPDX-License-Identifier: GPL-3.0-only OR LicenseRef-CHM-Reader-Commercial
 * License: https://www.gnu.org/licenses/gpl-3.0.html
 *
 * This software is dual-licensed under GPL-3.0-only or a commercial license.
 * Commercial use without GPL obligations requires a commercial license.
 * Contact: zylzyl2006@163.com
 *
 * See LICENSE and COMMERCIAL-LICENSE.md in the project root for details.
 */

package com.zyl.chmreader;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.jchmlib.ChmFile;
import org.jchmlib.ChmTopicsTree;
import org.jchmlib.ChmUnitInfo;

import java.io.Closeable;
import java.io.IOException;
import java.io.OutputStream;
import java.lang.reflect.Field;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.ByteBuffer;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * One opened CHM document.
 *
 * <p>jchmlib is used to read the CHM archive. The entries are exposed to the
 * JavaFX WebView through a tiny HTTP server bound to the loopback interface.
 * This keeps relative links, CSS, images and frames working without unpacking
 * the archive to disk first.</p>
 */
public final class ChmSession implements AutoCloseable {

    private static final String FALLBACK_CHARSET = "UTF-8";

    // Keep a strong reference: java.util.logging keeps loggers weakly, so a
    // level set on a temporary logger object can be lost once it is collected.
    private static final Logger JCHMLIB_LOGGER = Logger.getLogger("org.jchmlib");
    static {
        JCHMLIB_LOGGER.setLevel(Level.WARNING);
    }

    private final Path path;
    private final ChmFile chm;
    private final HttpServer server;
    private final ExecutorService executor;
    private final String baseUrl;
    private final String charsetName;
    private final String homePath;

    public ChmSession(Path path) throws IOException {
        this.path = path.toAbsolutePath();
        this.chm = new ChmFile(this.path.toString());

        String encoding = chm.getEncoding();
        String detected = FALLBACK_CHARSET;
        if (encoding != null && !encoding.trim().isEmpty()) {
            try {
                Charset.forName(encoding);
                detected = encoding;
            } catch (Exception ignored) {
                // keep UTF-8 fallback
            }
        }
        this.charsetName = detected;

        this.server = HttpServer.create(
                new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        this.executor = Executors.newFixedThreadPool(4, r -> {
            Thread t = new Thread(r, "chm-reader-http");
            t.setDaemon(true);
            return t;
        });
        this.server.setExecutor(executor);
        this.server.createContext("/", this::handle);
        this.server.start();
        this.baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
        this.homePath = computeHomePath();
    }

    public Path getPath() {
        return path;
    }

    public ChmFile getChm() {
        return chm;
    }

    public String getBaseUrl() {
        return baseUrl;
    }

    public String getCharsetName() {
        return charsetName;
    }

    /** @return CHM path of the entry displayed first, or null if the archive has no HTML. */
    public String getHomePath() {
        return homePath;
    }

    public String getHomeUrl() {
        return homePath == null ? null : urlFor(homePath);
    }

    public ChmTopicsTree getTopicsTree() {
        return chm.getTopicsTree();
    }

    /**
     * Returns all regular entries except the hidden system streams (#SYSTEM and
     * friends). The paths keep their leading slash, e.g. {@code /1.html}.
     */
    public List<String> listEntries() {
        List<String> result = new ArrayList<>();
        chm.enumerate(ChmFile.CHM_ENUMERATE_ALL, ui -> {
            String p = ui.getPath();
            if (p == null || !p.startsWith("/") || ui.getLength() <= 0) {
                return;
            }
            if (p.startsWith("/#") || p.startsWith("/$")) {
                return;
            }
            result.add(p);
        });
        Collections.sort(result, String.CASE_INSENSITIVE_ORDER);
        return result;
    }

    public boolean isLocalUrl(String url) {
        return url != null && (url.equals(baseUrl) || url.startsWith(baseUrl + "/"));
    }

    /**
     * Converts a loopback URL back to a CHM path (including a #fragment), which
     * is the form stored in bookmarks.
     */
    public String targetForUrl(String localUrl) {
        if (localUrl == null || !isLocalUrl(localUrl)) {
            return localUrl;
        }
        try {
            URI uri = URI.create(localUrl);
            String target = uri.getPath();
            if (target == null || target.isEmpty()) {
                target = "/";
            }
            if (uri.getFragment() != null) {
                target = target + "#" + uri.getFragment();
            }
            return target;
        } catch (Exception ignored) {
            String target = localUrl.substring(baseUrl.length());
            return target.isEmpty() ? "/" : target;
        }
    }

    /** @return true when the CHM contains the $FIftiMain full-text index. */
    public boolean hasBuiltInFullTextIndex() {
        try {
            return !chm.getIndexSearcher().notSearchable;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * Lists CHM directory entries ending with a suffix.
     *
     * <p>jchmlib's public enumerate() skips entries whose type flags are not in
     * the requested filter bits; .hhk/.hhc files often have flags == 2, so
     * CHM_ENUMERATE_ALL does not return them. Some CHMs (for example Word to
     * CHM output with /doc.hhk) also leave the #SYSTEM index-file record empty.
     * Reading the directory map reflectively gives us a reliable fallback.</p>
     */
    private List<String> findEntriesBySuffix(String suffix) {
        List<String> result = new ArrayList<>();
        try {
            Field field = ChmFile.class.getDeclaredField("dirMap");
            field.setAccessible(true);
            Object map = field.get(chm);
            if (map instanceof Map) {
                for (Object key : ((Map<?, ?>) map).keySet()) {
                    String path = String.valueOf(key);
                    if (path.toLowerCase(Locale.ROOT).endsWith(suffix)) {
                        result.add(path);
                    }
                }
            }
        } catch (Exception ignored) {
            // reflection is a best-effort fallback; use public enumeration below
        }
        if (result.isEmpty()) {
            chm.enumerate(ChmFile.CHM_ENUMERATE_ALL, ui -> {
                String path = ui.getPath();
                if (path != null && path.toLowerCase(Locale.ROOT).endsWith(suffix)) {
                    result.add(path);
                }
            });
        }
        Collections.sort(result, String.CASE_INSENSITIVE_ORDER);
        return result;
    }

    /**
     * Parses the keyword index (.hhk) of this CHM. Returns an empty list when
     * the document has no index file.
     */
    public List<ChmIndexEntry> getKeywordIndex() {
        ChmUnitInfo unit = null;
        String indexFile = chm.getIndexFile();
        if (indexFile != null && !indexFile.trim().isEmpty()) {
            unit = chm.resolveObject(normalizePath(indexFile.trim()));
        }
        if (unit == null) {
            for (String candidate : new String[]{
                    "/index.hhk", "/default.hhk", "/help.hhk", "/doc.hhk"}) {
                unit = chm.resolveObject(candidate);
                if (unit != null) {
                    break;
                }
            }
        }
        if (unit == null) {
            List<String> indexFiles = findEntriesBySuffix(".hhk");
            if (!indexFiles.isEmpty()) {
                unit = chm.resolveObject(indexFiles.get(0));
            }
        }
        if (unit == null || unit.getLength() <= 0) {
            return Collections.emptyList();
        }
        try {
            String html = chm.retrieveObjectAsString(unit);
            return HhkIndexParser.parse(html);
        } catch (Throwable ignored) {
            return Collections.emptyList();
        }
    }

    /**
     * Converts a CHM internal path (for example {@code /dir/page.html#top}) to
     * the loopback URL served by this session.
     */
    public String urlFor(String chmPath) {
        String target = chmPath == null ? "/" : chmPath.replace('\\', '/');
        String fragment = null;
        int hash = target.indexOf('#');
        if (hash >= 0) {
            fragment = target.substring(hash + 1);
            target = target.substring(0, hash);
        }
        int query = target.indexOf('?');
        if (query >= 0) {
            target = target.substring(0, query);
        }
        if (target.isEmpty()) {
            target = "/";
        }
        if (!target.startsWith("/")) {
            target = "/" + target;
        }

        StringBuilder sb = new StringBuilder(baseUrl);
        if ("/".equals(target)) {
            sb.append('/');
        } else {
            for (String segment : target.substring(1).split("/", -1)) {
                sb.append('/').append(encode(segment));
            }
        }
        if (fragment != null && !fragment.isEmpty()) {
            sb.append('#').append(encode(fragment));
        }
        return sb.toString();
    }

    private static String encode(String value) {
        try {
            return URLEncoder.encode(value, StandardCharsets.UTF_8.name()).replace("+", "%20");
        } catch (Exception e) {
            return value;
        }
    }

    private String computeHomePath() {
        String home = chm.getHomeFile();
        if (home != null && !home.trim().isEmpty()) {
            String normalized = normalizePath(home.trim());
            if (chm.resolveObject(stripFragment(normalized)) != null) {
                return normalized;
            }
        }
        for (String candidate : new String[]{
                "/index.html", "/index.htm", "/default.html", "/default.htm",
                "/Default.html", "/Default.htm"}) {
            if (chm.resolveObject(candidate) != null) {
                return candidate;
            }
        }
        for (String entry : listEntries()) {
            String lower = entry.toLowerCase(Locale.ROOT);
            if (lower.endsWith(".html") || lower.endsWith(".htm")) {
                return entry;
            }
        }
        return null;
    }

    private static String normalizePath(String path) {
        String p = path.replace('\\', '/');
        if (!p.startsWith("/")) {
            p = "/" + p;
        }
        while (p.contains("//")) {
            p = p.replace("//", "/");
        }
        return p;
    }

    private static String stripFragment(String path) {
        int hash = path.indexOf('#');
        return hash >= 0 ? path.substring(0, hash) : path;
    }

    private void handle(HttpExchange exchange) {
        try {
            String method = exchange.getRequestMethod();
            if (!"GET".equalsIgnoreCase(method) && !"HEAD".equalsIgnoreCase(method)) {
                sendText(exchange, 405, "Method Not Allowed");
                return;
            }
            String requestPath = exchange.getRequestURI().getPath();
            if (requestPath == null || requestPath.isEmpty() || "/".equals(requestPath)) {
                if (homePath == null) {
                    sendText(exchange, 404, "该 CHM 文档中没有 HTML 页面。");
                    return;
                }
                exchange.getResponseHeaders().set("Location", urlFor(homePath));
                exchange.sendResponseHeaders(302, -1);
                return;
            }

            String chmPath = normalizePath(requestPath);
            ChmUnitInfo unit = chm.resolveObject(chmPath);
            if (unit == null && chmPath.endsWith("/")) {
                unit = chm.resolveObject(chmPath + "index.html");
                if (unit != null) {
                    chmPath = chmPath + "index.html";
                }
            }
            if (unit == null) {
                sendText(exchange, 404, "CHM 中找不到：" + chmPath);
                return;
            }

            long length = unit.getLength();
            if (length > Integer.MAX_VALUE - 8) {
                sendText(exchange, 413, "文件过大，无法在阅读器中显示。");
                return;
            }
            byte[] data = new byte[(int) length];
            if (length > 0) {
                ByteBuffer buffer = chm.retrieveObject(unit, 0, length);
                if (buffer == null) {
                    sendText(exchange, 500, "解压失败：" + chmPath);
                    return;
                }
                int remaining = buffer.remaining();
                buffer.get(data, 0, Math.min(remaining, data.length));
            }

            exchange.getResponseHeaders().set("Content-Type", contentType(chmPath));
            exchange.getResponseHeaders().set("Cache-Control", "no-cache");
            if ("HEAD".equalsIgnoreCase(method)) {
                exchange.sendResponseHeaders(200, -1);
                return;
            }
            exchange.sendResponseHeaders(200, data.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(data);
            }
        } catch (Throwable t) {
            try {
                sendText(exchange, 500, "读取 CHM 内容失败：" + t);
            } catch (Exception ignored) {
                // response is already committed
            }
        } finally {
            exchange.close();
        }
    }

    private void sendText(HttpExchange exchange, int status, String message) throws IOException {
        byte[] body = ("<!DOCTYPE html><html><head><meta charset=\"UTF-8\"><title>" + status
                + "</title></head><body><h3>" + status + "</h3><p>" + escapeHtml(message)
                + "</p></body></html>").getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "text/html; charset=UTF-8");
        exchange.sendResponseHeaders(status, body.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(body);
        }
    }

    private static String escapeHtml(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    private String contentType(String chmPath) {
        String lower = chmPath.toLowerCase(Locale.ROOT);
        int dot = lower.lastIndexOf('.');
        String ext = dot >= 0 ? lower.substring(dot + 1) : "";
        switch (ext) {
            case "html":
            case "htm":
            case "xhtml":
                return "text/html; charset=" + charsetName;
            case "css":
                return "text/css; charset=" + charsetName;
            case "js":
                return "application/javascript; charset=" + charsetName;
            case "json":
                return "application/json; charset=" + charsetName;
            case "xml":
                return "application/xml; charset=" + charsetName;
            case "svg":
                return "image/svg+xml; charset=" + charsetName;
            case "txt":
                return "text/plain; charset=" + charsetName;
            case "png":
                return "image/png";
            case "jpg":
            case "jpeg":
                return "image/jpeg";
            case "gif":
                return "image/gif";
            case "bmp":
                return "image/bmp";
            case "ico":
                return "image/x-icon";
            case "webp":
                return "image/webp";
            case "woff":
                return "font/woff";
            case "woff2":
                return "font/woff2";
            case "ttf":
                return "font/ttf";
            case "otf":
                return "font/otf";
            case "eot":
                return "application/vnd.ms-fontobject";
            case "pdf":
                return "application/pdf";
            case "mp4":
                return "video/mp4";
            case "webm":
                return "video/webm";
            case "mp3":
                return "audio/mpeg";
            case "wav":
                return "audio/wav";
            default:
                return "application/octet-stream";
        }
    }

    @Override
    public void close() {
        try {
            server.stop(0);
        } catch (Exception ignored) {
            // already stopped
        }
        executor.shutdownNow();
        // jchmlib has no public close() method; release the RandomAccessFile if possible.
        try {
            Field field = ChmFile.class.getDeclaredField("rf");
            field.setAccessible(true);
            Object raf = field.get(chm);
            if (raf instanceof Closeable) {
                ((Closeable) raf).close();
            }
        } catch (Exception ignored) {
            // best effort only
        }
    }
}
