#!/usr/bin/env bash
# Packs the computer's version in one file: the launcher with a Java runtime of its own (jlink), the game's program
# and its libraries. Build the game first (README, "Build for Linux"; with -march=x86-64-v3).
#
#   desktop/build_appimage.sh      -> desktop/out/FH2-Recompiled-<version>-x86_64.AppImage
#
# The programs in it hold code recompiled from the game: like the APK, it is never committed. The game's files and
# fh2_shaders.nfsp stay out of it.
set -euo pipefail
cd "$(dirname "$0")/.."
OUT=desktop/out
GAME=app/out/linux
SDK=sdk/out/linux-amd64
DOWNLOAD=$OUT/download
TOOL=$DOWNLOAD/appimagetool
VERSION=$(sed -n "s/.*versionName '\([^']*\)'.*/\1/p" android/app/build.gradle)

# Eclipse Temurin and not the system's JDK: a distribution's one needs that distribution's own libraries.
JDK_FILE=OpenJDK21U-jdk_x64_linux_hotspot_21.0.13.1_2.tar.gz
JDK_SHA=bb8a93f9ae6e7a693b2b721e85dbeff26ae1a77447985a8d7afcdd9c7cf6222e
mkdir -p "$DOWNLOAD"
export JAVA_HOME=$PWD/$DOWNLOAD/jdk
if [ ! -x "$JAVA_HOME/bin/jlink" ]; then
    curl -fsSL -o "$DOWNLOAD/$JDK_FILE" "https://github.com/adoptium/temurin21-binaries/releases/download/jdk-21.0.13.1%2B2/$JDK_FILE"
    echo "$JDK_SHA  $DOWNLOAD/$JDK_FILE" | sha256sum -c --status || { echo "wrong checksum: $JDK_FILE" >&2; exit 1; }
    rm -rf "$JAVA_HOME"
    mkdir -p "$JAVA_HOME"
    tar -xzf "$DOWNLOAD/$JDK_FILE" -C "$JAVA_HOME" --strip-components=1
    rm "$DOWNLOAD/$JDK_FILE"
fi

desktop/build_launcher.sh
desktop/build_native.sh

DIR=$OUT/AppDir
rm -rf "$DIR"
mkdir -p "$DIR/app/libs" "$DIR/usr/share/icons/hicolor/256x256/apps" "$DIR/usr/share/applications"
cp "$OUT/launcher.jar" "$DIR/app/"
cp "$OUT"/libs/*.jar "$DIR/app/libs/"
cp -r "$OUT/assets" "$DIR/app/assets"
cp "$OUT/fh2_gpu_probe" "$OUT/libfh2_home_video.so" "$DIR/app/"
for file in $GAME/fh2 $GAME/libfh2_SpeechFacade_default.so $GAME/libfh2_XMediaFacade_default.so \
            $GAME/librexgpu-xenos.so $SDK/librexruntime.so; do
    strip --strip-unneeded -o "$DIR/app/$(basename "$file")" "$file"
    chmod 755 "$DIR/app/$(basename "$file")"
done
# The libraries beside the program, not in the build's folders.
python3 desktop/set_rpath.py "$DIR"/app/{fh2,libfh2_SpeechFacade_default.so,libfh2_XMediaFacade_default.so,librexgpu-xenos.so,librexruntime.so,libfh2_home_video.so,fh2_gpu_probe}
missing=$(cd "$DIR/app" && ldd fh2 lib*.so | grep 'not found' || true)
[ -z "$missing" ] || { echo "$missing" >&2; exit 1; }

"$JAVA_HOME/bin/jlink" --module-path "$JAVA_HOME/jmods" --output "$DIR/runtime" --strip-debug --no-header-files \
    --no-man-pages --compress zip-6 --add-modules java.desktop,java.sql,java.logging,jdk.crypto.ec,jdk.localedata \
    --include-locales=en,pt,es

mkdir -p "$DIR/licenses"
cp LICENSE THIRD_PARTY_NOTICES.md "$DIR/licenses/" 2>/dev/null || true
cp desktop/out/roboto/usr/share/doc/fonts-roboto-unhinted/copyright "$DIR/licenses/Roboto.txt"
for jar in "$OUT"/libs/*.jar; do
    unzip -p "$jar" 'META-INF/LICENSE*' > "$DIR/licenses/$(basename "$jar" .jar).txt" 2>/dev/null || rm -f "$DIR/licenses/$(basename "$jar" .jar).txt"
done
cp -rL "$DIR/runtime/legal" "$DIR/licenses/java" 2>/dev/null || true
rm -rf "$DIR/runtime/legal"

cp android/app/src/main/res/mipmap-xxxhdpi/ic_logo.png "$DIR/fh2-recompiled.png"
cp "$DIR/fh2-recompiled.png" "$DIR/usr/share/icons/hicolor/256x256/apps/"
ln -s fh2-recompiled.png "$DIR/.DirIcon"
cp desktop/fh2-recompiled.desktop "$DIR/"
cp desktop/fh2-recompiled.desktop "$DIR/usr/share/applications/"
install -m 755 desktop/AppRun "$DIR/AppRun"

if [ ! -x "$TOOL" ]; then
    curl -fsSL -o "$TOOL.part" https://github.com/AppImage/appimagetool/releases/download/continuous/appimagetool-x86_64.AppImage
    chmod +x "$TOOL.part"
    mv "$TOOL.part" "$TOOL"
fi
FILE=$OUT/FH2-Recompiled-$VERSION-x86_64.AppImage
ARCH=x86_64 "$TOOL" --appimage-extract-and-run --no-appstream "$DIR" "$FILE"
ls -l "$FILE"
