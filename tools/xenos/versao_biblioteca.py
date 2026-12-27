#!/usr/bin/env python3
"""The shader library's version (versao_biblioteca.txt; "versao da biblioteca" means "library version").

It is the version of the app in which the translated shaders last changed. biblioteca.sh writes it into
fh2_shaders.nfsp (empaquetar.cpp) and the app is built with it (android/app/build.gradle), so the launcher can tell an
older library and say so. The file also keeps a hash of what the shaders are made from: with it, a change to them cannot
go out under the version of the shaders before it.

  versao_biblioteca.py check    fails if the sources changed since the version was recorded (the Gradle build runs it)
  versao_biblioteca.py update   if they changed, records them under the app's versionName (biblioteca.sh runs it)
  versao_biblioteca.py show     prints the version
"""
import hashlib
import re
import subprocess
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
ROOT = HERE.parent.parent
RECORD = HERE / "versao_biblioteca.txt"
GRADLE = ROOT / "android/app/build.gradle"
# What decides the contents of the library besides the game's own files.
SOURCES = ["recomp/*.h", "recomp/*.cpp", "recomp/XenosRecomp/*.h", "recomp/XenosRecomp/*.cpp", "extrair_contenedores.py",
           "extrair_fxobj_pistas.py", "d3d_internos.py", "lzx_xmem.c", "ferramentas.sh"]


def sources_hash():
    total = hashlib.sha256()
    for path in sorted({p for pattern in SOURCES for p in HERE.glob(pattern)}, key=lambda p: p.as_posix()):
        content = path.read_bytes().replace(b"\r\n", b"\n")  # the same hash in a Windows checkout
        total.update(path.relative_to(HERE).as_posix().encode() + b"\0" + hashlib.sha256(content).digest())
    return total.hexdigest()


def app_version():
    version = re.search(r"versionName '([^']+)'", GRADLE.read_text(encoding="utf-8")).group(1)
    if not re.fullmatch(r"[0-5]\.\d{1,2}\.\d{1,2}", version):  # it is stored in 16 bits, as 501 for 0.5.1
        sys.exit(f"The library's version needs an app version of three numbers, below 6.0.0: {version}")
    return version


def published(version):
    names = [f"v{version}"] + ([f"v{version[:-2]}"] if version.endswith(".0") else [])
    try:
        return bool(subprocess.run(["git", "-C", str(ROOT), "tag", "-l", *names], capture_output=True, text=True).stdout.strip())
    except OSError:
        return False


def main():
    command = sys.argv[1] if len(sys.argv) == 2 else ""
    if command not in ("check", "update", "show"):
        sys.exit(__doc__)
    record = dict(line.split("=", 1) for line in RECORD.read_text().split()) if RECORD.exists() else {}
    current = sources_hash()
    if command == "show":
        print(record["version"])
    elif record.get("sources") == current:
        print(f"Shader library {record['version']}: the shaders have not changed")
    elif command == "check":
        sys.exit(f"The shaders changed since library {record.get('version')}. Run tools/xenos/versao_biblioteca.py update "
                 "and make the library again (tools/xenos/biblioteca.sh)")
    else:
        version = app_version()
        if published(version):
            sys.exit(f"The shaders changed and {version} is already published: raise versionName in {GRADLE} first")
        RECORD.write_text(f"version={version}\nsources={current}\n")
        print(f"Shader library: {record.get('version')} -> {version}")


main()
