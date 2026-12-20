超越科技 CHM 阅读器 V1.0（Windows x64）
=====================================

本包只包含 Windows x64（Intel/AMD 64 位）运行时，无需系统安装 Java：
  - Amazon Corretto JDK 21.0.13.1.2
  - OpenJFX / JavaFX 23.0.2
  - jchmlib 0.5.4

启动方式
--------

双击 start.cmd，或在命令行执行：

    start.cmd
    start.cmd "D:\docs\操作手册.chm"

start.cmd 会检测 PROCESSOR_ARCHITECTURE，并调用包内 runtime\win-x64\bin\javaw.exe。

默认打开
--------

把 .chm 文件放到程序目录下的 chm 文件夹，启动且没有命令行参数时，会自动打开该
文件夹中按文件名排序的第一个 .chm。命令行参数指定的 CHM 优先；chm 为空时显示欢迎页。

说明
----

  - Windows 版本为 64 位（x64）；32 位 Windows 不支持，因为 JavaFX 23 没有 32 位构建。
  - 书签保存在程序目录的 data\bookmarks.tsv；如果该目录不可写，会回退到
    %USERPROFILE%\.chm-reader\bookmarks.tsv，再回退到系统临时目录。
  - JavaFX 本机库缓存优先使用程序目录的 data\javafx-cache；如果该目录不可写，
    回退到 %LOCALAPPDATA%\jchm-read\javafx-cache 或系统临时目录。
  - 本压缩包不包含 Linux / ARM 运行时。

目录结构
--------

  start.cmd               Windows 启动脚本
  app/chm-reader.jar      阅读器程序
  lib/jchmlib-v0.5.4.jar  CHM 解析库
  lib/javafx/win-x64/     JavaFX 23.0.2（Windows）
  runtime/win-x64/        Amazon Corretto JDK 21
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

  - Amazon Corretto 21（OpenJDK），GPLv2 with Classpath Exception；JDK 目录中附有 license/legal 文件。
  - OpenJFX / JavaFX 23.0.2，GPLv2 with Classpath Exception。
  - jchmlib 0.5.4，Apache License 2.0。
