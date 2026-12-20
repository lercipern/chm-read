<#
CHM Reader
Author: Yolo Zhang
Copyright (c) 2026 Yolo Zhang
SPDX-License-Identifier: GPL-3.0-only OR LicenseRef-CHM-Reader-Commercial
License: https://www.gnu.org/licenses/gpl-3.0.html

This software is dual-licensed under GPL-3.0-only or a commercial license.
Commercial use without GPL obligations requires a commercial license.
Contact: zylzyl2006@163.com

See LICENSE and COMMERCIAL-LICENSE.md in the project root for details.
#>

param(
    [Parameter(ValueFromRemainingArguments = $true)] [string[]] $AppArgs
)
# Builds (if needed) and starts the CHM reader. Optional argument: a .chm file.
$ErrorActionPreference = 'Stop'
$project = $PSScriptRoot
$classes = Join-Path $project 'build\classes'
$launcher = Join-Path $classes 'com\zyl\chmreader\Launcher.class'
if (-not (Test-Path $launcher)) {
    & (Join-Path $project 'build.ps1')
}

$lib = Join-Path $project 'lib'
$fxPath = Join-Path $lib 'javafx'
if (Test-Path (Join-Path $fxPath 'win-x64')) {
    $fxPath = Join-Path $fxPath 'win-x64'
}
$classpath = ((Join-Path $classes '') + ';' +
    ((Get-ChildItem $lib -Filter '*.jar' | ForEach-Object { $_.FullName }) -join ';'))

$candidates = @()
if ($env:JAVA_HOME) { $candidates += $env:JAVA_HOME }
$candidates += 'C:\Program Files\Java\jdk-21'
$candidates += (Join-Path $project 'packaging\runtime\win-x64')
$candidates += (Join-Path $project 'runtime\win-x64')
$javaHome = $null
foreach ($candidate in $candidates) {
    $java = Join-Path $candidate 'bin\java.exe'
    if (Test-Path $java) {
        $previousPreference = $ErrorActionPreference
        $ErrorActionPreference = 'Continue'
        $versionText = (& $java -version 2>&1 | Out-String)
        $ErrorActionPreference = $previousPreference
        if ($versionText -match 'version "(\d+)' -and [int]$Matches[1] -ge 21) {
            $javaHome = $candidate
            break
        }
    }
}
if (-not $javaHome) {
    throw "A JDK 21 or newer is required. Set JAVA_HOME to a JDK 21+ installation."
}

$java = Join-Path $javaHome 'bin\java.exe'
$cacheDir = Join-Path $project 'build\javafx-cache'
$booksDir = Join-Path $project 'chm'
$dataDir = Join-Path $project 'data'
New-Item -ItemType Directory -Force -Path $cacheDir, $booksDir, $dataDir | Out-Null
if ($AppArgs) {
    & $java "-Dfile.encoding=UTF-8" "-Djavafx.cachedir=$cacheDir" "-Dchmreader.books.dir=$booksDir" "-Dchmreader.data.dir=$dataDir" --module-path $fxPath --add-modules javafx.controls,javafx.web -cp $classpath com.zyl.chmreader.Launcher @AppArgs
} else {
    & $java "-Dfile.encoding=UTF-8" "-Djavafx.cachedir=$cacheDir" "-Dchmreader.books.dir=$booksDir" "-Dchmreader.data.dir=$dataDir" --module-path $fxPath --add-modules javafx.controls,javafx.web -cp $classpath com.zyl.chmreader.Launcher
}
