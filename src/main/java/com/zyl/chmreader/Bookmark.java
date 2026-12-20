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

import java.util.Objects;

/** One user bookmark inside a CHM document. */
public final class Bookmark {

    private final String title;
    private final String target;

    public Bookmark(String title, String target) {
        this.title = title == null ? "" : title;
        this.target = target == null ? "" : target;
    }

    public String getTitle() {
        return title;
    }

    /** CHM path including an optional #fragment, e.g. {@code /page.html#section}. */
    public String getTarget() {
        return target;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof Bookmark
                && target.equals(((Bookmark) other).target);
    }

    @Override
    public int hashCode() {
        return Objects.hashCode(target);
    }
}
