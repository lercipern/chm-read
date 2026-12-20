#!/usr/bin/env python3

# CHM Reader
# Author: Yolo Zhang
# Copyright (c) 2026 Yolo Zhang
# SPDX-License-Identifier: GPL-3.0-only OR LicenseRef-CHM-Reader-Commercial
# License: https://www.gnu.org/licenses/gpl-3.0.html
#
# This software is dual-licensed under GPL-3.0-only or a commercial license.
# Commercial use without GPL obligations requires a commercial license.
# Contact: zylzyl2006@163.com
#
# See LICENSE and COMMERCIAL-LICENSE.md in the project root for details.

"""Assemble platform-specific CHM reader packages and create their archives.

Run this after build.ps1 and after the files in packaging/downloads exist:

    python packaging/make_package.py

Outputs:
    packaging/staging/windows/jchm-reader-1.0/   (Windows x64 only)
    packaging/staging/linux/jchm-reader-1.0/     (Linux aarch64 only)
    dist/jchm-reader-1.0.zip                     (Windows x64 only)
    dist/jchm-reader-1.0.tar.gz                  (Linux aarch64 only)
    dist/SHA256SUMS.txt
"""

from __future__ import annotations

import hashlib
import io
import os
import shutil
import struct
import sys
import tarfile
import time
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
PACKAGING = ROOT / "packaging"
DOWNLOADS = PACKAGING / "downloads"
FX_DOWNLOADS = DOWNLOADS / "javafx23"
ROOT_FILES = PACKAGING / "root"
STAGING_ROOT = PACKAGING / "staging"
DIST = ROOT / "dist"

PACKAGE_NAME = "jchm-reader-1.0"
STAGE_WIN = STAGING_ROOT / "windows" / PACKAGE_NAME
STAGE_LINUX = STAGING_ROOT / "linux" / PACKAGE_NAME

JDK_WIN_ZIP = DOWNLOADS / "amazon-corretto-21.0.13.1.2-windows-x64-jdk.zip"
# Liberica Full includes JavaFX built for older glibc (Kylin V10 / aarch64).
JDK_LINUX_TGZ = DOWNLOADS / "bellsoft-jdk21.0.13.1+5-linux-aarch64-full.tar.gz"
FX_VERSION = "23.0.2"
FX_MODULES = ["base", "graphics", "controls", "media", "web"]
# Windows uses the bundled OpenJFX jars. Linux aarch64 uses the JavaFX modules
# inside Liberica Full, because the official Linux aarch64 OpenJFX jars require
# GLIBC 2.34/2.35 and do not start on older Kylin V10 installations.
FX_CLASSIFIER = "win"


def fail(message: str) -> None:
    print("ERROR: " + message, file=sys.stderr)
    sys.exit(1)


def sha256(path: Path) -> str:
    digest = hashlib.sha256()
    with open(path, "rb") as f:
        while True:
            chunk = f.read(1024 * 1024)
            if not chunk:
                break
            digest.update(chunk)
    return digest.hexdigest()


def copy_file(src: Path, dst: Path) -> None:
    if not src.is_file():
        fail(f"missing file: {src}")
    dst.parent.mkdir(parents=True, exist_ok=True)
    shutil.copy2(src, dst)


def top_level_prefix(names: list[str]) -> str:
    if not names:
        fail("archive is empty")
    normalized = [name.replace("\\", "/").lstrip("./") for name in names if name]
    if not normalized:
        return ""
    first_component = normalized[0].split("/", 1)[0]
    if first_component and all(name == first_component
            or name.startswith(first_component + "/") for name in normalized):
        return first_component + "/"
    return ""


def extract_zip_stripped(archive: Path, dest: Path) -> None:
    with zipfile.ZipFile(archive) as z:
        prefix = top_level_prefix(z.namelist())
        for info in z.infolist():
            name = info.filename.replace("\\", "/")
            if prefix and name.startswith(prefix):
                rel = name[len(prefix):]
            else:
                rel = name
            rel = rel.lstrip("/")
            if not rel:
                continue
            target = dest / rel
            if info.is_dir() or name.endswith("/"):
                target.mkdir(parents=True, exist_ok=True)
                continue
            target.parent.mkdir(parents=True, exist_ok=True)
            with z.open(info) as src, open(target, "wb") as out:
                shutil.copyfileobj(src, out)
            try:
                mode = (info.external_attr >> 16) & 0o777
                if mode:
                    os.chmod(target, mode)
            except OSError:
                pass


