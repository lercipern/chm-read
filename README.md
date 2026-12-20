# CHM 阅读器（JavaFX WebView + jchmlib）

一个用 **JavaFX WebView** 显示、用 **jchmlib** 解析的 CHM（Microsoft Compiled HTML Help）阅读器。

> 作者：Yolo Zhang  
> 许可：GPL-3.0-only 或商业许可（双许可；商业使用无法满足 GPL 义务时需取得作者商业授权，联系 zylzyl2006@163.com）

- 左侧五个标签：**目录**、**索引**、**搜索**、**书签**、**文件**
- 右侧使用 JavaFX WebView 渲染页面
- 不把 CHM 解压到磁盘；页面和图片通过内置的本机回环 HTTP 服务按需读取
- **目录**：解析 `.hhc` 大纲树，点击跳转
- **索引**：解析 `.hhk` 关键字索引树，点击跳转
- **搜索**：全文搜索。CHM 有内置 FTS 索引时优先使用，否则逐页扫描；结果带标题、摘要和路径，打开后自动高亮关键词
- **书签**：把当前页（可带 `#锚点`）加入书签，按 CHM 文档分别保存，重启后仍在
- 支持后退 / 前进 / 首页 / 刷新 / 缩放
- 支持 `ms-its:`、`mk:@MSITStore:` 形式的同 CHM 内部链接
- 外部 `http(s)` 链接交给系统浏览器打开

![界面截图](docs/screenshot.png)

搜索界面：

![搜索界面](docs/search-results.png)

## 环境要求

- Windows x64（`lib/javafx/` 中放的是 JavaFX 23.0.2 的 Windows `-win` 分类器 jar）
- JDK **21 或更高**（JavaFX 23.0.2 按 Java 21 编译；脚本会在 `JAVA_HOME`、`C:\Program Files\Java\jdk-21`、`packaging\runtime\win-x64` 等位置查找可用的 JDK）
- 支持 Linux aarch64 的发行版见文末“打包发行版”；当前源码工程用于 Windows 开发与测试
- 不需要 Maven / Gradle，编译运行都不联网

## 快速开始

```bat
cd jchm-read

:: 启动后自己选择 CHM
run.cmd

:: 或者直接指定一个 CHM 打开
run.cmd "D:\docs\操作手册.chm"

:: 只重新编译
build.cmd
```

也可以直接调用 javac/java（假设 `JAVA_HOME` 指向 JDK 21+）：

```powershell
$fx = "lib\javafx"
$cp = "build\classes;lib\jchmlib-v0.5.4.jar"
javac -encoding UTF-8 --module-path $fx --add-modules javafx.controls,javafx.web `
    -cp $cp -d build\classes (Get-ChildItem src\main\java -Recurse -Filter *.java | ForEach-Object FullName)
Copy-Item src\main\resources\* build\classes -Recurse -Force
java --module-path $fx --add-modules javafx.controls,javafx.web `
    -Djavafx.cachedir=build\javafx-cache -cp $cp com.zyl.chmreader.Launcher samples\sample.chm
```

脚本使用 `--module-path` 加载 JavaFX（运行时需要），应用类和 jchmlib 仍在 classpath 上。
`-Djavafx.cachedir` 让 JavaFX 把本机库解压到项目 `build\javafx-cache`，不写用户目录；
如果省略该项，JavaFX 默认使用 `%USERPROFILE%\.openjfx\cache`。

示例文件：`samples\sample.chm`（麦田 WORD 转 CHM 使用说明书）。

