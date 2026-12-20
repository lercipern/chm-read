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

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Parses the HTML sitemap stored in a CHM .hhk keyword-index file. The format
 * is the same as the .hhc table of contents: nested &lt;ul&gt; lists with
 * &lt;object type="text/sitemap"&gt; entries holding Name and Local params.
 */
public final class HhkIndexParser {

    private static final Pattern ATTRIBUTE_CACHE_TEMPLATE = Pattern.compile(
            "(?is)(?:^|\\s)%s\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)'|([^\\s>]+))");

    private HhkIndexParser() {
    }

    public static List<ChmIndexEntry> parse(String html) {
        List<ChmIndexEntry> root = new ArrayList<>();
        if (html == null || html.isEmpty()) {
            return root;
        }

        Deque<List<ChmIndexEntry>> parents = new ArrayDeque<>();
        List<ChmIndexEntry> current = root;
        boolean inObject = false;
        String name = null;
        String local = null;

        int index = 0;
        int length = html.length();
        while (index < length) {
            int lt = html.indexOf('<', index);
            if (lt < 0) {
                break;
            }
            if (html.startsWith("<!--", lt)) {
                int end = html.indexOf("-->", lt + 4);
                if (end < 0) {
                    break;
                }
                index = end + 3;
                continue;
            }
            int gt = findTagEnd(html, lt + 1);
            if (gt < 0) {
                break;
            }
            String raw = html.substring(lt + 1, gt).trim();
            index = gt + 1;
            if (raw.isEmpty() || raw.startsWith("!") || raw.startsWith("?")) {
                continue;
            }

            boolean closing = raw.startsWith("/");
            String content = closing ? raw.substring(1).trim() : raw;
            int space = firstWhitespace(content);
            String tag = (space < 0 ? content : content.substring(0, space)).toLowerCase(Locale.ROOT);
            String attributes = space < 0 ? "" : content.substring(space + 1);

            if (closing) {
                if ("ul".equals(tag)) {
                    if (!parents.isEmpty()) {
                        current = parents.pop();
                    }
                } else if ("object".equals(tag)) {
                    if (inObject && name != null && !name.trim().isEmpty()) {
                        current.add(new ChmIndexEntry(name.trim(), normalizeTarget(local)));
                    }
                    inObject = false;
                    name = null;
                    local = null;
                }
                continue;
            }

            if ("ul".equals(tag)) {
                parents.push(current);
                if (!current.isEmpty()) {
                    ChmIndexEntry last = current.get(current.size() - 1);
                    current = last.getChildren();
                }
            } else if ("object".equals(tag)) {
                inObject = raw.toLowerCase(Locale.ROOT).contains("text/sitemap");
                name = null;
                local = null;
            } else if ("param".equals(tag) && inObject) {
                String paramName = attribute(attributes, "name");
                String paramValue = attribute(attributes, "value");
                if (paramName != null && paramValue != null) {
                    String decoded = HtmlText.decodeEntities(paramValue);
                    if ("Name".equalsIgnoreCase(paramName)) {
                        name = decoded;
                    } else if ("Local".equalsIgnoreCase(paramName)) {
                        local = decoded;
                    }
                }
            }
        }
        return root;
    }

    private static String normalizeTarget(String local) {
        if (local == null) {
            return "";
        }
        String target = local.trim().replace('\\', '/');
        if (target.isEmpty()) {
            return "";
        }
        if (target.startsWith("./")) {
            target = target.substring(2);
        }
        if (!target.startsWith("/")
                && !target.regionMatches(true, 0, "http://", 0, 7)
                && !target.regionMatches(true, 0, "https://", 0, 8)) {
            target = "/" + target;
        }
        return target;
    }

    private static String attribute(String attributes, String name) {
        Pattern pattern = Pattern.compile(String.format(ATTRIBUTE_CACHE_TEMPLATE.pattern(),
                Pattern.quote(name)));
        Matcher matcher = pattern.matcher(attributes);
        if (!matcher.find()) {
            return null;
        }
        for (int i = 1; i <= 3; i++) {
            if (matcher.group(i) != null) {
                return matcher.group(i);
            }
        }
        return null;
    }

    private static int findTagEnd(String html, int from) {
        char quote = 0;
        for (int i = from; i < html.length(); i++) {
            char c = html.charAt(i);
            if (quote != 0) {
                if (c == quote) {
                    quote = 0;
                }
            } else if (c == '"' || c == '\'') {
                quote = c;
            } else if (c == '>') {
                return i;
            }
        }
        return -1;
    }

    private static int firstWhitespace(String value) {
        for (int i = 0; i < value.length(); i++) {
            if (Character.isWhitespace(value.charAt(i))) {
                return i;
            }
        }
        return -1;
    }
}