def extract_linux_jdk(archive: Path, dest: Path) -> dict[str, tuple[int, str, str]]:
    """Extract and return relative path -> (mode, kind, linkname)."""
    modes: dict[str, tuple[int, str, str]] = {}
    with tarfile.open(archive, "r:gz") as tf:
        members = tf.getmembers()
        prefix = top_level_prefix([m.name for m in members])
        for member in members:
            name = member.name.replace("\\", "/")
            rel = name[len(prefix):] if prefix and name.startswith(prefix) else name
            rel = rel.lstrip("./").rstrip("/")
            if not rel:
                continue
            target = dest / rel
            if member.isdir():
                target.mkdir(parents=True, exist_ok=True)
                modes[rel] = (member.mode & 0o777, "dir", "")
            elif member.isfile():
                target.parent.mkdir(parents=True, exist_ok=True)
                source = tf.extractfile(member)
                if source is None:
                    fail(f"cannot extract {member.name}")
                with source, open(target, "wb") as out:
                    shutil.copyfileobj(source, out)
                modes[rel] = (member.mode & 0o777, "file", "")
            elif member.issym():
                modes[rel] = (member.mode & 0o777, "symlink", member.linkname)
                try:
                    target.parent.mkdir(parents=True, exist_ok=True)
                    if target.exists() or target.is_symlink():
                        target.unlink()
                    os.symlink(member.linkname, target)
                except OSError:
                    # Windows may not allow symlinks. The tar writer below
                    # still restores this entry from the recorded metadata.
                    pass
            elif member.islnk():
                modes[rel] = (member.mode & 0o777, "hardlink", member.linkname)
    return modes


def create_app_jar(classes_dir: Path, target: Path) -> None:
    if not classes_dir.is_dir():
        fail(f"compiled classes not found: {classes_dir}")
    target.parent.mkdir(parents=True, exist_ok=True)
    manifest = (
        "Manifest-Version: 1.0\r\n"
        "Main-Class: com.zyl.chmreader.Launcher\r\n"
        "Implementation-Title: CHM Reader\r\n"
        "Implementation-Version: 1.0\r\n"
        "Implementation-Vendor: Yolo Zhang\r\n"
        "\r\n"
    ).encode("utf-8")
    with zipfile.ZipFile(target, "w", zipfile.ZIP_DEFLATED) as z:
        z.writestr("META-INF/MANIFEST.MF", manifest)
        license_file = ROOT / "LICENSE"
        if license_file.is_file():
            z.writestr("LICENSE", license_file.read_bytes())
        commercial_file = ROOT / "COMMERCIAL-LICENSE.md"
        if commercial_file.is_file():
            z.writestr("COMMERCIAL-LICENSE.md", commercial_file.read_bytes())
        for path in sorted(classes_dir.rglob("*")):
            if path.is_file():
                arc = path.relative_to(classes_dir).as_posix()
                z.writestr(arc, path.read_bytes())


def copy_windows_launcher(src: Path, dst: Path) -> None:
    if not src.is_file():
        fail(f"missing launcher file: {src}")
    data = src.read_bytes().replace(b"\r\n", b"\n").replace(b"\n", b"\r\n")
    dst.parent.mkdir(parents=True, exist_ok=True)
    dst.write_bytes(data)


def copy_linux_launcher(src: Path, dst: Path) -> None:
    if not src.is_file():
        fail(f"missing launcher file: {src}")
    data = src.read_bytes().replace(b"\r\n", b"\n")
    dst.parent.mkdir(parents=True, exist_ok=True)
    dst.write_bytes(data)
    os.chmod(dst, 0o755)


def copy_common(stage: Path) -> None:
    """Files shared by both platform packages."""
    create_app_jar(ROOT / "build" / "classes", stage / "app" / "chm-reader.jar")
    copy_file(ROOT / "LICENSE", stage / "LICENSE")
    copy_file(ROOT / "COMMERCIAL-LICENSE.md", stage / "COMMERCIAL-LICENSE.md")
    copy_file(ROOT / "lib" / "jchmlib-v0.5.4.jar", stage / "lib" / "jchmlib-v0.5.4.jar")
    sample = ROOT / "samples" / "sample.chm"
    if sample.is_file():
        copy_file(sample, stage / "samples" / "sample.chm")

    # Default directory scanned at startup. Ship it empty (except the note).
    chm_dir = stage / "chm"
    chm_dir.mkdir(parents=True, exist_ok=True)
    chm_readme = ROOT / "chm" / "README.txt"
    if chm_readme.is_file():
        copy_file(chm_readme, chm_dir / "README.txt")

    # Program-local data directory (bookmarks). Created on first use.
    data_dir = stage / "data"
    data_dir.mkdir(parents=True, exist_ok=True)
    data_readme = ROOT / "data" / "README.txt"
    if data_readme.is_file():
        copy_file(data_readme, data_dir / "README.txt")

    # Third-party license text from the jchmlib jar.
    with zipfile.ZipFile(ROOT / "lib" / "jchmlib-v0.5.4.jar") as z:
        if "LICENSE" in z.namelist():
            (stage / "LICENSES").mkdir(parents=True, exist_ok=True)
            (stage / "LICENSES" / "jchmlib-LICENSE.txt").write_bytes(z.read("LICENSE"))