默认目录：把 `.chm` 文件放入项目/发行包根目录下的 `chm\` 文件夹，启动程序且没有指定命令行参数时，
会自动打开该文件夹中按文件名排序的第一个 `.chm`。命令行参数指定的 CHM 优先；`chm` 为空时显示欢迎页。

## 快捷键

| 操作 | 快捷键 |
| --- | --- |
| 打开 CHM | `Ctrl+O` |
| 关闭文档 | `Ctrl+W` |
| 退出 | `Ctrl+Q` |
| 后退 / 前进 | `Alt+Left` / `Alt+Right` |
| 首页 | `Ctrl+Home` |
| 刷新 | `F5` |
| 添加当前页为书签 | `Ctrl+D` |
| 放大 / 缩小 / 重置缩放 | `Ctrl+=` / `Ctrl+-` / `Ctrl+0` |

## 界面说明

- **目录**：点击带路径的目录项跳转到对应页面；没有路径的分组项点击即展开/折叠。
- **索引**：CHM 有 `.hhk` 时显示关键字索引树（支持层级）；点击带目标的条目跳转。没有索引时显示“该文档没有关键字索引”。
- **搜索**：输入关键词后按回车或点击“搜索”。多个词用空格分隔（都出现才算匹配），双引号可括起短语；双击结果或按回车打开，页面中的命中词会以黄色高亮并滚动到第一个命中处。结果上限 200 条。
- **书签**：工具栏上方的“书签”菜单或左侧书签页的“添加当前页”可以把当前页（含 `#锚点`）加入书签；双击打开，删除键或“删除选中”移除。Ctrl+D 是添加快捷键。
- **文件**：列出 CHM 内除 `#...`、`$...` 系统流之外的文件，顶部可按名称筛选；双击或回车打开。
- **页面**：点击页面内的链接会在 WebView 中打开，支持相对路径、CSS、图片、iframe；地址栏不可编辑（阅读器模式）。
- **历史**：页面内链接跳转也会记入历史，工具栏和菜单的后退/前进对它们同样有效。
- **帮助 → 开源许可与商业授权**：显示版权、双许可说明、商业授权联系方式，并提示查看程序目录中的 `LICENSE` 和 `COMMERCIAL-LICENSE.md`。

## 实现结构

```
jchm-read/
├─ src/main/java/com/zyl/chmreader/
│  ├─ Launcher.java        普通 main 入口（不继承 Application，方便在 classpath 上启动）
│  ├─ ChmReaderApp.java    JavaFX 界面、五个标签页、历史、搜索/书签/链接处理
│  ├─ ChmSession.java      jchmlib 封装 + 本机 HTTP 服务 + 关键字索引入口
│  ├─ ChmSearchService.java 全文搜索（内置 FTS 索引 + 逐页扫描回退）
│  ├─ ChmIndexEntry.java   .hhk 索引条目
│  ├─ HhkIndexParser.java  .hhk 索引 HTML 解析器
│  ├─ Bookmark.java        书签模型
│  ├─ BookmarkStore.java   书签持久化（TSV/Base64）
│  └─ HtmlText.java        HTML 实体/纯文本/标题处理
├─ src/main/resources/reader.css
├─ LICENSE                  GPL-3.0-only 全文 + 双许可说明
├─ COMMERCIAL-LICENSE.md   商业授权说明（联系作者）
├─ lib/javafx/             JavaFX 23.0.2（base/graphics/controls/media/web，Windows）
├─ lib/jchmlib-v0.5.4.jar  jchmlib
├─ chm/                    默认 CHM 目录（放入 .chm 后启动自动打开第一个）
├─ data/                   书签数据目录（bookmarks.tsv）
├─ samples/sample.chm
├─ build.ps1 / run.ps1
├─ build.cmd / run.cmd
├─ test.ps1 / test.cmd     冒烟测试
├─ docs/                   界面与页面截图
└─ tools/                  开发用冒烟测试（非运行依赖）
```

数据流：

```
ChmReaderApp（JavaFX UI）
   ├─ TreeView  ← ChmFile.getTopicsTree()
   ├─ ListView  ← ChmFile.enumerate(...)
   └─ WebView/WebEngine
            │  http://127.0.0.1:<随机端口>/...
            ▼
      ChmSession（com.sun.net.httpserver，仅绑定回环地址）
            │  ChmFile.resolveObject(path) / retrieveObject(unit, 0, length)
            ▼
      jchmlib  →  .chm 文件
```

关键点：

