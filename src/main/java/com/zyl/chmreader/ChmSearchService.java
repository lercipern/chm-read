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

import org.jchmlib.ChmFile;
import org.jchmlib.ChmIndexSearcher;
import org.jchmlib.ChmUnitInfo;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.BooleanSupplier;

/**
 * Full-text search for one opened CHM.
 *
 * <p>When the CHM contains its own full-text index ($FIftiMain) jchmlib is
 * asked to search it. Otherwise, or when the built-in index yields nothing,
 * the HTML/text pages are scanned page by page. Both paths return the same
 * simple result objects and can be cancelled through a {@link BooleanSupplier}.</p>
 */
public final class ChmSearchService {

    public static final int DEFAULT_MAX_RESULTS = 200;

    private final ChmSession session;

    public ChmSearchService(ChmSession session) {
        this.session = session;
    }

    public static final class Hit {
        private final String title;
        private final String path;
        private final String snippet;

        public Hit(String title, String path, String snippet) {
            this.title = title == null ? "" : title;
            this.path = path == null ? "" : path;
            this.snippet = snippet == null ? "" : snippet;
        }

        public String getTitle() {
            return title;
        }

        /** CHM internal path, e.g. {@code /chapter/page.html}. */
        public String getPath() {
            return path;
        }

        public String getSnippet() {
            return snippet;
        }
    }

    public static final class Outcome {
        private final List<Hit> hits;
        private final boolean indexAvailable;
        private final boolean usedBuiltInIndex;
        private final boolean cancelled;

        public Outcome(List<Hit> hits, boolean indexAvailable, boolean usedBuiltInIndex,
                boolean cancelled) {
            this.hits = hits;
            this.indexAvailable = indexAvailable;
            this.usedBuiltInIndex = usedBuiltInIndex;
            this.cancelled = cancelled;
        }

        public List<Hit> getHits() {
            return hits;
        }

        public boolean isIndexAvailable() {
            return indexAvailable;
        }

        public boolean isUsedBuiltInIndex() {
            return usedBuiltInIndex;
        }

        public boolean isCancelled() {
            return cancelled;
        }
    }

