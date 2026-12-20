#!/bin/sh

# CHM Reader
# Author: Yolo Zhang
# Copyright (c) 2026 Yolo Zhang
# SPDX-License-Identifier: GPL-3.0-only OR LicenseRef-CHM-Reader-Commercial
# License: https://www.gnu.org/licenses/gpl-3.0.html
#
# This software is dual-licensed under GPL-3.0-only or a commercial license.
# Commercial use without GPL obligations requires a commercial license.
# Contact: zylzyl2006@163.com
#
# See LICENSE and COMMERCIAL-LICENSE.md in the project root for details.

# CHM Reader launcher for Linux aarch64. Uses the bundled Liberica JDK.
set -eu

APP_DIR=$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)
OS_NAME=$(uname -s 2>/dev/null || echo unknown)
ARCH=$(uname -m 2>/dev/null || echo unknown)

case "$OS_NAME" in
  Linux)
    case "$ARCH" in
      aarch64|arm64)
        PLATFORM="linux-aarch64"
        ;;
      *)
        echo "Unsupported Linux architecture: $ARCH. This package supports aarch64 (ARM64)." >&2
        exit 1
        ;;
    esac
    ;;
  *)
    echo "Unsupported operating system: $OS_NAME. This Linux package supports Linux aarch64 only." >&2
    exit 1
    ;;
esac

JAVA="$APP_DIR/runtime/$PLATFORM/bin/java"
CP="$APP_DIR/app/chm-reader.jar:$APP_DIR/lib/jchmlib-v0.5.4.jar"

if [ ! -x "$JAVA" ]; then
    echo "Bundled JDK not found or not executable: $JAVA" >&2
    exit 1
fi

# A JavaFX desktop window needs an X11 display. A pure text console/SSH
# session has no DISPLAY and would make JavaFX abort in native code.
if [ -z "${DISPLAY:-}" ]; then
    echo "No X11 display detected (DISPLAY is not set)." >&2
    echo "This is a JavaFX desktop application and needs a graphical session." >&2
    echo "Run it on the Kylin desktop, through VNC/X2Go/remote desktop, or with SSH X11 forwarding (ssh -X)." >&2
    if [ -n "${WAYLAND_DISPLAY:-}" ]; then
        echo "WAYLAND_DISPLAY=$WAYLAND_DISPLAY is set, but JavaFX requires X11/XWayland; DISPLAY is missing." >&2
    fi
    exit 1
fi

if command -v xdpyinfo >/dev/null 2>&1; then
    if ! xdpyinfo >/dev/null 2>&1; then
        echo "Cannot connect to the X display: ${DISPLAY}" >&2
        echo "Check DISPLAY/XAUTHORITY or run inside the desktop/VNC session." >&2
        exit 1
    fi
fi

# Detect missing GTK/X11 libraries before JavaFX terminates in native code.
# libjfxwebkit.so depends on libjvm.so, which lives in the bundled JDK's
# lib/server directory; add the JDK library paths while running ldd so the
# check does not report libjvm.so as a false "not found".
if command -v ldd >/dev/null 2>&1; then
    JDK_LIB="$APP_DIR/runtime/$PLATFORM/lib"
    JDK_SERVER_LIB="$JDK_LIB/server"
    missing=""
    for lib in libglassgtk3.so libglass.so libprism_sw.so libjfxwebkit.so; do
        path="$JDK_LIB/$lib"
        if [ -f "$path" ]; then
            found=$(LD_LIBRARY_PATH="$JDK_LIB:$JDK_SERVER_LIB:${LD_LIBRARY_PATH:-}" \
                ldd "$path" 2>/dev/null | grep 'not found' | grep -v 'libjvm.so' || true)
            if [ -n "$found" ]; then
                missing="$missing
$found"
            fi
        fi
    done
    if [ -n "$missing" ]; then
        echo "JavaFX is missing required system libraries:$missing" >&2
        echo "On Kylin V10 Server (RPM): yum/dnf install gtk3 libXtst libXxf86vm" >&2
        echo "On Debian/Ubuntu-based Kylin: apt install libgtk-3-0 libxtst6 libxxf86vm1" >&2
        exit 1
    fi
fi

# Prefer a cache inside the program directory (server home directories are
# often read-only). Fall back to the user cache or system temp if needed.
CACHE="$APP_DIR/data/javafx-cache"
if ! mkdir -p "$CACHE" 2>/dev/null; then
    CACHE="${XDG_CACHE_HOME:-${HOME:-/tmp}/.cache}/jchm-read/javafx"
    mkdir -p "$CACHE" 2>/dev/null || CACHE="${TMPDIR:-/tmp}/jchm-read-javafx"
    mkdir -p "$CACHE" 2>/dev/null || true
fi

# Software rendering is the safest choice for servers, VMs and VNC sessions.
# Set CHM_READER_PRISM=es2 to request hardware acceleration instead.
PRISM_ORDER="${CHM_READER_PRISM:-sw}"

set -- \
    "-Dfile.encoding=UTF-8" \
    "-Djavafx.cachedir=$CACHE" \
    "-Dchmreader.books.dir=$APP_DIR/chm" \
    "-Dchmreader.data.dir=$APP_DIR/data" \
    "-Dprism.order=$PRISM_ORDER" \
    --add-modules javafx.controls,javafx.web \
    -cp "$CP" \
    com.zyl.chmreader.Launcher "$@"

# CHM_READER_DEBUG=1 sh start.sh 2>&1 | tee run.log
if [ "${CHM_READER_DEBUG:-0}" = "1" ]; then
    set -- "-Dprism.verbose=true" "-Djavafx.verbose=true" "$@"
fi

exec "$JAVA" "$@"