- `ChmSession` 在构造时用 `new ChmFile(path)` 读取 CHM 头部、目录和 `#SYSTEM` 元数据，然后启动只监听 `127.0.0.1` 的 HTTP 服务。
- 请求 `/1.html` 时，用 `resolveObject("/1.html")` 找到条目，用 `retrieveObject(unit, 0, length)` 解压内容，再根据扩展名返回 `Content-Type`。
- 文本类响应会带上 jchmlib 检测出的编码（例如示例为 `GBK`），这样 WebView 能正确显示中文。
- WebView 请求的同一页面内相对资源（`document.css`、`images/...`）由浏览器按 URL 解析后发到同一个本地服务，所以不需要给 HTML 注入额外代码。
- 目录树直接来自 `ChmFile.getTopicsTree()`（解析 `/#TOC` 下的 `.hhc`）。
- CHM 中没有首页时，会依次尝试 `/index.html`、`/default.htm` 等，最后退回第一个 HTML 文件。
- `GET` 之外的方法返回 405；找不到的条目返回 404 页面；过大条目拒绝返回。
- 全文搜索首先检查 `ChmFile.getIndexSearcher().notSearchable`：可用时调用 `search(query, false, false, 200)` 使用 CHM 自带的 `$FIftiMain` 索引；若索引不存在或没有结果，则用 `ChmSearchService` 扫描所有 HTML/TXT 页面（去掉标签后做不区分大小写的子串匹配，支持多词 AND 和引号短语）。
- 搜索在后台线程中执行，关闭文档时会取消；搜索结果显示在左侧“搜索”页，打开结果时把查询词记入 `pendingHighlightQuery`，页面加载完成后用注入的 JavaScript 高亮文本节点。
- 关键字索引通过 `ChmFile.getIndexFile()` 或回退查找 `.hhk` 文件，取出后用 `HhkIndexParser` 解析成树；条目目标可以是带 `#fragment` 的路径。当 `#SYSTEM` 中的索引文件名缺失时（例如示例 CHM 实际有 `/doc.hhk` 但 `getIndexFile()` 为空），会列出 CHM 目录中的 `.hhk` 条目作为回退，因此能显示与 Windows 自带 HTML Help 查看器一致的索引。
- 书签按 CHM 绝对路径分组保存在程序目录的 `data\bookmarks.tsv`（启动器通过 `-Dchmreader.data.dir` 传入；如果该目录不可写，会自动回退到 `%USERPROFILE%\.chm-reader` 或 `~/.chm-reader`，再回退到系统临时目录）。每行 Base64 编码“文档路径 / 标题 / 目标”，避免中文、制表符和换行转义问题。

## 验证

项目自带五个开发用冒烟测试，`test.cmd` 会编译并依次运行它们：

1. `tools/SessionCheck.java`：不启动 JavaFX，只验证 `ChmSession` 与 HTTP 服务。
2. `tools/WebViewCheck.java`：启动 JavaFX WebView，加载首页并保存 PNG 截图。
3. `tools/AppUiCheck.java`：启动完整阅读器界面，等待首页加载，选中第二个目录项验证跳转，并保存窗口截图。
4. `tools/FeatureCheck.java`：不启动 JavaFX，验证书签存取隔离、内置全文索引搜索、URL 往返、`.hhk` 索引解析，以及无 FTS 索引文档的逐页扫描。
5. `tools/FeatureUiCheck.java`：启动完整界面，自动输入查询、触发搜索、双击结果、检查 `mark` 高亮数量并添加书签；可截图搜索列表和书签页。

```bat
test.cmd

:: 可选：额外验证带 .hhk 索引、无内置 FTS 的 CHM
set CHM_INDEX_TEST_FILE=D:\path\to\manual.chm
set CHM_INDEX_TEST_QUERY=PuTTY
test.cmd
```

