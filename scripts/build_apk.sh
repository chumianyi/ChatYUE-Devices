#!/bin/sh
# ---------------------------------------------------------------------------
# ChatYUE 多端构建脚本（不依赖 Gradle / AGP）
#
# 一次产出四套 APK：
#   phone   minSdk 3   com.chatyue.app
#   tablet  minSdk 14  com.chatyue.app.tablet
#   tv      minSdk 21  com.chatyue.app.tv
#   wear    minSdk 20  com.chatyue.app.wear
#
# 为什么不用 Gradle：AGP 7.x 已被硬编码为 compileSdk 至少 33，而手机版
# 需要 minSdk 3；直接 aapt2 + javac + d8 + apksigner 才能控制旧平台。
#
# 用法：
#   ANDROID_SDK=/path/to/android-sdk sh scripts/build_apk.sh
#   sh scripts/build_apk.sh phone        # 只构建一个变体
# ---------------------------------------------------------------------------
set -e

SDK="${ANDROID_SDK:-${ANDROID_HOME:-/opt/android-sdk}}"
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
OUT="$ROOT/build"
VERSION_CODE=7
VERSION_NAME=3.1
ONLY="$1"

JDK_HOME="${JDK_HOME:-${JAVA_HOME_8:-}}"
if [ -z "$JDK_HOME" ]; then
    if [ -x "/home/user/jdk-17.0.12+7/bin/javac" ]; then
        JDK_HOME="/home/user/jdk-17.0.12+7"
    elif [ -x "/usr/lib/jvm/java-17-openjdk-amd64/bin/javac" ]; then
        JDK_HOME="/usr/lib/jvm/java-17-openjdk-amd64"
    elif [ -x "/opt/jdk8" ]; then
        JDK_HOME="/opt/jdk8"
    fi
fi
if [ -n "$JDK_HOME" ] && [ -x "$JDK_HOME/bin/javac" ]; then
    JAVAC="$JDK_HOME/bin/javac"
    echo "==> javac: $JAVAC"
else
    JAVAC="javac"
    echo "==> javac: $(command -v javac)"
fi

BT="$(ls -d "$SDK"/build-tools/* 2>/dev/null | sort -V | tail -1)"
PLATFORM="$(ls -d "$SDK"/platforms/android-* 2>/dev/null | sort -V | tail -1)"
AJ="$PLATFORM/android.jar"
[ -x "$BT/aapt2" ] || { echo "找不到 aapt2，请检查 ANDROID_SDK=$SDK"; exit 1; }
[ -f "$AJ" ] || { echo "找不到 android.jar，请检查 $PLATFORM"; exit 1; }

echo "==> SDK: $SDK"
echo "==> build-tools: $BT"
echo "==> platform: $PLATFORM"

rm -rf "$OUT"
mkdir -p "$OUT/res" "$OUT/classes" "$OUT/dex" "$OUT/manifests" "$OUT/apkroot"

# 主资源只编译一次，四个变体复用。
"$BT/aapt2" compile --dir "$ROOT/app/src/main/res" -o "$OUT/res/main.zip"
# 电视 / 手表共用的深色主题与 TV banner。
"$BT/aapt2" compile --dir "$ROOT/app/src/device/res" -o "$OUT/res/device.zip"

# 生成 debug keystore（CI 每次全新，本地也无需手工准备）。
KS="$ROOT/keystore/debug.keystore"
mkdir -p "$ROOT/keystore"
KEYTOOL="$JDK_HOME/bin/keytool"
[ -x "$KEYTOOL" ] || KEYTOOL=keytool
if [ ! -f "$KS" ]; then
    "$KEYTOOL" -genkeypair -keystore "$KS" -storetype JKS -storepass android -keypass android \
        -alias chatyue -keyalg RSA -keysize 2048 -validity 10950 \
        -dname "CN=ChatYUE, OU=Dev, O=ChatYUE, L=Hangzhou, S=Zhejiang, C=CN"
fi
V3_FLAG=""
if "$BT/apksigner" sign --help 2>&1 | grep -q "v3-signing-enabled"; then
    V3_FLAG="--v3-signing-enabled false"
fi

