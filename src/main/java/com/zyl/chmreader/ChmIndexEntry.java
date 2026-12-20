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

import java.util.ArrayList;
import java.util.List;

/** One keyword-index entry parsed from a CHM .hhk file. */
public final class ChmIndexEntry {

    private final String title;
    private final String target;
    private final List<ChmIndexEntry> children = new ArrayList<>();

    public ChmIndexEntry(String title, String target) {
        this.title = title == null ? "" : title;
        this.target = target == null ? "" : target;
    }

    public String getTitle() {
        return title;
    }

    /** CHM path, possibly with a fragment, or an empty string for a group entry. */
    public String getTarget() {
        return target;
    }

    public List<ChmIndexEntry> getChildren() {
        return children;
    }
}
