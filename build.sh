#!/bin/bash
# 影调相机 · 开源基础版 — 一键构建脚本
#
# 只编译相机基础框架：Camera2 预览/拍照、比例取景、变焦对焦闪光灯、
# 液态玻璃 UI、静默批处理队列、水印框、RAW 捕获。
# 滤镜算法 / 3D LUT / AI 场景模型 / super-res 均为占位桩，不含训练成果。
#
# 签名使用脚本自动生成的【示例密钥 example.jks】（密码 example123），
# 仅供本地调试。正式发布请删除它、换成你自己的密钥并修改下方密码。

set -e

# 所有路径相对脚本所在目录，clone 到任意位置都能编译
PROJ="$(cd "$(dirname "$0")" && pwd)"
OUT="$PROJ/build"
WORK="$OUT/work"

# Android SDK：优先读环境变量，否则用常见默认路径
SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-/opt/android-sdk}}"
BT="$(ls -d "$SDK"/build-tools/*/ 2>/dev/null | sort -V | tail -1 | sed 's:/$::')"
AJAR="$SDK/platforms/android-33/android.jar"
[ -d "$BT" ] || { echo "找不到 build-tools，请设置 ANDROID_HOME"; exit 1; }
[ -f "$AJAR" ] || { echo "找不到 android.jar ($AJAR)"; exit 1; }

# JDK
if [ -n "$JAVA_HOME" ] && [ -x "$JAVA_HOME/bin/javac" ]; then
  export PATH="$JAVA_HOME/bin:$PATH"
elif command -v javac >/dev/null 2>&1; then
  :
else
  echo "找不到 javac，请安装 JDK 8+ 或设置 JAVA_HOME"; exit 1
fi

rm -rf "$OUT"
mkdir -p "$WORK/res" "$WORK/classes" "$WORK/dex" "$WORK/gen"

echo "[1/5] 编译资源"
"$BT/aapt2" compile --dir "$PROJ/res" -o "$WORK/compiled.flata"

echo "[2/5] 链接资源"
"$BT/aapt2" link \
  -o "$WORK/base.apk" \
  -I "$AJAR" \
  --manifest "$PROJ/AndroidManifest.xml" \
  --java "$WORK/gen" \
  -A "$PROJ/assets" \
  --min-sdk-version 24 \
  --target-sdk-version 33 \
  --version-code 1 \
  --version-name "1.0-opensource" \
  "$WORK/compiled.flata"

echo "[3/5] 编译 Java 源码（无需 NDK / LUT / 模型）"
find "$PROJ/src" "$WORK/gen" -name "*.java" > "$WORK/sources.txt"
javac -source 8 -target 8 \
  -classpath "$AJAR" \
  -d "$WORK/classes" \
  @"$WORK/sources.txt" > "$WORK/javac.log" 2>&1 || true
if grep -q "error:" "$WORK/javac.log"; then
  echo "!!! javac 编译错误 !!!"
  grep "error:" "$WORK/javac.log" | head -40
  exit 1
fi
echo "  编译出的 class 数量: $(find "$WORK/classes" -name '*.class' | wc -l)"

echo "[4/5] 转 dex"
find "$WORK/classes" -name "*.class" > "$WORK/classlist.txt"
"$BT/d8" --lib "$AJAR" --output "$WORK/dex" @"$WORK/classlist.txt"
cp "$WORK/base.apk" "$WORK/final.apk"
(cd "$WORK/dex" && zip -q "$WORK/final.apk" classes.dex)
"$BT/zipalign" -f -p 4 "$WORK/final.apk" "$WORK/aligned.apk"

echo "[5/5] 用示例密钥签名（可安装调试）"
if [ ! -f "$PROJ/example.jks" ]; then
  keytool -genkeypair -v -keystore "$PROJ/example.jks" \
    -alias example -keyalg RSA -keysize 2048 -validity 10000 \
    -storepass example123 -keypass example123 \
    -dname "CN=OpenSource Example, OU=Dev, O=Dev, L=CN, ST=CN, C=CN" >/dev/null 2>&1
fi
"$BT/apksigner" sign \
  --ks "$PROJ/example.jks" \
  --ks-key-alias example \
  --ks-pass pass:example123 \
  --key-pass pass:example123 \
  --v1-signing-enabled true --v2-signing-enabled true --v3-signing-enabled true \
  --out "$PROJ/影调相机_开源基础版.apk" \
  "$WORK/aligned.apk"

echo ""
"$BT/apksigner" verify --print-certs "$PROJ/影调相机_开源基础版.apk" 2>/dev/null | grep -i 'Signer.*certificate.*SHA-256' | head -1
ls -lh "$PROJ/影调相机_开源基础版.apk"
echo "BUILD SUCCESS"
