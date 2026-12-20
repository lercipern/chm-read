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

import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Small HTML helpers used for full-text search and for the .hhk index parser. */
public final class HtmlText {

    private static final Pattern COMMENT = Pattern.compile("(?s)<!--.*?-->");
    private static final Pattern SCRIPT_STYLE = Pattern.compile(
            "(?is)<(script|style|noscript)[^>]*>.*?</\\1\\s*>");
    private static final Pattern TAG = Pattern.compile("(?s)<[^>]*>");
    private static final Pattern TITLE = Pattern.compile("(?is)<title[^>]*>(.*?)</title>");
    private static final Pattern ENTITY = Pattern.compile(
            "&(#\\d+|#[xX][0-9a-fA-F]+|[a-zA-Z][a-zA-Z0-9]+);");
    private static final Pattern WHITESPACE = Pattern.compile("\\s+");
    private static final Map<String, String> NAMED_ENTITIES = new HashMap<>();

    static {
        NAMED_ENTITIES.put("nbsp", " ");
        NAMED_ENTITIES.put("amp", "&");
        NAMED_ENTITIES.put("lt", "<");
        NAMED_ENTITIES.put("gt", ">");
        NAMED_ENTITIES.put("quot", "\"");
        NAMED_ENTITIES.put("apos", "'");
        NAMED_ENTITIES.put("copy", "\u00a9");
        NAMED_ENTITIES.put("reg", "\u00ae");
        NAMED_ENTITIES.put("trade", "\u2122");
        NAMED_ENTITIES.put("hellip", "\u2026");
        NAMED_ENTITIES.put("mdash", "\u2014");
        NAMED_ENTITIES.put("ndash", "\u2013");
        NAMED_ENTITIES.put("lsquo", "\u2018");
        NAMED_ENTITIES.put("rsquo", "\u2019");
        NAMED_ENTITIES.put("ldquo", "\u201c");
        NAMED_ENTITIES.put("rdquo", "\u201d");
    }

    private HtmlText() {
    }

    /** Decodes the usual named and numeric HTML entities in one pass. */
    public static String decodeEntities(String text) {
        if (text == null || text.indexOf('&') < 0) {
            return text;
        }
        Matcher matcher = ENTITY.matcher(text);
        StringBuffer out = new StringBuffer();
        while (matcher.find()) {
            String entity = matcher.group(1);
            String replacement = null;
            if (entity.startsWith("#")) {
                try {
                    int codePoint;
                    if (entity.length() > 1 && (entity.charAt(1) == 'x' || entity.charAt(1) == 'X')) {
                        codePoint = Integer.parseInt(entity.substring(2), 16);
                    } else {
                        codePoint = Integer.parseInt(entity.substring(1));
                    }
                    if (codePoint > 0 && codePoint <= Character.MAX_CODE_POINT
                            && !(codePoint >= 0xD800 && codePoint <= 0xDFFF)) {
                        replacement = new String(Character.toChars(codePoint));
                    }
                } catch (RuntimeException ignored) {
                    // leave malformed entities untouched
                }
            } else {
                String named = NAMED_ENTITIES.get(entity.toLowerCase());
                if (named != null) {
                    replacement = named;
                }
            }
            matcher.appendReplacement(out,
                    Matcher.quoteReplacement(replacement == null ? matcher.group(0) : replacement));
        }
        matcher.appendTail(out);
        return out.toString();
    }

    /** Converts HTML to searchable plain text (tags, scripts and comments removed). */
    public static String toPlainText(String html) {
        if (html == null || html.isEmpty()) {
            return "";
        }
        String text = COMMENT.matcher(html).replaceAll(" ");
        text = SCRIPT_STYLE.matcher(text).replaceAll(" ");
        text = TAG.matcher(text).replaceAll(" ");
        text = decodeEntities(text);
        text = text.replace('\u00a0', ' ');
        return WHITESPACE.matcher(text).replaceAll(" ").trim();
    }

    /** Extracts the document title, or an empty string when there is none. */
    public static String pageTitle(String html) {
        if (html == null) {
            return "";
        }
        Matcher matcher = TITLE.matcher(html);
        if (!matcher.find()) {
            return "";
        }
        String title = TAG.matcher(matcher.group(1)).replaceAll(" ");
        title = decodeEntities(title);
        return WHITESPACE.matcher(title).replaceAll(" ").trim();
    }
}
