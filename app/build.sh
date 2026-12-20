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
# binaries are embedded from app/assets/lpe-g74d1702, lpe-g0f62335d and
# lpe-g74f250df.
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

say() { echo "== $* =="; }
die() { echo "build: $*" >&2; exit 1; }

[ -f "$AJ" ] || die "android.jar not found: $AJ"
[ -x "$BT/d8" ] || die "d8 not found: $BT/d8"
[ -x "$JDK/bin/javac" ] || die "javac not found: $JDK/bin/javac"

# --- assets: embed all kernel-profile exploit binaries --------------------
mkdir -p "$DIR/assets" "$DIR/libs"

check_asset() {
  local name=$1
  local expect_sha=$2
  local expect_size=$3
  shift 3
  if [ ! -f "$DIR/assets/$name" ]; then
    local src=""
    local cand
    for cand in "$@"; do
      if [ -f "$DIR/$cand" ]; then src=$cand; break; fi
    done
    [ -n "$src" ] || die "assets/$name missing and no fallback found ($*)"
    cp "$DIR/$src" "$DIR/assets/$name"
  fi
  local sha size
  sha=$(sha256sum "$DIR/assets/$name" | cut -d' ' -f1)
  size=$(stat -c %s "$DIR/assets/$name")
  [ "$size" = "$expect_size" ] || die "assets/$name size=$size, expected $expect_size"
  [ "$sha" = "$expect_sha" ] || die "assets/$name sha256=$sha, expected $expect_sha"
  say "assets/$name ${size} B sha256 ${sha:0:16}... OK"
}

check_asset lpe-g74d1702 \
  ba4a79e5a1c5f804d3dfe5aca7650c7f93b49393e2b2fc6ba3b85485c75e6f02 \
  644120 \
  ../lpe
check_asset lpe-g0f62335d \
  8ff77fac8916a00890595cf4269a14274c1491e4e3b1af10884644ee0e1c3290 \
  644120 \
  ../lpe-g0f62335d ../lpe-new
check_asset lpe-g74f250df \
  7f692379331138c0f2fdf921fdd46e42532d97f5ad9aaf356baa0ae45d39eb85 \
  644120 \
  ../lpe-g74f250df ../lpe-pd2453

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
"$AAPT2" dump badging "$APK" > "$OUT/badging.txt"
head -4 "$OUT/badging.txt"
