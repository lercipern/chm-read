# 打包说明（Windows x64 + 银河麒麟 V10 ARM64）

`dist/` 下提供两个**平台专用**归档，不再把两套 JDK 放在同一个包里：

```
jchm-reader-1.0.zip（Windows x64）
├─ start.cmd                    Windows 入口（检测 PROCESSOR_ARCHITECTURE）
├─ app/chm-reader.jar           阅读器（Main-Class: com.zyl.chmreader.Launcher）
├─ lib/jchmlib-v0.5.4.jar
├─ lib/javafx/win-x64/          JavaFX 23.0.2 Windows jar（5 个模块）
├─ runtime/win-x64/             Amazon Corretto JDK 21.0.13.1.2
├─ chm/                         默认文档目录（放入 .chm 后启动自动打开第一个）
├─ data/                        程序数据目录（书签 bookmarks.tsv）
├─ samples/sample.chm
├─ LICENSE / COMMERCIAL-LICENSE.md
├─ SOURCE/                       GPL 对应的源码快照
├─ README.txt / VERSION.txt
└─ LICENSES/jchmlib-LICENSE.txt

jchm-reader-1.0.tar.gz（银河麒麟 V10 ARM64）
├─ start.sh                     Linux 入口（检测 uname -s / uname -m）
├─ app/chm-reader.jar
├─ lib/jchmlib-v0.5.4.jar
├─ runtime/linux-aarch64/       BellSoft Liberica JDK Full 21.0.13.1+5（内置 JavaFX）
├─ chm/                        默认文档目录
├─ data/                       程序数据目录
├─ samples/sample.chm
├─ LICENSE / COMMERCIAL-LICENSE.md
├─ SOURCE/                       GPL 对应的源码快照
├─ README.txt / VERSION.txt
└─ LICENSES/jchmlib-LICENSE.txt
```

zip 中不含 `runtime/linux-aarch64`、`start.sh`；tar.gz 中不含 `runtime/win-x64`、
`lib/javafx/win-x64`、`start.cmd`。

## 为什么 Linux 用 Liberica JDK Full

官方 OpenJFX 的 `linux-aarch64` 分类器（22.0.2/23.0.2）里，`libjfxwebkit.so` 等原生库
要求 `GLIBC_2.34/2.35`。银河麒麟 V10 常见的 glibc 是 2.28，直接运行会报
`GLIBC_2.34 not found`。BellSoft Liberica JDK Full 自带 JavaFX，其 aarch64 原生库实测
最高只需要 `GLIBC_2.17`（见 `TESTING.md`），因此 Linux 运行时改用 Liberica Full，
Windows 继续使用 Corretto + 官方 JavaFX 23.0.2。

启动脚本会把 `chmreader.books.dir` 设为发行目录下的 `chm/`；程序启动时若没有命令行 CHM 参数，
会扫描该目录并打开按文件名排序的第一个 `.chm`。命令行参数优先。

Linux 的启动脚本不传 `--module-path`，而是使用 JDK 镜像自带的 JavaFX 模块：

```sh
exec "$JAVA" -Dfile.encoding=UTF-8 -Djavafx.cachedir="$CACHE" \
    --add-modules javafx.controls,javafx.web -cp "$CP" \
    com.zyl.chmreader.Launcher "$@"
```

## 重新生成

需要放到 `packaging/downloads/` 的文件：

- `amazon-corretto-21.0.13.1.2-windows-x64-jdk.zip`
  - 来源：<https://corretto.aws/downloads/latest/amazon-corretto-21-x64-windows-jdk.zip>
  - SHA-256：见 `dist/SHA256SUMS.txt` 之外，建议从 Amazon Corretto 官方校验；
- `bellsoft-jdk21.0.13.1+5-linux-aarch64-full.tar.gz`
  - 来源：<https://download.bell-sw.com/java/21.0.13.1+5/bellsoft-jdk21.0.13.1+5-linux-aarch64-full.tar.gz>
- `javafx23/javafx-{base,graphics,controls,media,web}-23.0.2-win.jar`
  - 来源：Maven Central，`org.openjfx:javafx-*:23.0.2:win`

步骤：

```bat
build.cmd
python packaging\make_package.py
```

`make_package.py` 会重新生成：

- `packaging/staging/windows/jchm-reader-1.0/`
- `packaging/staging/linux/jchm-reader-1.0/`
- `dist/jchm-reader-1.0.zip`（仅 Windows x64）
- `dist/jchm-reader-1.0.tar.gz`（仅 Linux aarch64）
- `dist/SHA256SUMS.txt`

Windows 使用 zip，Linux 使用 tar.gz（tar.gz 保留 `start.sh` 和 Linux JDK
可执行文件权限、legal 目录符号链接）。

## 验证

- Windows：从 `packaging/staging/windows/jchm-reader-1.0/` 执行 `start.cmd samples\sample.chm`，
  确认启动的 `javaw.exe` 路径为包内 `runtime\win-x64\bin\javaw.exe`。`start.cmd` 会检查
  JDK、JavaFX 和 app jar；JavaFX 缓存优先写 `<程序目录>\data\javafx-cache`，失败时回退
  到 `%LOCALAPPDATA%` 和 `%TEMP%`。
- Linux：静态检查 `bin/java` 为 ELF aarch64、`lib/modules` 包含 javafx.* 模块、
  `libjfxwebkit.so` 只要求 GLIBC 2.17、archives 中脚本和 JDK 权限为可执行。
- Linux 服务器没有图形会话时，start.sh 会明确提示 `No X11 display detected`，
  不会静默 abort；缺少 GTK3/X11 库时会用 `ldd` 列出缺失项。Linux 默认使用
  `-Dprism.order=sw` 软件渲染，可用 `CHM_READER_PRISM=es2` 覆盖；`CHM_READER_DEBUG=1`
  可输出 JavaFX 详细日志。
- 包内容检查：Windows zip 不应包含 `runtime/linux-aarch64`、`start.sh`；
  Linux tar.gz 不应包含 `runtime/win-x64`、`lib/javafx/win-x64`、`start.cmd`。
- 当前环境没有 ARM64 银河麒麟实机，因此没有在真实麒麟桌面启动测试；请在目标机执行
  `sh start.sh` 验证。麒麟桌面需有 GTK3/X11 支持（标准桌面版通常已具备）。

## 许可

本程序由 Yolo Zhang 开发，采用双许可：GPL-3.0-only 或商业许可。
两个发行包的根目录都包含 `LICENSE` 和 `COMMERCIAL-LICENSE.md`，并附带 `SOURCE/`
对应源码快照，以满足 GPL 的源码提供要求。商业使用若无法满足 GPL-3.0-only 的义务，
必须事先取得作者许可，联系 `zylzyl2006@163.com`。第三方组件仍遵循各自许可。