    /**
     * Parses a query into whitespace-separated terms. Double quotes group words
     * into one phrase and are removed from the terms.
     */
    public static List<String> parseTerms(String query) {
        List<String> terms = new ArrayList<>();
        if (query == null) {
            return terms;
        }
        StringBuilder sb = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < query.length(); i++) {
            char c = query.charAt(i);
            if (c == '"') {
                quoted = !quoted;
            } else if (Character.isWhitespace(c) && !quoted) {
                addTerm(terms, sb);
            } else {
                sb.append(c);
            }
        }
        addTerm(terms, sb);
        return terms;
    }

    private static void addTerm(List<String> terms, StringBuilder sb) {
        if (sb.length() == 0) {
            return;
        }
        String term = sb.toString();
        sb.setLength(0);
        String lower = term.toLowerCase(Locale.ROOT);
        for (String existing : terms) {
            if (existing.toLowerCase(Locale.ROOT).equals(lower)) {
                return;
            }
        }
        terms.add(term);
    }

    /**
     * @param rawQuery search text; quoted phrases and multiple terms are supported
     * @param maxResults upper bound, or 0 for no limit
     * @param cancelled polled while scanning pages
     */
    public Outcome search(String rawQuery, int maxResults, BooleanSupplier cancelled) {
        String query = rawQuery == null ? "" : rawQuery.trim();
        List<String> terms = parseTerms(query);
        if (terms.isEmpty()) {
            return new Outcome(Collections.<Hit>emptyList(), false, false, false);
        }

        ChmFile chm = session.getChm();
        boolean indexAvailable = false;
        try {
            ChmIndexSearcher searcher = chm.getIndexSearcher();
            indexAvailable = searcher != null && !searcher.notSearchable;
        } catch (Throwable ignored) {
            indexAvailable = false;
        }

        if (indexAvailable) {
            try {
                ChmIndexSearcher searcher = chm.getIndexSearcher();
                HashMap<String, String> found = searcher.search(query, false, false,
                        maxResults > 0 ? maxResults : 0);
                if (found != null && !found.isEmpty()) {
                    List<Hit> hits = new ArrayList<>();
                    int index = 0;
                    for (Map.Entry<String, String> entry : found.entrySet()) {
                        if (cancelled != null && cancelled.getAsBoolean()) {
                            return new Outcome(hits, true, true, true);
                        }
                        String path = entry.getKey();
                        if (path == null || path.isEmpty()) {
                            continue;
                        }
                        if (!path.startsWith("/")) {
                            path = "/" + path;
                        }
                        String title = entry.getValue();
                        String snippet = snippetFor(chm, path, terms);
                        if (title == null || title.trim().isEmpty()) {
                            title = titleOf(chm, path, null);
                        }
                        hits.add(new Hit(title, path, snippet));
                        index++;
                        if (maxResults > 0 && index >= maxResults) {
                            break;
                        }
                    }
                    if (!hits.isEmpty()) {
                        return new Outcome(hits, true, true, false);
                    }
                }
            } catch (Throwable ignored) {
                // fall through to page scanning
            }
        }

        List<Hit> hits = new ArrayList<>();
        boolean wasCancelled = false;
        for (String path : session.listEntries()) {
            if (cancelled != null && cancelled.getAsBoolean()) {
                wasCancelled = true;
                break;
            }
            if (!isTextPage(path)) {
                continue;
            }
            ChmUnitInfo unit = chm.resolveObject(path);
            if (unit == null || unit.getLength() <= 0) {
                continue;
            }
            String content;
            try {
                content = chm.retrieveObjectAsString(unit);
            } catch (Throwable ignored) {
                continue;
            }
            if (content == null) {
                continue;
            }
            String text = isHtml(path) ? HtmlText.toPlainText(content) : content;
            String lower = text.toLowerCase(Locale.ROOT);
            int firstPosition = -1;
            boolean matched = true;
            for (String term : terms) {
                int position = lower.indexOf(term.toLowerCase(Locale.ROOT));
                if (position < 0) {
                    matched = false;
                    break;
                }
                if (firstPosition < 0 || position < firstPosition) {
                    firstPosition = position;
                }
            }
            if (!matched) {
                continue;
            }
            String title = titleOf(chm, path, content);
            hits.add(new Hit(title, path, makeSnippet(text, firstPosition)));
            if (maxResults > 0 && hits.size() >= maxResults) {
                break;
            }
        }
        return new Outcome(hits, indexAvailable, false, wasCancelled);
    }

    private static boolean isHtml(String path) {
        String lower = path.toLowerCase(Locale.ROOT);
        return lower.endsWith(".html") || lower.endsWith(".htm")
                || lower.endsWith(".xhtml") || lower.endsWith(".shtml");
    }

    private static boolean isTextPage(String path) {
        return isHtml(path) || path.toLowerCase(Locale.ROOT).endsWith(".txt");
    }

    private static String titleOf(ChmFile chm, String path, String content) {
        if (content != null) {
            String fromPage = HtmlText.pageTitle(content);
            if (!fromPage.isEmpty()) {
                return fromPage;
            }
        }
        try {
            String fromToc = chm.getTitleOfObject(path);
            if (fromToc != null && !fromToc.trim().isEmpty()
                    && !fromToc.equalsIgnoreCase(path)) {
                return fromToc;
            }
        } catch (Throwable ignored) {
            // fall through
        }
        return path;
    }

    private static String snippetFor(ChmFile chm, String path, List<String> terms) {
        try {
            ChmUnitInfo unit = chm.resolveObject(path);
            if (unit == null || unit.getLength() <= 0) {
                return "";
            }
            String content = chm.retrieveObjectAsString(unit);
            if (content == null) {
                return "";
            }
            String text = isHtml(path) ? HtmlText.toPlainText(content) : content;
            String lower = text.toLowerCase(Locale.ROOT);
            int first = -1;
            for (String term : terms) {
                int position = lower.indexOf(term.toLowerCase(Locale.ROOT));
                if (position >= 0 && (first < 0 || position < first)) {
                    first = position;
                }
            }
            return makeSnippet(text, first);
        } catch (Throwable ignored) {
            return "";
        }
    }

    private static String makeSnippet(String text, int position) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        int start;
        if (position < 0) {
            start = 0;
        } else {
            start = Math.max(0, position - 50);
        }
        int end = Math.min(text.length(), start + 220);
        String snippet = text.substring(start, end).trim();
        if (start > 0) {
            snippet = "…" + snippet;
        }
        if (end < text.length()) {
            snippet = snippet + "…";
        }
        return snippet;
    }
}
