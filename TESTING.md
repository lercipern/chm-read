# 测试记录

测试日期：2026-12-16 ~ 2026-12-17  
环境：Windows x64、Amazon Corretto JDK 21.0.13.1.2、JavaFX 23.0.2（Windows 分类器 jar）、jchmlib 0.5.4  
示例文档：`samples/sample.chm`（647,704 字节，标题“麦田WORD转CHM使用说明书”，编码 GBK）

全量测试退出码：0。

## 运行方式

```bat
test.cmd
```

`test.ps1` 会先调用 `build.ps1`，然后把 `tools/` 下的测试编译到 `build/tools` 并依次运行：
`SessionCheck`、`WebViewCheck`、`AppUiCheck`、`FeatureCheck`、`FeatureUiCheck`。
测试过程中会短暂弹出 JavaFX 窗口。内置 HTTP 服务绑定随机端口，所以每次运行时 URL 中的端口号都不同。

可选的“无内置 FTS、带 `.hhk` 索引”验证：

```bat
set CHM_INDEX_TEST_FILE=D:\Program Files\PuTTY\putty.chm
set CHM_INDEX_TEST_QUERY=PuTTY
test.cmd
```

## 1. SessionCheck（jchmlib + 本机 HTTP 服务）

```
home=http://127.0.0.1:63689/1.html
charset=GBK
entries=73
tocChildren=4
/ -> 302  bytes=0
/1.html -> 200 text/html; charset=GBK bytes=6584
/document.css -> 200 text/css; charset=GBK bytes=2534
/images/montinz_style.css -> 200 text/css; charset=GBK bytes=521
/no-such-page.html -> 404 text/html; charset=UTF-8 bytes=150
```

说明：

- 首页 `/1.html` 与 `document.css`、图片目录中的样式表都以 200 返回，编码正确。
- `/` 重定向到首页；不存在的页面返回 404 页面。
- `entries=73` 是过滤掉 `#...`、`$...` 系统流后的普通文件数；完整 CHM 条目（含目录和系统流）为 101 个，其中 87 个是可提取文件。
- `tocChildren=4` 是根节点 `<Top>` 下的 4 个一级目录（封面、第一章、第二章、第三章）。

## 2. WebViewCheck（JavaFX WebView 加载首页）

```
TITLE=封面
LOCATION=http://127.0.0.1:63694/1.html
SNAPSHOT=...\build\webview-check.png 1000x760
```

生成的页面渲染截图见 `docs/webview-page.png`（由 `build/webview-check.png` 复制而来）。
首页中的“麦田WORD转CHM简体中文企业版使用说明书 / Montinz Word-2-CHM v1.1”中文显示正常。

## 3. AppUiCheck（完整界面 + 目录跳转）

```
STAGE_TITLE=CHM 阅读器 - 麦田WORD转CHM使用说明书
HOME_LOCATION=http://127.0.0.1:63701/1.html
HOME_PAGE_TITLE=封面
TOC_TOP_ITEMS=4
SECOND_LOCATION=http://127.0.0.1:63701/2.html
SECOND_PAGE_TITLE=第一章 软件介绍及安装
SCREENSHOT=...\build\ui-check.png 1280x840
```

目录树选中第二个一级目录后，WebView 位置从 `/1.html` 变为 `/2.html`，页面标题变为“第一章 软件介绍及安装”，页面中的内嵌图片正常显示。

## 4. FeatureCheck（索引 / 搜索 / 书签，无 JavaFX）

```
BOOKMARK_FILE=...\build\feature-data\bookmarks.tsv
BOOKMARK_SAVED=true loaded=2 first=封面 second=/13.html#foo
BOOKMARK_ISOLATION sample=2 other=1
SAMPLE_SEARCH indexAvailable=true usedBuiltIn=true hits=6
  hit=/2.html | 第一章 软件介绍及安装 | ...
KEYWORD_INDEX_SAMPLE=27 first=CHM设置 -> /13.html
URL_ROUNDTRIP=/13.html#abc
INDEXED_CHM indexEntries=957 indexFile=/index.hhk
  firstIndex=-4 -> /using-cmdline-ipversion.html children=0
INDEXED_SEARCH indexAvailable=false usedBuiltIn=false hits=20
  firstScanHit=/config-address-family.html | ‘Internet protocol version’ | ...
FEATURE_CHECK_OK
```

说明：