def copy_windows_files(stage: Path) -> None:
    copy_windows_launcher(ROOT_FILES / "start.cmd", stage / "start.cmd")
    copy_file(ROOT_FILES / "README-windows.txt", stage / "README.txt")
    version = (
        "超越科技 CHM 阅读器\n"
        "Version: 1.0\n"
        "Platform: Windows x64\n"
        "Author: Yolo Zhang\n"
        "License: GPL-3.0-only OR commercial license (dual-licensed)\n"
        "Commercial licensing contact: zylzyl2006@163.com\n"
        "Bundled JDK: Amazon Corretto 21.0.13.1.2\n"
        f"JavaFX: {FX_VERSION}\n"
        "jchmlib: 0.5.4\n"
    )
    (stage / "VERSION.txt").write_text(version, encoding="utf-8")
    for module in FX_MODULES:
        name = f"javafx-{module}-{FX_VERSION}-{FX_CLASSIFIER}.jar"
        copy_file(FX_DOWNLOADS / name,
                stage / "lib" / "javafx" / "win-x64" / name)


def copy_linux_files(stage: Path) -> None:
    copy_linux_launcher(ROOT_FILES / "start.sh", stage / "start.sh")
    copy_file(ROOT_FILES / "README-linux.txt", stage / "README.txt")
    version = (
        "超越科技 CHM 阅读器\n"
        "Version: 1.0\n"
        "Platform: Linux aarch64 (银河麒麟 V10 ARM64)\n"
        "Author: Yolo Zhang\n"
        "License: GPL-3.0-only OR commercial license (dual-licensed)\n"
        "Commercial licensing contact: zylzyl2006@163.com\n"
        "Bundled JDK: BellSoft Liberica JDK Full 21.0.13.1+5\n"
        "JavaFX: 21.0.13.1+1 (included in the Liberica JDK)\n"
        "jchmlib: 0.5.4\n"
    )
    (stage / "VERSION.txt").write_text(version, encoding="utf-8")


def copy_source_snapshot(stage: Path) -> None:
    """Include the corresponding source for the GPL-licensed application."""
    source = stage / "SOURCE"
    if source.exists():
        shutil.rmtree(source)
    source.mkdir(parents=True)

    for relative in ("src", "tools", "packaging/root"):
        shutil.copytree(ROOT / relative, source / relative)
    for relative in (
            "README.md", "TESTING.md", "LICENSE", "COMMERCIAL-LICENSE.md",
            "build.ps1", "run.ps1", "test.ps1",
            "build.cmd", "run.cmd", "test.cmd",
            "packaging/make_package.py", "packaging/README.md"):
        copy_file(ROOT / relative, source / relative)

    source_readme = (
        "CHM Reader 1.0 - Corresponding Source\n"
        "=====================================\n\n"
        "This SOURCE directory is the source snapshot corresponding to the\n"
        "CHM Reader application in this distribution package.\n\n"
        "Author: Yolo Zhang\n"
        "License: GPL-3.0-only OR commercial license (dual-licensed)\n"
        "Commercial licensing contact: zylzyl2006@163.com\n"
        "See LICENSE and COMMERCIAL-LICENSE.md in the package root.\n\n"
        "Building\n"
        "--------\n"
        "The source uses the JavaFX/jchmlib jars and a JDK 21+ runtime that are\n"
        "already present in the package root (lib/ and runtime/). To rebuild on\n"
        "Windows, make a copy of the package root, replace its source files with\n"
        "the contents of this SOURCE directory, and run:\n\n"
        "    build.cmd\n\n"
        "On Linux, the prebuilt app/chm-reader.jar can be replaced after compiling\n"
        "with the same Java sources; the Linux launcher uses the bundled Liberica\n"
        "JDK. The package's README.txt and packaging/README.md contain details.\n\n"
        "Third-party components\n"
        "----------------------\n"
        "- jchmlib 0.5.4 (Apache-2.0): https://github.com/chimenchen/jchmlib\n"
        "- OpenJFX / JavaFX (GPLv2 with Classpath Exception): https://github.com/openjdk/jfx\n"
        "- Amazon Corretto 21 (GPLv2 with Classpath Exception): https://github.com/corretto/corretto-21\n"
        "- BellSoft Liberica JDK 21 (GPLv2 with Classpath Exception): https://github.com/bell-sw/Liberica\n"
        "Third-party components remain under their own licenses.\n"
    )
    (source / "README.txt").write_text(source_readme, encoding="utf-8")


