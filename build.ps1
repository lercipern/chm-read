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

# Compiles the reader with the JDK's javac. Needs a JDK 21 or newer
# (JavaFX 23.0.2 is compiled for Java 21). No Maven/Gradle and no network.
$ErrorActionPreference = 'Stop'
$project = Split-Path -Parent $MyInvocation.MyCommand.Path
$lib = Join-Path $project 'lib'
$classpath = (Get-ChildItem $lib -Recurse -Filter '*.jar' | ForEach-Object { $_.FullName }) -join ';'
if (-not $classpath) {
    throw "No jar files found in $lib"
}

$candidates = @()
if ($env:JAVA_HOME) { $candidates += $env:JAVA_HOME }
$candidates += 'C:\Program Files\Java\jdk-21'
$candidates += (Join-Path $project 'packaging\runtime\win-x64')
$candidates += (Join-Path $project 'runtime\win-x64')
$candidates += (Get-ChildItem 'C:\Program Files\Java' -Directory -ErrorAction SilentlyContinue |
    Where-Object { $_.Name -like 'jdk-*' } | Sort-Object Name -Descending |
    ForEach-Object { $_.FullName })

$javaHome = $null
foreach ($candidate in ($candidates | Select-Object -Unique)) {
    $javac = Join-Path $candidate 'bin\javac.exe'
    if (-not (Test-Path $javac)) { continue }
    $previousPreference = $ErrorActionPreference
    $ErrorActionPreference = 'Continue'
    $versionText = (& $javac -version 2>&1 | Out-String)
    $ErrorActionPreference = $previousPreference
    if ($versionText -match 'javac\s+(\d+)' -and [int]$Matches[1] -ge 21) {
        $javaHome = $candidate
        break
    }
}
if (-not $javaHome) {
    throw "A JDK 21 or newer is required. Set JAVA_HOME to a JDK 21+ installation."
}

$build = Join-Path $project 'build'
$classes = Join-Path $build 'classes'
if (Test-Path $classes) {
    Remove-Item -LiteralPath $classes -Recurse -Force
}
New-Item -ItemType Directory -Force -Path $classes | Out-Null

$sources = Get-ChildItem (Join-Path $project 'src\main\java') -Recurse -Filter '*.java' |
    ForEach-Object { $_.FullName }
& (Join-Path $javaHome 'bin\javac.exe') -encoding UTF-8 -cp $classpath -d $classes $sources
if ($LASTEXITCODE -ne 0) {
    throw "Compilation failed (exit code $LASTEXITCODE)."
}

$resources = Join-Path $project 'src\main\resources'
if (Test-Path $resources) {
    Copy-Item -Path (Join-Path $resources '*') -Destination $classes -Recurse -Force
}
Write-Output "Build OK: $classes"
