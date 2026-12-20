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

import javafx.application.Application;

import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Plain main class that does not extend Application. Launching JavaFX this way
 * works when the JavaFX jars are on the class path (instead of the module path).
 */
public final class Launcher {

    private Launcher() {
    }

    public static void main(String[] args) {
        Logger.getLogger("org.jchmlib").setLevel(Level.WARNING);
        Application.launch(ChmReaderApp.class, args);
    }
}