def check_elf_machine(path: Path, expected: int, description: str) -> None:
    with open(path, "rb") as f:
        data = f.read(20)
    if len(data) < 20 or data[:4] != b"\x7fELF":
        fail(f"{description} is not an ELF file: {path}")
    machine = struct.unpack("<H", data[18:20])[0]
    if machine != expected:
        fail(f"{description} has ELF machine {machine}, expected {expected}: {path}")


def write_tar_archive(archive: Path, stage: Path,
        mode_map: dict[str, tuple[int, str, str]]) -> None:
    archive.parent.mkdir(parents=True, exist_ok=True)
    entries: list[Path] = [stage]
    for dirpath, dirnames, filenames in os.walk(stage):
        dirnames.sort()
        filenames.sort()
        base = Path(dirpath)
        for name in dirnames:
            entries.append(base / name)
        for name in filenames:
            entries.append(base / name)

    with tarfile.open(archive, "w:gz", format=tarfile.PAX_FORMAT) as tar:
        for entry in entries:
            rel = entry.relative_to(stage).as_posix()
            arcname = PACKAGE_NAME if entry == stage else f"{PACKAGE_NAME}/{rel}"
            info = tar.gettarinfo(str(entry), arcname=arcname)
            if entry.is_dir():
                info.mode = 0o755
            elif rel == "start.sh":
                info.mode = 0o755
            else:
                linux_prefix = "runtime/linux-aarch64/"
                mode_info = (mode_map.get(rel[len(linux_prefix):])
                        if rel.startswith(linux_prefix) else None)
                if mode_info is not None:
                    mode, kind, linkname = mode_info
                    info.mode = mode
                    if kind == "symlink":
                        info.type = tarfile.SYMTYPE
                        info.linkname = linkname
                    elif kind == "hardlink":
                        info.type = tarfile.LNKTYPE
                        info.linkname = linkname
                else:
                    info.mode = 0o644
            if info.isreg():
                with open(entry, "rb") as f:
                    tar.addfile(info, f)
            else:
                tar.addfile(info)

        # Symlinks that could not be created on Windows (mostly legal/*)
        # still have to be present in the Linux archive.
        for rel, (mode, kind, linkname) in sorted(mode_map.items()):
            if kind not in ("symlink", "hardlink"):
                continue
            local = stage / "runtime" / "linux-aarch64" / rel
            if local.exists() or local.is_symlink():
                continue
            info = tarfile.TarInfo(f"{PACKAGE_NAME}/runtime/linux-aarch64/{rel}")
            info.type = tarfile.SYMTYPE if kind == "symlink" else tarfile.LNKTYPE
            info.linkname = linkname
            info.mode = mode
            tar.addfile(info)


def zip_info(arcname: str, mode: int, is_dir: bool, mtime: float) -> zipfile.ZipInfo:
    timestamp = time.localtime(mtime)
    info = zipfile.ZipInfo(arcname, date_time=(
        max(timestamp.tm_year, 1980), timestamp.tm_mon, timestamp.tm_mday,
        timestamp.tm_hour, timestamp.tm_min, timestamp.tm_sec))
    info.create_system = 3  # Unix attributes, so executable bits survive on Linux
    info.external_attr = ((mode & 0xFFFF) << 16) | (0x10 if is_dir else 0)
    info.compress_type = zipfile.ZIP_STORED if is_dir else zipfile.ZIP_DEFLATED
    return info


