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

setlocal
set "APP_DIR=%~dp0"

rem Select the bundled runtime by Windows architecture.
set "PLATFORM="
if /I "%PROCESSOR_ARCHITECTURE%"=="AMD64" set "PLATFORM=win-x64"
if /I "%PROCESSOR_ARCHITEW6432%"=="AMD64" set "PLATFORM=win-x64"
if not defined PLATFORM (
    echo This package supports Windows x64 Intel/AMD only.
    echo Detected PROCESSOR_ARCHITECTURE=%PROCESSOR_ARCHITECTURE%.
    pause
    exit /b 1
)

set "JAVA=%APP_DIR%runtime\%PLATFORM%\bin\javaw.exe"
if not exist "%JAVA%" (
    echo Bundled JDK not found: %JAVA%
    pause
    exit /b 1
)

set "FX=%APP_DIR%lib\javafx\%PLATFORM%"
if not exist "%FX%" (
    echo Bundled JavaFX not found: %FX%
    pause
    exit /b 1
)
if not exist "%APP_DIR%app\chm-reader.jar" (
    echo Application jar not found: %APP_DIR%app\chm-reader.jar
    pause
    exit /b 1
)

set "CP=%APP_DIR%app\chm-reader.jar;%APP_DIR%lib\jchmlib-v0.5.4.jar"

rem JavaFX extracts native libraries on startup. Prefer a cache inside the
rem program directory so a locked-down user profile cannot block startup.
set "CACHE=%APP_DIR%data\javafx-cache"
call :check_cache "%CACHE%"
if not errorlevel 1 goto cache_ready
set "CACHE=%LOCALAPPDATA%\jchm-read\javafx-cache"
call :check_cache "%CACHE%"
if not errorlevel 1 goto cache_ready
set "CACHE=%TEMP%\jchm-read\javafx-cache"
call :check_cache "%CACHE%"
if not errorlevel 1 goto cache_ready
echo Could not create a writable JavaFX cache directory.
pause
exit /b 1

:cache_ready
start "" "%JAVA%" "-Dfile.encoding=UTF-8" "-Djavafx.cachedir=%CACHE%" "-Dchmreader.books.dir=%APP_DIR%chm" "-Dchmreader.data.dir=%APP_DIR%data" --module-path "%FX%" --add-modules javafx.controls,javafx.web -cp "%CP%" com.zyl.chmreader.Launcher %*
exit /b 0

:check_cache
if not exist "%~1" mkdir "%~1" >nul 2>nul
> "%~1\.write-test" echo probe 2>nul
if not exist "%~1\.write-test" exit /b 1
del "%~1\.write-test" >nul 2>nul
exit /b 0