- 书签保存后能按 CHM 文档原样读回，且不会影响其他 CHM 文档的书签。
- `sample.chm` 含内置 FTS 索引：`usedBuiltIn=true`，搜索“软件”得到 6 条结果。
- `sample.chm` 的 `#SYSTEM` 记录中没有登记索引文件名（`getIndexFile()` 为空），但目录中实际有 `/doc.hhk`；回退扫描目录后解析出 27 个关键字索引条目，第一条为“CHM设置 -> /13.html”，与 Windows 自带 HTML Help 查看器“索引”页显示的内容一致。
- PuTTY 手册（可选测试文件）没有内置 FTS，但有 `/index.hhk`：解析出 957 个索引条目，逐页扫描“PuTTY”得到结果（上限 20 条）。
- 带锚点的 URL 与 CHM 目标路径可往返转换：`/13.html#abc`。

## 5. FeatureUiCheck（完整界面的搜索、高亮、书签）

对 `sample.chm` 输入查询 `CHM`：

```
HOME_LOCATION=http://127.0.0.1:63712/1.html
HOME_TITLE=封面
INDEX_TOP_ITEMS=27
SEARCH_MODE=全文搜索（内置索引）：10 条结果
SEARCH_COUNT=10
RESULT_LOCATION=http://127.0.0.1:63712/2.html
RESULT_TITLE=第一章 软件介绍及安装
HIGHLIGHT_MARKS=6
BOOKMARK_COUNT=1
SCREENSHOT=...\build\feature-ui-search.png 1280x840
SCREENSHOT=...\build\feature-ui-check.png 1280x840
```

可选的对 PuTTY 手册（无 FTS、有 `.hhk`）测试：

```
HOME_LOCATION=http://127.0.0.1:63720/index.html
HOME_TITLE=PuTTY User Manual
INDEX_TOP_ITEMS=957
SEARCH_MODE=全文搜索（逐页扫描，该文档无内置索引）：200 条结果
SEARCH_COUNT=200
RESULT_LOCATION=http://127.0.0.1:63720/config-address-family.html
RESULT_TITLE=‘Internet protocol version’
HIGHLIGHT_MARKS=2
BOOKMARK_COUNT=1
SCREENSHOT=...\build\feature-ui-index-search.png 1280x840
SCREENSHOT=...\build\feature-ui-index.png 1280x840
```

说明：

- 测试自动在搜索框输入查询、触发搜索、双击第一条结果；`HIGHLIGHT_MARKS` 是在页面 DOM 中执行 `document.querySelectorAll('mark').length` 的结果，验证关键词高亮实际生效。
- 测试随后触发“添加当前页”，书签列表数量变为 1，并验证书签项能正常渲染。
- 界面截图：`docs/screenshot.png`（搜索高亮 + 书签页）与 `docs/search-results.png`（搜索结果列表）。

## 备注

- 测试通过 `-Djavafx.cachedir=<project>/build/javafx-cache` 指定 JavaFX 本机库缓存目录，避免依赖用户目录写权限。
- 书签测试通过 `-Dchmreader.data.dir=<project>/build/...` 把数据文件放到 `build` 下，不依赖用户目录。
- JavaFX 23 在关闭窗口时可能打印 `-fx-text-background-color` CSS 警告，为 JavaFX 清理阶段日志，不影响页面显示与功能。
- 以上结果在 JDK 21（Amazon Corretto 21.0.13.1.2）与 JavaFX 23.0.2 上获得；项目脚本支持 JDK 21 及以上。
- 发行包中的 Windows 运行时与本机测试环境一致：Corretto 21 + JavaFX 23.0.2；Linux aarch64 使用 BellSoft Liberica JDK Full 21（内置 JavaFX）。

## 6. 打包发行版检查

平台专用发行包：
- `dist/jchm-reader-1.0.zip`（234.0 MB，解压约 370.3 MB）：仅 Windows x64，包含 `runtime/win-x64`、`lib/javafx/win-x64`、`start.cmd`，不包含 Linux 运行时、Linux JavaFX 或 `start.sh`。
- `dist/jchm-reader-1.0.tar.gz`（322.0 MB，解压约 583.4 MB）：仅 Linux aarch64，包含 `runtime/linux-aarch64`（内置 JavaFX）、`start.sh`，不包含 Windows 运行时、Windows JavaFX 或 `start.cmd`。

