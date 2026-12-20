@echo off

rem CHM Reader
rem Author: Yolo Zhang
rem Copyright (c) 2026 Yolo Zhang
rem SPDX-License-Identifier: GPL-3.0-only OR LicenseRef-CHM-Reader-Commercial
rem License: https://www.gnu.org/licenses/gpl-3.0.html
rem
rem This software is dual-licensed under GPL-3.0-only or a commercial license.
rem Commercial use without GPL obligations requires a commercial license.
rem Contact: zylzyl2006@163.com
rem
rem See LICENSE and COMMERCIAL-LICENSE.md in the project root for details.

powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0build.ps1" %*