def write_zip_archive(archive: Path, stage: Path,
        mode_map: dict[str, tuple[int, str, str]]) -> None:
    archive.parent.mkdir(parents=True, exist_ok=True)
    entries: list[Path] = [stage]
    for dirpath, dirnames, filenames in os.walk(stage):
        dirnames.sort()
        filenames.sort()
        base = Path(dirpath)
        for name in dirnames:
            entries.append(base / name)
        for name in filenames:
            entries.append(base / name)

    with zipfile.ZipFile(archive, "w", zipfile.ZIP_DEFLATED, compresslevel=6) as z:
        for entry in entries:
            rel = entry.relative_to(stage).as_posix()
            is_dir = entry.is_dir()
            arcname = PACKAGE_NAME if entry == stage else f"{PACKAGE_NAME}/{rel}"
            mode = 0o755 if is_dir or rel == "start.sh" else 0o644
            if is_dir:
                arcname += "/"
            linux_prefix = "runtime/linux-aarch64/"
            mode_info = (mode_map.get(rel[len(linux_prefix):])
                    if rel.startswith(linux_prefix) else None)
            if mode_info is not None:
                mode, kind, linkname = mode_info
                if kind in ("symlink", "hardlink"):
                    info = zip_info(arcname, mode, False, entry.stat().st_mtime)
                    info.external_attr = ((0o120777 if kind == "symlink" else 0o100644) << 16)
                    z.writestr(info, linkname)
                    continue
            info = zip_info(arcname, mode, is_dir, entry.stat().st_mtime)
            if is_dir:
                z.writestr(info, b"")
            else:
                z.writestr(info, entry.read_bytes(), compresslevel=6)

        for rel, (mode, kind, linkname) in sorted(mode_map.items()):
            if kind not in ("symlink", "hardlink"):
                continue
            local = stage / "runtime" / "linux-aarch64" / rel
            if local.exists() or local.is_symlink():
                continue
            arcname = f"{PACKAGE_NAME}/runtime/linux-aarch64/{rel}"
            info = zip_info(arcname, mode, False, stage.stat().st_mtime)
            info.external_attr = ((0o120777 if kind == "symlink" else 0o100644) << 16)
            z.writestr(info, linkname)


def main() -> None:
    for required in (JDK_WIN_ZIP, JDK_LINUX_TGZ):
        if not required.is_file():
            fail(f"missing JDK archive: {required}")
    for module in FX_MODULES:
        path = FX_DOWNLOADS / f"javafx-{module}-{FX_VERSION}-{FX_CLASSIFIER}.jar"
        if not path.is_file():
            fail(f"missing JavaFX jar: {path}")

    if STAGING_ROOT.exists():
        shutil.rmtree(STAGING_ROOT)
    STAGE_WIN.mkdir(parents=True)
    STAGE_LINUX.mkdir(parents=True)

    print("Extracting Windows JDK...")
    extract_zip_stripped(JDK_WIN_ZIP, STAGE_WIN / "runtime" / "win-x64")
    print("Extracting Linux aarch64 JDK...")
    linux_modes = extract_linux_jdk(JDK_LINUX_TGZ,
            STAGE_LINUX / "runtime" / "linux-aarch64")

    java_win = STAGE_WIN / "runtime" / "win-x64" / "bin" / "java.exe"
    java_linux = STAGE_LINUX / "runtime" / "linux-aarch64" / "bin" / "java"
    if not java_win.is_file():
        fail(f"Windows JDK extraction did not produce {java_win}")
    if not java_linux.is_file():
        fail(f"Linux JDK extraction did not produce {java_linux}")
    check_elf_machine(java_linux, 183, "Linux JDK java binary")

    print("Copying application files...")
    copy_common(STAGE_WIN)
    copy_windows_files(STAGE_WIN)
    copy_source_snapshot(STAGE_WIN)
    copy_common(STAGE_LINUX)
    copy_linux_files(STAGE_LINUX)
    copy_source_snapshot(STAGE_LINUX)

    print("Writing platform archives...")
    zip_path = DIST / f"{PACKAGE_NAME}.zip"
    tar_path = DIST / f"{PACKAGE_NAME}.tar.gz"
    write_zip_archive(zip_path, STAGE_WIN, {})
    write_tar_archive(tar_path, STAGE_LINUX, linux_modes)

    checksum_path = DIST / "SHA256SUMS.txt"
    checksum_path.write_text(
        f"{sha256(zip_path)}  {zip_path.name}\n{sha256(tar_path)}  {tar_path.name}\n",
        encoding="utf-8")

    for label, stage, path in (("Windows x64", STAGE_WIN, zip_path),
            ("Linux aarch64", STAGE_LINUX, tar_path)):
        files = sum(1 for p in stage.rglob("*") if p.is_file())
        size = sum(p.stat().st_size for p in stage.rglob("*") if p.is_file())
        print(f"{label}: {files} files, uncompressed {size / 1048576:.1f} MB")
        print(f"  archive: {path} ({path.stat().st_size / 1048576:.1f} MB)")
    print(f"Checksums: {checksum_path}")


if __name__ == "__main__":
    main()
