#!/bin/bash
# Build RootMeIqooZ10.apk without Gradle.
#
# Toolchain (already present on this host):
#   android.jar      /root/android-sdk/platforms/android-36/android.jar
#   d8, apksigner    /root/android-sdk/build-tools/36.0.0/
#   aapt2, zipalign  /root/work/tools/
#   JDK 17           /usr/lib/jvm/java-17-openjdk-arm64
#
# Shizuku API jars live in app/libs (see app/libs/REPORT.md), the exploit
# binary is embedded from app/assets/lpe.
set -euo pipefail

SDK=${SDK:-/root/android-sdk}
BT=$SDK/build-tools/36.0.0
AJ=$SDK/platforms/android-36/android.jar
JDK=${JDK:-/usr/lib/jvm/java-17-openjdk-arm64}
AAPT2=${AAPT2:-/root/work/tools/aapt2}
ZIPALIGN=${ZIPALIGN:-/root/work/tools/zipalign}

DIR=$(cd "$(dirname "$0")" && pwd)
OUT=$DIR/out
APK=$DIR/RootMeIqooZ10.apk

EXPECT_SHA=128042b1f405774f45977e3d36e3b378aeccbd6fc27ca57a6b39b66cbe0b442c
EXPECT_SIZE=659672

say() { echo "== $* =="; }
die() { echo "build: $*" >&2; exit 1; }

[ -f "$AJ" ] || die "android.jar not found: $AJ"
[ -x "$BT/d8" ] || die "d8 not found: $BT/d8"
[ -x "$JDK/bin/javac" ] || die "javac not found: $JDK/bin/javac"

# --- assets: embed the exploit binary -------------------------------------
mkdir -p "$DIR/assets" "$DIR/libs"
if [ ! -f "$DIR/assets/lpe" ]; then
  [ -f "$DIR/../lpe" ] || die "neither assets/lpe nor ../lpe exists"
  cp "$DIR/../lpe" "$DIR/assets/lpe"
fi
sha=$(sha256sum "$DIR/assets/lpe" | cut -d' ' -f1)
size=$(stat -c %s "$DIR/assets/lpe")
[ "$sha" = "$EXPECT_SHA" ] || die "assets/lpe sha256=$sha, expected $EXPECT_SHA"
[ "$size" = "$EXPECT_SIZE" ] || die "assets/lpe size=$size, expected $EXPECT_SIZE"
say "assets/lpe ${size} B sha256 ${sha:0:16}... OK"

# --- shizuku jars ---------------------------------------------------------
shopt -s nullglob
LIBS=("$DIR"/libs/*.jar)
[ ${#LIBS[@]} -gt 0 ] || die "no jars in app/libs (see app/libs/REPORT.md)"
for j in "${LIBS[@]}"; do say "lib $(basename "$j") $(stat -c %s "$j") B"; done

rm -rf "$OUT"
mkdir -p "$OUT/classes" "$OUT/dex" "$OUT/gen" "$DIR/res/values" "$DIR/res/values-ru"

# --- resources ------------------------------------------------------------
say "aapt2 compile"
"$AAPT2" compile --dir "$DIR/res" -o "$OUT/res.zip"

# --- manifest + assets ----------------------------------------------------
say "aapt2 link"
"$AAPT2" link -o "$OUT/base.apk" \
  --manifest "$DIR/AndroidManifest.xml" \
  -I "$AJ" \
  -A "$DIR/assets" \
  -R "$OUT/res.zip" \
  --auto-add-overlay \
  --java "$OUT/gen" \
  --min-sdk-version 30 --target-sdk-version 36

# --- compile --------------------------------------------------------------
say "javac"
find "$DIR/src" "$OUT/gen" -name '*.java' > "$OUT/sources.txt"
"$JDK/bin/javac" -source 8 -target 8 -nowarn -Xlint:-options -encoding UTF-8 \
  -classpath "$AJ:$(IFS=:; echo "${LIBS[*]}")" \
  -d "$OUT/classes" @"$OUT/sources.txt"

# --- dex ------------------------------------------------------------------
say "d8"
find "$OUT/classes" -name '*.class' > "$OUT/classes.txt"
"$BT/d8" --lib "$AJ" --min-api 30 --output "$OUT/dex" \
  @"$OUT/classes.txt" "${LIBS[@]}"

# --- package --------------------------------------------------------------
say "package"
cp "$OUT/base.apk" "$OUT/unsigned.apk"
(cd "$OUT/dex" && zip -q -j "$OUT/unsigned.apk" classes.dex)

# --- sign -----------------------------------------------------------------
say "sign"
KS=$DIR/debug.keystore
if [ ! -f "$KS" ]; then
  "$JDK/bin/keytool" -genkeypair -keystore "$KS" -storepass android -keypass android \
    -alias androiddebugkey -dname "CN=RootMeIqooZ10 Debug,O=RootMe,C=RU" \
    -keyalg RSA -keysize 2048 -validity 10000 >/dev/null 2>&1
fi
"$ZIPALIGN" -f 4 "$OUT/unsigned.apk" "$OUT/aligned.apk"
"$BT/apksigner" sign --ks "$KS" --ks-pass pass:android --key-pass pass:android \
  --out "$APK" "$OUT/aligned.apk"
"$BT/apksigner" verify --print-certs "$APK" | head -3

echo
say "OK: $APK ($(stat -c %s "$APK") B)"
"$AAPT2" dump badging "$APK" | head -4
