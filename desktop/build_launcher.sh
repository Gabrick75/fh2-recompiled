#!/usr/bin/env bash
# Builds the computer's launcher: the Android launcher's own sources over desktop/shim (Android's classes on Java2D),
# with desktop/launcher in place of the classes that only make sense on a phone.
#
#   desktop/build_launcher.sh      -> desktop/out/{launcher.jar,libs/,assets/}
#
# Needs a JDK 21 (JAVA_HOME or the javac in PATH), python3, and Internet the first time (libraries and fonts).
set -euo pipefail
cd "$(dirname "$0")/.."
OUT=desktop/out
APP=android/app/src/main
JDK=${JAVA_HOME:+$JAVA_HOME/bin/}
mkdir -p "$OUT/libs" "$OUT/download"

fetch() {  # url sha256 destination
    if ! echo "$2  $3" | sha256sum -c --status 2>/dev/null; then
        curl -fsSL -o "$3.part" "$1"
        echo "$2  $3.part" | sha256sum -c --status || { echo "wrong checksum: $1" >&2; exit 1; }
        mv "$3.part" "$3"
    fi
}
MAVEN=https://repo1.maven.org/maven2
fetch $MAVEN/org/json/json/20240303/json-20240303.jar \
    3cf6cd6892e32e2b4c1c39e0f52f5248a2f5b37646fdfbb79a66b46b618414ed "$OUT/libs/json.jar"
fetch $MAVEN/org/apache/commons/commons-compress/1.21/commons-compress-1.21.jar \
    6aecfd5459728a595601cfa07258d131972ffc39b492eb48bdd596577a2f244a "$OUT/libs/commons-compress.jar"
fetch $MAVEN/org/tukaani/xz/1.9/xz-1.9.jar \
    211b306cfc44f8f96df3a0a3ddaf75ba8c5289eed77d60d72f889bb855f535e5 "$OUT/libs/xz.jar"
fetch $MAVEN/org/xerial/sqlite-jdbc/3.41.2.2/sqlite-jdbc-3.41.2.2.jar \
    0cdab410947e04b6743df99cf1543267ddd107357d6f76948d145be590fd497d "$OUT/download/sqlite-jdbc.jar"
FONTS=fonts-roboto-unhinted_0~20170802-3_all.deb
fetch http://archive.ubuntu.com/ubuntu/pool/universe/f/fonts-roboto/$FONTS 21852f3ef1a13ae4cb9cfabd89a3cd0b3979f189bd14801d3010e8a7da3bff0e "$OUT/download/roboto.deb"

rm -rf "$OUT/classes" "$OUT/gen" "$OUT/assets" "$OUT/roboto"
mkdir -p "$OUT/classes/fonts" "$OUT/gen" "$OUT/roboto"

# sqlite-jdbc carries SQLite for every system: only this one's stays.
python3 - "$OUT/download/sqlite-jdbc.jar" "$OUT/libs/sqlite-jdbc.jar" <<'PY'
import sys, zipfile
with zipfile.ZipFile(sys.argv[1]) as source, zipfile.ZipFile(sys.argv[2], 'w', zipfile.ZIP_DEFLATED) as out:
    for name in source.namelist():
        if name.startswith('org/sqlite/native/') and not name.startswith('org/sqlite/native/Linux/x86_64/'):
            continue
        if not name.endswith('/'):
            out.writestr(name, source.read(name))
PY

dpkg-deb -x "$OUT/download/roboto.deb" "$OUT/roboto"
for font in Roboto-Regular Roboto-Medium Roboto-Bold RobotoCondensed-Regular RobotoCondensed-Bold RobotoCondensed-BoldItalic; do
    cp "$(find "$OUT/roboto" -name "$font.ttf" | head -1)" "$OUT/classes/fonts/"
done

# R.java and BuildConfig.java, which the Android build makes by itself, and the resources they name.
python3 desktop/make_resources.py "$APP/res" desktop/res "$OUT/classes/res" "$OUT/gen"

replaced=$(cd desktop/launcher && find com/forzahorizon2/android -name '*.java' -printf '%f\n')
phone_only="TouchControlsView.java DiagnosticsApplication.java ReportFileProvider.java GamePhotos.java"
sources=()
for file in "$APP"/java/com/forzahorizon2/android/*.java; do
    name=$(basename "$file")
    grep -qxF "$name" <<<"$(printf '%s\n' $replaced $phone_only)" || sources+=("$file")
done
"${JDK}javac" --release 21 -nowarn -Xlint:-options -encoding UTF-8 -d "$OUT/classes" -cp "$OUT/libs/*" \
    $(find desktop/shim desktop/launcher "$OUT/gen" -name '*.java') "${sources[@]}"
"${JDK}jar" --create --file "$OUT/launcher.jar" --main-class com.forzahorizon2.desktop.Main -C "$OUT/classes" .
cp -r "$APP/assets" "$OUT/assets"
echo "$OUT/launcher.jar"
