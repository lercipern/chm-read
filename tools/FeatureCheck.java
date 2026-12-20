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

import com.zyl.chmreader.Bookmark;
import com.zyl.chmreader.BookmarkStore;
import com.zyl.chmreader.ChmIndexEntry;
import com.zyl.chmreader.ChmSearchService;
import com.zyl.chmreader.ChmSession;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Headless checks for the index, full-text search and bookmark implementations.
 * Usage: FeatureCheck <sample.chm> [chm-with-index-and-no-fts.chm]
 */
public class FeatureCheck {
    public static void main(String[] args) throws Exception {
        Path sample = Path.of(args[0]).toAbsolutePath();
        String override = System.getProperty("chmreader.data.dir");
        Path dataDir = (override != null && !override.isBlank())
                ? Path.of(override).toAbsolutePath()
                : Path.of("build", "feature-data").toAbsolutePath();
        System.setProperty("chmreader.data.dir", dataDir.toString());
        Files.deleteIfExists(dataDir.resolve("bookmarks.tsv"));

        // --- bookmarks ---
        BookmarkStore store = new BookmarkStore();
        List<Bookmark> bookmarks = new ArrayList<>();
        bookmarks.add(new Bookmark("封面", "/1.html"));
        bookmarks.add(new Bookmark("设置#示例", "/13.html#foo"));
        boolean saved = store.save(sample.toString(), bookmarks);
        List<Bookmark> loaded = store.load(sample.toString());
        System.out.println("BOOKMARK_FILE=" + store.getFile());
        System.out.println("BOOKMARK_SAVED=" + saved + " loaded=" + loaded.size()
                + " first=" + (loaded.isEmpty() ? "" : loaded.get(0).getTitle())
                + " second=" + (loaded.size() > 1 ? loaded.get(1).getTarget() : ""));
        BookmarkStore otherStore = new BookmarkStore();
        otherStore.save("D:/temp/other.chm", List.of(new Bookmark("Other", "/o.html")));
        System.out.println("BOOKMARK_ISOLATION sample=" + store.load(sample.toString()).size()
                + " other=" + store.load("D:/temp/other.chm").size());

        // --- built-in full-text index ---
        ChmSession session = new ChmSession(sample);
        ChmSearchService service = new ChmSearchService(session);
        ChmSearchService.Outcome outcome = service.search("软件", 20, () -> false);
        System.out.println("SAMPLE_SEARCH indexAvailable=" + outcome.isIndexAvailable()
                + " usedBuiltIn=" + outcome.isUsedBuiltInIndex()
                + " hits=" + outcome.getHits().size());
        for (int i = 0; i < Math.min(3, outcome.getHits().size()); i++) {
            ChmSearchService.Hit hit = outcome.getHits().get(i);
            System.out.println("  hit=" + hit.getPath() + " | " + hit.getTitle()
                    + " | " + hit.getSnippet());
        }
        String local = session.urlFor("/13.html#abc");
        System.out.println("URL_ROUNDTRIP=" + session.targetForUrl(local));
        List<ChmIndexEntry> sampleIndex = session.getKeywordIndex();
        System.out.println("KEYWORD_INDEX_SAMPLE=" + sampleIndex.size()
                + (sampleIndex.isEmpty() ? ""
                        : " first=" + sampleIndex.get(0).getTitle()
                                + " -> " + sampleIndex.get(0).getTarget()));
        session.close();

        // --- keyword index + page-scan fallback (a CHM without FTS index) ---
        if (args.length > 1 && Files.isRegularFile(Path.of(args[1]))) {
            ChmSession indexed = new ChmSession(Path.of(args[1]));
            List<ChmIndexEntry> entries = indexed.getKeywordIndex();
            System.out.println("INDEXED_CHM indexEntries=" + entries.size()
                    + " indexFile=" + indexed.getChm().getIndexFile());
            if (!entries.isEmpty()) {
                ChmIndexEntry first = entries.get(0);
                System.out.println("  firstIndex=" + first.getTitle() + " -> " + first.getTarget()
                        + " children=" + first.getChildren().size());
            }
            ChmSearchService indexedSearch = new ChmSearchService(indexed);
            ChmSearchService.Outcome scan = indexedSearch.search("PuTTY", 20, () -> false);
            System.out.println("INDEXED_SEARCH indexAvailable=" + scan.isIndexAvailable()
                    + " usedBuiltIn=" + scan.isUsedBuiltInIndex()
                    + " hits=" + scan.getHits().size());
            if (!scan.getHits().isEmpty()) {
                ChmSearchService.Hit hit = scan.getHits().get(0);
                System.out.println("  firstScanHit=" + hit.getPath() + " | " + hit.getTitle()
                        + " | " + hit.getSnippet());
            }
            indexed.close();
        } else {
            System.out.println("INDEXED_CHM skipped");
        }
        System.out.println("FEATURE_CHECK_OK");
    }
}
