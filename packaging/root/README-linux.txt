超越科技 CHM 阅读器 V1.0（银河麒麟 V10 ARM64）
===========================================

本包只包含 Linux aarch64（ARM64）运行时，无需系统安装 Java：
  - BellSoft Liberica JDK Full 21.0.13.1+5
  - JavaFX 21.0.13.1+1（已内置在 Liberica JDK Full 中）
  - jchmlib 0.5.4

启动方式
--------

解压后执行：

    sh start.sh
    sh start.sh /home/user/操作手册.chm

如果 start.sh 有执行权限，也可以直接执行：

    ./start.sh

start.sh 会根据 uname -s / uname -m 判断系统，并调用包内
runtime/linux-aarch64/bin/java。

默认打开
--------

把 .chm 文件放到程序目录下的 chm 文件夹，启动且没有命令行参数时，会自动打开该
文件夹中按文件名排序的第一个 .chm。命令行参数指定的 CHM 优先；chm 为空时显示欢迎页。

说明
----

  - 本压缩包不包含 Windows 运行时和 Windows JavaFX。
  - 银河麒麟系统需要桌面环境及 GTK3/X11 图形库；标准桌面版 V10 通常已经自带。
  - Linux 端使用 Liberica JDK Full 自带的 JavaFX。实测其 libjfxwebkit.so、libglass.so
    等原生库只要求 GLIBC 2.17，兼容旧版麒麟 V10；官方 OpenJFX 23.0.2 的 aarch64
    构建要求 GLIBC 2.34/2.35，容易在旧系统上启动失败。
  - 书签保存在程序目录的 data/bookmarks.tsv；如果该目录不可写，会回退到
    ~/.chm-reader/bookmarks.tsv，再回退到系统临时目录。
  - JavaFX 本机库缓存位于 ${XDG_CACHE_HOME:-~/.cache}/jchm-read/javafx。
  - 如果提示没有权限执行 start.sh，可先执行：chmod +x start.sh

服务器启动排查
--------------

本程序是 JavaFX 桌面程序，需要图形显示环境。通过纯 SSH 终端（没有 DISPLAY）运行时，
start.sh 会提示 “No X11 display detected”；此时请在本机桌面、VNC/X2Go/远程桌面会话中运行，
或使用带 X11 转发的 SSH（ssh -X）。

如果提示 “已放弃（核心已转储）/ Aborted (core dumped)”：

  1. 先看 start.sh 输出的缺少库提示；常见缺少 libgtk-3、libXtst、libXxf86vm 等，
     麒麟 V10 服务器一般可执行：
       sudo yum install -y gtk3 libXtst libXxf86vm
     Debian/Ubuntu 系的麒麟可执行：
       sudo apt install -y libgtk-3-0 libxtst6 libxxf86vm1
  2. 检查图形环境：
       echo "DISPLAY=$DISPLAY WAYLAND_DISPLAY=$WAYLAND_DISPLAY"
       ldd runtime/linux-aarch64/lib/libglassgtk3.so | grep "not found"
       ldd runtime/linux-aarch64/lib/libjfxwebkit.so | grep "not found"
  3. 如果看到 `libjvm.so => not found`，这是旧版 start.sh 单独运行 ldd 时没有把
     内置 JDK 的 lib/server 加入搜索路径造成的误报（libjvm.so 在
     runtime/linux-aarch64/lib/server 中）；新版启动脚本已修复，不是系统缺库。
  4. 采集详细日志后反馈：
       CHM_READER_DEBUG=1 sh start.sh 2>&1 | tee run.log
     Linux 默认使用软件渲染（-Dprism.order=sw），可避免服务器/虚拟机/GPU 驱动问题；
     如需硬件加速可尝试：
       CHM_READER_PRISM=es2 sh start.sh

目录结构
--------

  start.sh                Linux 启动脚本
  app/chm-reader.jar      阅读器程序
  lib/jchmlib-v0.5.4.jar  CHM 解析库
  runtime/linux-aarch64/  BellSoft Liberica JDK Full 21（内置 JavaFX）
  chm/                    默认 CHM 目录
  data/                   书签数据目录
  samples/sample.chm      示例文档（可选）
  LICENSE                 GPL-3.0-only 全文与双许可说明
  COMMERCIAL-LICENSE.md   商业授权说明
  SOURCE/                 对应源码（GPL 分发附带）

程序功能
--------

包含目录、关键字索引、全文搜索、书签（Ctrl+D 添加当前页）、文件列表、
后退/前进、首页、刷新和页面缩放。页面由本机回环 HTTP 服务从 CHM 按需读取，
不需要先整体解压 CHM。程序内“帮助 → 开源许可与商业授权”可查看版权和许可信息。

开源许可与商业授权（双许可）
--------------------------

本程序由 Yolo Zhang 采用双许可模式发布，使用者可以任选其一：
  1. GNU GPL v3.0 only（GPL-3.0-only）开源许可。可以商业使用，但必须
     遵守 GPL 义务（分发时提供对应源代码、保留许可和版权声明等）。
  2. 单独的 Commercial License（商业许可）。如果商业使用无法满足
     GPL-3.0-only 义务（例如闭源分发），必须事先取得作者的书面许可。

商业授权联系：zylzyl2006@163.com
完整开源协议见包内 LICENSE 文件；商业授权说明见 COMMERCIAL-LICENSE.md。

第三方组件
----------

  - BellSoft Liberica JDK Full 21（OpenJDK），GPLv2 with Classpath Exception；
    JDK 目录中附有 license/legal 文件，JavaFX 使用其内置版本。
  - jchmlib 0.5.4，Apache License 2.0。