build_one() {
    VARIANT="$1"
    MIN_SDK="$2"
    PKG="$3"
    OUTDIR="$OUT/$VARIANT"
    mkdir -p "$OUTDIR/gen" "$OUTDIR/classes" "$OUTDIR/dex" "$OUTDIR/apkroot/lib"

    echo ""
    echo "============================================================"
    echo "==> 构建 $VARIANT（minSdk $MIN_SDK，$PKG）"
    echo "============================================================"

    python3 "$ROOT/scripts/make_manifest.py" "$VARIANT" "$OUTDIR/AndroidManifest.xml"

    # 链接资源；--custom-package 固定 R 在 com.chatyue.app，组件名在清单里
    # 使用全限定类名，因此 applicationId 可以按端区分而不影响 Java 包。
    "$BT/aapt2" link \
        -o "$OUTDIR/base.apk" \
        -I "$AJ" \
        --manifest "$OUTDIR/AndroidManifest.xml" \
        -A "$ROOT/app/src/main/assets" \
        -R "$OUT/res/main.zip" \
        -R "$OUT/res/device.zip" \
        --custom-package com.chatyue.app \
        --java "$OUTDIR/gen" \
        --min-sdk-version "$MIN_SDK" \
        --target-sdk-version 30 \
        --version-code "$VERSION_CODE" \
        --version-name "$VERSION_NAME" \
        --auto-add-overlay

    find "$ROOT/app/src/main/java" "$OUTDIR/gen" -name "*.java" > "$OUTDIR/srcs.txt"
    if ! "$JAVAC" -nowarn -encoding UTF-8 -source 1.8 -target 1.8 -cp "$AJ" \
            -d "$OUTDIR/classes" @"$OUTDIR/srcs.txt" > "$OUTDIR/javac.log" 2>&1; then
        cat "$OUTDIR/javac.log"
        echo "!! $VARIANT Java 编译失败"
        exit 1
    fi
    echo "==> $VARIANT Java 编译通过：$(wc -l < "$OUTDIR/srcs.txt") 个源文件"

    find "$OUTDIR/classes" -name "*.class" > "$OUTDIR/classes.txt"
    if [ -x "$BT/d8" ]; then
        "$BT/d8" --release --min-api "$MIN_SDK" --lib "$AJ" \
            --output "$OUTDIR/dex" @"$OUTDIR/classes.txt"
    elif [ -x "$BT/dx" ]; then
        "$BT/dx" --dex --output="$OUTDIR/dex/classes.dex" "$OUTDIR/classes"
    else
        echo "找不到 d8/dx"; exit 1
    fi

    cp "$OUTDIR/dex/classes.dex" "$OUTDIR/apkroot/classes.dex"
    if [ -d "$ROOT/app/src/main/jniLibs" ]; then
        for d in "$ROOT"/app/src/main/jniLibs/*; do
            [ -d "$d" ] || continue
            mkdir -p "$OUTDIR/apkroot/lib/$(basename "$d")"
            cp -R "$d/." "$OUTDIR/apkroot/lib/$(basename "$d")/" 2>/dev/null || true
        done
    fi
    ( cd "$OUTDIR/apkroot" && zip -qr "$OUTDIR/base.apk" . )

    "$BT/zipalign" -p -f 4 "$OUTDIR/base.apk" "$OUTDIR/aligned.apk"
    "$BT/apksigner" sign \
        --ks "$KS" --ks-pass pass:android --key-pass pass:android --ks-key-alias chatyue \
        --min-sdk-version "$MIN_SDK" \
        --v1-signing-enabled true --v2-signing-enabled true $V3_FLAG \
        --out "$OUT/ChatYUE-$VERSION_NAME-$VARIANT.apk" "$OUTDIR/aligned.apk"
    "$BT/apksigner" verify --min-sdk-version "$MIN_SDK" "$OUT/ChatYUE-$VERSION_NAME-$VARIANT.apk"
    echo "==> 产出: $OUT/ChatYUE-$VERSION_NAME-$VARIANT.apk"
}

if [ -n "$ONLY" ]; then
    case "$ONLY" in
        phone)  build_one phone 3 com.chatyue.app ;;
        tablet) build_one tablet 14 com.chatyue.app.tablet ;;
        tv)     build_one tv 21 com.chatyue.app.tv ;;
        wear)   build_one wear 20 com.chatyue.app.wear ;;
        *) echo "未知变体: $ONLY"; exit 1 ;;
    esac
else
    build_one phone 3 com.chatyue.app
    build_one tablet 14 com.chatyue.app.tablet
    build_one tv 21 com.chatyue.app.tv
    build_one wear 20 com.chatyue.app.wear
fi

echo ""
echo "==> 全部完成"
ls -lh "$OUT"/ChatYUE-*.apk