`dist/SHA256SUMS.txt` 中的 SHA-256 校验通过。

- Windows 运行时：`runtime/win-x64/bin/java.exe` 报告
  `openjdk version "21.0.13.1" 2026-11-17 LTS`、`Corretto-21.0.13.1.2`。
- Linux 运行时：`runtime/linux-aarch64/bin/java` 是 ELF aarch64（e_machine=183），
  `bin/java`、`bin/javac`、`lib/jspawnhelper` 等权限保留为可执行；
  `lib/javafx.properties` 为 `javafx.version=21.0.13.1+1`；
  `lib/modules` 中包含 `javafx.base/controls/fxml/graphics/media/swing/web` 模块。
- Linux 的 JavaFX 原生库 `libjfxwebkit.so`、`libglass.so` 等实测只要求 GLIBC 2.17
  （官方 OpenJFX 23.0.2 aarch64 的 webkit/glass 要求 GLIBC 2.34/2.35，因此不适合旧版麒麟 V10）。
- 在 Windows 上实际执行发行包目录中的 `start.cmd samples\sample.chm`：
  窗口标题为“CHM 阅读器 - 麦田WORD转CHM使用说明书”，进程路径为发行包内的
  `runtime\win-x64\bin\javaw.exe`，确认使用了内置 JDK。
- Windows 缓存测试：当 `%LOCALAPPDATA%` 写入被拒绝时，旧 `start.cmd` 会把 JavaFX
  本机库缓存放在该目录，`javaw.exe` 会静默退出；新 `start.cmd` 优先使用
  `<程序目录>\data\javafx-cache`，失败再回退到 `%LOCALAPPDATA%` 和 `%TEMP%`。
  重新解压 Windows zip 后执行 `start.cmd` 已验证窗口正常出现，缓存写入 `data\javafx-cache`。
- 默认目录测试：把 `sample.chm` 复制为发行包 `chm\test.chm`，不带参数执行 `start.cmd`，
  程序自动打开了该文件（窗口标题仍为“CHM 阅读器 - 麦田WORD转CHM使用说明书”），
  确认 `chmreader.books.dir` 与默认 CHM 扫描逻辑生效。
- 书签目录：启动脚本把 `chmreader.data.dir` 指向发行目录的 `data/`；如果程序目录不可写，
  `BookmarkStore` 依次回退到 `~/.chm-reader` 和系统临时目录，避免因用户目录权限限制导致保存失败。
- 书签失败原因排查：`C:\Users\zyl\.chm-reader\bookmarks.tsv` 当时为 0 字节，向该目录创建文件返回
  “访问被拒绝”；这是运行环境对用户目录写入的限制，不是书签编码/读取逻辑错误。
  把 `chmreader.data.dir` 指向不可写的 `C:\Users\zyl\.chm-reader` 后，程序自动选择了
  `<project>\data\bookmarks.tsv` 且 `SAVED=true`。
- 用发行包内的 `app/chm-reader.jar` 配合 JavaFX 21.0.6（Windows）也成功启动，
  说明针对 JavaFX 23 编译的程序可在 JavaFX 21 运行时上运行；Linux 的 Liberica Full
  内置 JavaFX 为 21.0.13.1+1。
- 归档中 `start.sh` 的权限为 0755，Linux JDK 的 `bin/java` 为 0755/0775；
  Legal 目录的 227 个符号链接在 tar.gz 中保留（zip 中以符号链接条目保留）。
- 许可检查：`src/main/java`、`tools`、`packaging/make_package.py`、PowerShell/CMD/Shell
  脚本和 CSS 共 24 个代码文件都包含 `Author: Yolo Zhang` 和 GPL-3.0-only / 商业许可双许可头；
  两个发行包根目录包含 `LICENSE`、`COMMERCIAL-LICENSE.md`，并附带 `SOURCE/` 对应源码，
  `app/chm-reader.jar` 内也打包了这两份许可文件。
- 双许可界面检查：程序“帮助”菜单包含“开源许可与商业授权”，点击后正常打开同标题对话框
  （对话框标题与菜单项均已实际验证；About 内容仍保持“超越科技V1.0  yolo”）。
- 由于本机没有 ARM64 的银河麒麟 V10 实机，Linux 端完成了架构、模块、GLIBC
  与启动脚本路径的静态检查，未做真实麒麟桌面环境启动测试。
