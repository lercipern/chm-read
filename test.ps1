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

# Developer smoke tests. Opens JavaFX windows briefly and writes screenshots
# to build\webview-check.png, build\ui-check.png and build\feature-ui-check.png.
# Optional: set CHM_INDEX_TEST_FILE to a CHM that has a .hhk keyword index and
# no built-in full-text index to also exercise the index tree and page scan.
$ErrorActionPreference = 'Stop'
$project = Split-Path -Parent $MyInvocation.MyCommand.Path
& (Join-Path $project 'build.ps1')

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
    $previous = $ErrorActionPreference
    $ErrorActionPreference = 'Continue'
    $text = (& $javac -version 2>&1 | Out-String)
    $ErrorActionPreference = $previous
    if ($text -match 'javac\s+(\d+)' -and [int]$Matches[1] -ge 21) {
        $javaHome = $candidate
        break
    }
}
if (-not $javaHome) { throw 'A JDK 21 or newer is required.' }

$java = Join-Path $javaHome 'bin\java.exe'
$javac = Join-Path $javaHome 'bin\javac.exe'
$fx = Join-Path $project 'lib\javafx'
if (Test-Path (Join-Path $fx 'win-x64')) {
    $fx = Join-Path $fx 'win-x64'
}
$classes = Join-Path $project 'build\classes'
$tools = Join-Path $project 'build\tools'
$cache = Join-Path $project 'build\javafx-cache'
New-Item -ItemType Directory -Force -Path $tools, $cache | Out-Null

$toolSources = @(
    (Join-Path $project 'tools\SessionCheck.java'),
    (Join-Path $project 'tools\WebViewCheck.java'),
    (Join-Path $project 'tools\AppUiCheck.java'),
    (Join-Path $project 'tools\FeatureCheck.java'),
    (Join-Path $project 'tools\FeatureUiCheck.java')
)
& $javac -encoding UTF-8 --module-path $fx --add-modules javafx.controls,javafx.web `
    -cp "$classes;$project\lib\jchmlib-v0.5.4.jar" -d $tools $toolSources
if ($LASTEXITCODE -ne 0) { throw 'Could not compile the smoke tests.' }

$classpath = "$tools;$classes;$project\lib\jchmlib-v0.5.4.jar"
$sample = Join-Path $project 'samples\sample.chm'
$previous = $ErrorActionPreference
$ErrorActionPreference = 'Continue'

Write-Output '=== SessionCheck ==='
& $java "-Dfile.encoding=UTF-8" -cp $classpath SessionCheck $sample
if ($LASTEXITCODE -ne 0) { $ErrorActionPreference = $previous; throw 'SessionCheck failed.' }

Write-Output '=== WebViewCheck ==='
& $java "-Dfile.encoding=UTF-8" "-Djavafx.cachedir=$cache" `
    --module-path $fx --add-modules javafx.controls,javafx.web `
    -cp $classpath WebViewCheck $sample (Join-Path $project 'build\webview-check.png')
if ($LASTEXITCODE -ne 0) { $ErrorActionPreference = $previous; throw 'WebViewCheck failed.' }

Write-Output '=== AppUiCheck ==='
& $java "-Dfile.encoding=UTF-8" "-Djavafx.cachedir=$cache" `
    --module-path $fx --add-modules javafx.controls,javafx.web `
    -cp $classpath AppUiCheck $sample (Join-Path $project 'build\ui-check.png')
if ($LASTEXITCODE -ne 0) { $ErrorActionPreference = $previous; throw 'AppUiCheck failed.' }

Write-Output '=== FeatureCheck ==='
$featureData = Join-Path $project 'build\feature-data'
Remove-Item -LiteralPath $featureData -Recurse -Force -ErrorAction SilentlyContinue
$featureArgs = @($sample)
if ($env:CHM_INDEX_TEST_FILE) { $featureArgs += $env:CHM_INDEX_TEST_FILE }
& $java "-Dfile.encoding=UTF-8" "-Dchmreader.data.dir=$featureData" -cp $classpath FeatureCheck @featureArgs
if ($LASTEXITCODE -ne 0) { $ErrorActionPreference = $previous; throw 'FeatureCheck failed.' }

Write-Output '=== FeatureUiCheck ==='
Remove-Item -LiteralPath (Join-Path $project 'build\feature-ui-data') -Recurse -Force -ErrorAction SilentlyContinue
& $java "-Dfile.encoding=UTF-8" "-Djavafx.cachedir=$cache" `
    "-Dchmreader.data.dir=$(Join-Path $project 'build\feature-ui-data')" `
    --module-path $fx --add-modules javafx.controls,javafx.web `
    -cp $classpath FeatureUiCheck $sample 'CHM' (Join-Path $project 'build\feature-ui-check.png') (Join-Path $project 'build\feature-ui-search.png')
if ($LASTEXITCODE -ne 0) { $ErrorActionPreference = $previous; throw 'FeatureUiCheck failed.' }

if ($env:CHM_INDEX_TEST_FILE) {
    Write-Output '=== FeatureUiCheck (keyword index + page scan) ==='
    $indexQuery = if ($env:CHM_INDEX_TEST_QUERY) { $env:CHM_INDEX_TEST_QUERY } else { 'PuTTY' }
    Remove-Item -LiteralPath (Join-Path $project 'build\feature-ui-index-data') -Recurse -Force -ErrorAction SilentlyContinue
    & $java "-Dfile.encoding=UTF-8" "-Djavafx.cachedir=$cache" `
        "-Dchmreader.data.dir=$(Join-Path $project 'build\feature-ui-index-data')" `
        --module-path $fx --add-modules javafx.controls,javafx.web `
        -cp $classpath FeatureUiCheck $env:CHM_INDEX_TEST_FILE $indexQuery (Join-Path $project 'build\feature-ui-index.png') (Join-Path $project 'build\feature-ui-index-search.png')
    if ($LASTEXITCODE -ne 0) { $ErrorActionPreference = $previous; throw 'FeatureUiCheck (index CHM) failed.' }
}

$ErrorActionPreference = $previous
Write-Output 'All smoke tests finished. Screenshots are in build\.'
