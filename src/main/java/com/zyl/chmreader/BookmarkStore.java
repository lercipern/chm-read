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

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Locale;

/**
 * Stores bookmarks in a per-user text file, grouped by the absolute path of
 * the CHM. Each line holds three Base64-encoded fields (document, title,
 * target) separated by tabs so titles and paths with any characters are safe.
 *
 * <p>The preferred data directory is the program's {@code data} directory
 * (passed by the launchers as {@code chmreader.data.dir}). If it is not
 * writable, the store falls back to {@code ~/.chm-reader} and finally to a
 * directory under {@code java.io.tmpdir}.</p>
 */
public final class BookmarkStore {

    private static final String FILE_NAME = "bookmarks.tsv";

    private final Path file;

    public BookmarkStore() {
        this.file = chooseFile();
    }

    private static Path chooseFile() {
        List<Path> directories = new ArrayList<>();
        String override = System.getProperty("chmreader.data.dir");
        if (override != null && !override.trim().isEmpty()) {
            directories.add(Paths.get(override.trim()));
        }
        directories.add(Paths.get(System.getProperty("user.dir", "."), "data"));
        directories.add(Paths.get(System.getProperty("user.home", "."), ".chm-reader"));
        directories.add(Paths.get(System.getProperty("java.io.tmpdir", "."), "jchm-reader"));

        Path chosen = null;
        for (Path directory : directories) {
            if (isWritableDirectory(directory)) {
                chosen = directory.resolve(FILE_NAME);
                break;
            }
        }
        if (chosen == null) {
            chosen = directories.get(0).resolve(FILE_NAME);
        }
        migrateFromHome(chosen);
        return chosen;
    }

    private static boolean isWritableDirectory(Path directory) {
        try {
            Files.createDirectories(directory);
            Path probe = Files.createTempFile(directory, ".chm-reader-write-", ".tmp");
            Files.deleteIfExists(probe);
            return true;
        } catch (Exception ignored) {
            return false;
        }
    }

    private static void migrateFromHome(Path chosen) {
        try {
            Path homeFile = Paths.get(System.getProperty("user.home", "."),
                    ".chm-reader", FILE_NAME);
            if (!chosen.equals(homeFile) && !Files.exists(chosen)
                    && Files.isRegularFile(homeFile) && Files.size(homeFile) > 0) {
                Path parent = chosen.getParent();
                if (parent != null) {
                    Files.createDirectories(parent);
                }
                Files.copy(homeFile, chosen);
            }
        } catch (Exception ignored) {
            // migration is best effort
        }
    }

    public Path getFile() {
        return file;
    }

    public List<Bookmark> load(String chmPath) {
        List<Bookmark> result = new ArrayList<>();
        if (!Files.isRegularFile(file)) {
            return result;
        }
        String key = documentKey(chmPath);
        try {
            for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                Record record = decode(line);
                if (record != null && key.equals(record.documentKey)) {
                    result.add(new Bookmark(record.title, record.target));
                }
            }
        } catch (Exception ignored) {
            return result;
        }
        return result;
    }

    /**
     * Replaces the bookmarks of one document while keeping all other documents'
     * bookmarks intact.
     *
     * @return true when the file was written
     */
    public boolean save(String chmPath, List<Bookmark> bookmarks) {
        String key = documentKey(chmPath);
        List<String> lines = new ArrayList<>();
        if (Files.isRegularFile(file)) {
            try {
                for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                    Record record = decode(line);
                    if (record != null && !key.equals(record.documentKey)) {
                        lines.add(line);
                    }
                }
            } catch (Exception ignored) {
                return false;
            }
        }
        for (Bookmark bookmark : bookmarks) {
            lines.add(encode(key, bookmark.getTitle(), bookmark.getTarget()));
        }
        try {
            Path parent = file.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            Files.write(file, lines, StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING,
                    StandardOpenOption.WRITE);
            return true;
        } catch (Exception ignored) {
            return false;
        }
    }

    private static String documentKey(String chmPath) {
        try {
            return Paths.get(chmPath).toAbsolutePath().normalize().toString()
                    .toLowerCase(Locale.ROOT);
        } catch (Exception ignored) {
            return chmPath == null ? "" : chmPath.toLowerCase(Locale.ROOT);
        }
    }

    private static String encode(String documentKey, String title, String target) {
        return encodeField(documentKey) + "\t" + encodeField(title) + "\t" + encodeField(target);
    }

    private static String encodeField(String value) {
        String safe = value == null ? "" : value;
        return Base64.getUrlEncoder().withoutPadding()
                .encodeToString(safe.getBytes(StandardCharsets.UTF_8));
    }

    private static String decodeField(String value) {
        try {
            return new String(Base64.getUrlDecoder().decode(value), StandardCharsets.UTF_8);
        } catch (Exception ignored) {
            return null;
        }
    }

    private static Record decode(String line) {
        if (line == null) {
            return null;
        }
        String[] parts = line.split("\t", -1);
        if (parts.length != 3) {
            return null;
        }
        String document = decodeField(parts[0]);
        String title = decodeField(parts[1]);
        String target = decodeField(parts[2]);
        if (document == null || title == null || target == null) {
            return null;
        }
        return new Record(document, title, target);
    }

    private static final class Record {
        private final String documentKey;
        private final String title;
        private final String target;

        private Record(String documentKey, String title, String target) {
            this.documentKey = documentKey;
            this.title = title;
            this.target = target;
        }
    }
}