测试会短暂弹出 JavaFX 窗口，输出和截图分别写入 `build\`。最近一次结果记录在 [TESTING.md](TESTING.md)。

## 已知限制

- JavaFX WebView 的 WebKit 版本较旧，对现代 JavaScript/CSS 特性支持有限；CHM 中的脚本会执行，请只打开可信来源的文档。
- PDF、音视频等类型不保证能在 WebView 中直接显示（对应的文件仍可被识别，但不是阅读器的主要目标）。
- 关键字索引只来自 `.hhk` 文件，只做树形浏览，没有索引页内的输入过滤；格式异常的 `.hhk` 可能解析不全。
- 逐页全文搜索是线性扫描，适合中小型 CHM；没有建立可复用的自定义持久索引。搜索语法（引号短语、多词 AND）在扫描路径下按字面不区分大小写匹配，不支持正则表达式。
- 书签按 CHM 文档绝对路径保存，不支持重命名/排序/分组；数据文件位置见上。
- 搜索高亮只作用于主文档的文本节点，不处理 iframe 内部页面；页面加载后高亮所有匹配词并滚动到第一个。
- 跨 CHM 的 `ms-its:其他文件.chm::/...` 链接不会加载其他 CHM（只处理当前文档内的目标）；外部 `http(s)` 链接会在系统浏览器打开。
- jchmlib 没有公开的 `close()`，关闭文档时通过反射尽力关闭其 `RandomAccessFile`；个别系统上释放文件句柄可能滞后到 GC。
- `lib/javafx/` 里是 Windows 版 JavaFX jar；在 Linux/macOS 上运行需要换成对应平台的 JavaFX 23.0.2 jar。
- JavaFX 23 在关闭窗口时，控制台偶尔会打印 `-fx-text-background-color` 相关的 CSS 警告；这是 JavaFX 自身的清理日志，不影响页面显示（截图与跳转测试均正常）。

## 第三方组件

- [jchmlib](https://github.com/chimenchen/jchmlib) v0.5.4，Apache License 2.0
- OpenJFX / JavaFX 23.0.2（base、graphics、controls、media、web），来自 Maven Central
- 打包发行版使用 Amazon Corretto 21.0.13.1.2，GPLv2 with Classpath Exception

测试记录见 `TESTING.md`（运行 `tools` 下的冒烟测试后更新）。

## 开源许可与商业授权（双许可）

- 作者：**Yolo Zhang**
- 开源许可：**GNU GPL v3.0 only（GPL-3.0-only）**，OSI 认可的开源许可
- 商业许可：作者提供的单独商业授权
- GPL 文本：<https://www.gnu.org/licenses/gpl-3.0.html>，完整文本见项目根目录 [LICENSE](LICENSE)
- 商业授权说明：[COMMERCIAL-LICENSE.md](COMMERCIAL-LICENSE.md)

本程序采用双许可模式，使用者可以任选其一：

1. **GPL-3.0-only**：可以商业使用，但必须遵守 GPL 的义务（例如分发时提供对应源代码、保留许可和版权声明等）；
2. **商业许可**：如果不希望受 GPL 义务约束（例如闭源分发、专有软件集成），必须事先取得作者 Yolo Zhang 的书面商业授权。

商业授权联系：**zylzyl2006@163.com**。商业许可的范围、费用和条款由作者单独约定，仓库中的
`COMMERCIAL-LICENSE.md` 只是授权说明，不构成已经授予的商业许可。

第三方组件（jchmlib、JavaFX、JDK 等）仍分别遵循其自身许可。

## 打包发行版（Windows x64 + 银河麒麟 V10 ARM64）

`dist/` 下提供两个平台专用发行包：

- `jchm-reader-1.0.zip`：**仅 Windows x64**，只包含 Corretto JDK 21.0.13.1.2、JavaFX 23.0.2（Windows jar）和 `start.cmd`；不包含 Linux JDK、Linux JavaFX 或 `start.sh`
- `jchm-reader-1.0.tar.gz`：**仅银河麒麟 V10 ARM64**，只包含 BellSoft Liberica JDK Full 21.0.13.1+5（内置 JavaFX）和 `start.sh`；不包含 Windows JDK、Windows JavaFX 或 `start.cmd`

两个包都包含阅读器程序、jchmlib、`chm/` 默认文档目录、`data/` 书签数据目录、示例文档、
`LICENSE`、`COMMERCIAL-LICENSE.md`，以及 `SOURCE/` 对应源码目录（GPL 分发要求）。

Linux 侧选用 Liberica Full 而不是官方 OpenJFX aarch64 jar，是因为官方 JavaFX 23.0.2 的 `libjfxwebkit.so` 等原生库要求 GLIBC 2.34/2.35，在旧版银河麒麟 V10 上无法加载；Liberica Full 的 JavaFX 兼容更旧的 glibc。

Windows 的 `start.cmd` 检测 `PROCESSOR_ARCHITECTURE` 并调用 `runtime\win-x64\bin\javaw.exe`；Linux 的 `start.sh` 检测 `uname -s`/`uname -m`，在 `aarch64` 上调用 `runtime/linux-aarch64/bin/java`。发行包不要求系统预装 Java。

重新打包（需要先准备 `packaging/downloads/` 下的 Corretto JDK 与 JavaFX 23.0.2 jar）：

```bat
build.cmd
python packaging\make_package.py
```

注意：Windows 版是 x64（Intel/AMD 64 位）；32 位 Windows 不在支持范围，因为 JavaFX 23 没有 32 位 Windows 构建。银河麒麟 V10 ARM64 版本需要系统有 GTK3/X11 图形库（标准桌面版通常自带）。打包所需的下载文件放在 `packaging/downloads/`；`make_package.py` 会把 Windows 的 JavaFX 和 Linux 的 Liberica Full JDK 放进 `dist` 归档。下载地址和打包细节见 [packaging/README.md](packaging/README.md)。

发行包校验结果（详见 [TESTING.md](TESTING.md)）：Windows 的 `start.cmd` 已实际启动并确认使用包内 `runtime\win-x64\bin\javaw.exe`；Linux 端已静态确认 aarch64 ELF、JavaFX 模块、GLIBC 2.17 需求及脚本权限。当前没有 ARM64 麒麟实机，未做真实麒麟桌面启动测试，建议在目标机器上执行 `sh start.sh` 验证。
