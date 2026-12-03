#!/bin/bash
# MoriMail 构建：aapt2 + javac + d8，不用 Gradle。
# 在 Ubuntu/Debian（及其他 Linux）上可用，需要 JDK 17+ 和带一个平台
# （android.jar）与一份 build-tools 的 Android SDK。
#
#   ./build.sh              -> dist/ 里的未签名 APK（自己签名）
#   ./build.sh --release    -> 已签名 APK；需要环境变量 KEYSTORE_PASS
#                              和 ${KEYSTORE_PATH:-keystore.jks} 处的 keystore
#                              （绝不要提交进仓库）
set -e
cd "$(dirname "$0")"

# ---------- 找 JDK ----------
if [ -z "$JAVA_HOME" ] || [ ! -x "$JAVA_HOME/bin/javac" ]; then
  for d in /usr/lib/jvm/java-17-openjdk-* /usr/lib/jvm/java-21-openjdk-* \
           /usr/lib/jvm/default-java "$HOME/workspace/tools/jdk17"; do
    if [ -x "$d/bin/javac" ]; then JAVA_HOME="$d"; break; fi
  done
fi
if { [ -z "$JAVA_HOME" ] || [ ! -x "$JAVA_HOME/bin/javac" ]; } && command -v javac >/dev/null; then
  JAVA_HOME="$(dirname "$(dirname "$(readlink -f "$(command -v javac)")")")"
fi
if [ ! -x "$JAVA_HOME/bin/javac" ]; then
  echo "没找到 JDK 17+。Ubuntu/Debian 上："
  echo "  sudo apt update && sudo apt install -y openjdk-17-jdk-headless"
  echo "  （或 default-jdk-headless；JDK 21 也可以）"
  exit 1
fi
export JAVA_HOME
export PATH="$JAVA_HOME/bin:$PATH"

# ---------- 找 Android SDK ----------
SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-${ANDROID_SDK:-}}}"
if [ -z "$SDK" ]; then
  for d in "$HOME/Android/Sdk" /opt/android-sdk "$HOME/workspace/tools/android-sdk"; do
    if [ -d "$d/build-tools" ]; then SDK="$d"; break; fi
  done
fi
if [ -z "$SDK" ] || [ ! -d "$SDK/build-tools" ]; then
  echo "没找到 Android SDK。装命令行工具，比如："
  echo "  mkdir -p ~/Android/Sdk/cmdline-tools"
  echo "  wget https://dl.google.com/android/repository/commandlinetools-linux-11076708_latest.zip"
  echo "  unzip commandlinetools-linux-11076708_latest.zip -d ~/Android/Sdk/cmdline-tools"
  echo "  mv ~/Android/Sdk/cmdline-tools/cmdline-tools ~/Android/Sdk/cmdline-tools/latest"
  echo "  yes | ~/Android/Sdk/cmdline-tools/latest/bin/sdkmanager --licenses"
  echo "  ~/Android/Sdk/cmdline-tools/latest/bin/sdkmanager \"platforms;android-34\" \"build-tools;35.0.0\""
  exit 1
fi
BT="$(ls -d "$SDK"/build-tools/*/ | sort -V | tail -1)"
BT="${BT%/}"
ANDROID_JAR="$(ls "$SDK"/platforms/android-*/android.jar 2>/dev/null | sort -V | tail -1)"
if [ -z "$ANDROID_JAR" ]; then
  echo "$SDK/platforms 下没有 Android 平台。装一个："
  echo "  $SDK/cmdline-tools/latest/bin/sdkmanager \"platforms;android-34\""
  exit 1
fi
BT_MAJOR="$(basename "$BT" | cut -d. -f1)"
JAVA_MAJOR="$(java -version 2>&1 | head -1 | sed -E 's/.*version "([0-9]+).*/\1/')"
if [ "${JAVA_MAJOR:-0}" -ge 21 ] && [ "${BT_MAJOR:-0}" -lt 35 ]; then
  echo "build-tools $BT_MAJOR 对 JDK $JAVA_MAJOR 太旧了（它的 d8 会崩）。"
  echo "装 build-tools 35 或更新，或改用 JDK 17。"
  exit 1
fi
echo "JDK: $JAVA_HOME"
echo "SDK: $SDK (build-tools: $BT)"

# ---------- 拉取依赖库 ----------
# 仓库只放文本：依赖 jar 首次构建时从 Maven Central 下载并校验 SHA-256。
mkdir -p libs
fetch_jar() {
  file="$1"; url="$2"; want="$3"
  if [ -f "$file" ]; then
    got="$(sha256sum "$file" | awk '{print $1}')"
    if [ "$got" = "$want" ]; then return; fi
    echo "$file 已存在，但 SHA-256 和钉住的值对不上。"
    echo "删掉它重跑，就会下载干净的副本。"
    exit 1
  fi
  echo "正在下载 $file"
  tmp="$(mktemp)"
  if command -v curl >/dev/null; then
    curl -fsSL -o "$tmp" "$url"
  elif command -v wget >/dev/null; then
    wget -q -O "$tmp" "$url"
  else
    echo "需要 curl 或 wget 才能下载 $file"
    rm -f "$tmp"
    exit 1
  fi
  got="$(sha256sum "$tmp" | awk '{print $1}')"
  if [ "$got" != "$want" ]; then
    echo "$file 的 SHA-256 对不上，拒绝使用。"
    rm -f "$tmp"
    exit 1
  fi
  mv "$tmp" "$file"
}
fetch_jar libs/android-mail.jar \
  https://repo1.maven.org/maven2/com/sun/mail/android-mail/1.6.7/android-mail-1.6.7.jar \
  12c4240aa3a4ccda37c49b4e6b880a797a21e03a4f8c7421a1b51e0db552b79c
fetch_jar libs/android-activation.jar \
  https://repo1.maven.org/maven2/com/sun/mail/android-activation/1.6.7/android-activation-1.6.7.jar \
  285713b2b549f382f26a57919ecddc4c83d9755737969fb7c006c905322bb253
fetch_jar libs/jsoup-1.18.3.jar \
  https://repo1.maven.org/maven2/org/jsoup/jsoup/1.18.3/jsoup-1.18.3.jar \
  5be1ccd3228ae5fd6eed1bd6d827bac2bc65b91c20e9957d16ea65f739f15302

VERSION="$(grep -o 'android:versionName="[^"]*"' app/AndroidManifest.xml | head -1 | cut -d'"' -f2)"
OUT=build
rm -rf $OUT
mkdir -p $OUT/gen $OUT/classes $OUT/dex $OUT/stage dist

echo "== aapt2 编译/链接 =="
"$BT/aapt2" compile --dir app/res -o $OUT/compiled.zip
"$BT/aapt2" link -o $OUT/base.apk -I "$ANDROID_JAR" --java $OUT/gen \
    --manifest app/AndroidManifest.xml $OUT/compiled.zip

echo "== javac 编译 =="
javac -encoding UTF-8 -source 8 -target 8 -bootclasspath "$ANDROID_JAR" \
    -cp "libs/android-mail.jar:libs/android-activation.jar:libs/jsoup-1.18.3.jar" \
    -d $OUT/classes $(find app/src $OUT/gen -name '*.java')

echo "== d8 转换 =="
jar cf $OUT/classes.jar -C $OUT/classes .
"$BT/d8" --release --lib "$ANDROID_JAR" --output $OUT/dex \
    $OUT/classes.jar libs/android-mail.jar libs/android-activation.jar libs/jsoup-1.18.3.jar

echo "== 打包 =="
cp $OUT/base.apk $OUT/app-unsigned.apk
cd $OUT/stage
for j in ../../libs/android-mail.jar ../../libs/android-activation.jar; do
  unzip -o -q "$j" 'META-INF/mailcap*' 'META-INF/javamail*' -x 'META-INF/*.SF' 'META-INF/*.RSA' 2>/dev/null || true
done
cd ../..
cp $OUT/dex/classes.dex $OUT/stage/classes.dex
cd $OUT/stage
zip -q ../app-unsigned.apk classes.dex META-INF/mailcap* META-INF/javamail* 2>/dev/null || zip -q ../app-unsigned.apk classes.dex
cd ../..
"$BT/zipalign" -f 4 $OUT/app-unsigned.apk $OUT/app-aligned.apk

if [ "$1" = "--release" ]; then
  echo "== 签名（发布版）=="
  KS="${KEYSTORE_PATH:-keystore.jks}"
  if [ -z "$KEYSTORE_PASS" ]; then
    echo "没设 KEYSTORE_PASS。没有它拒绝签发布版。"
    exit 1
  fi
  if [ ! -f "$KS" ]; then
    echo "没找到 keystore $KS。先创建自己的发布钥匙，比如："
    echo "  keytool -genkeypair -keystore keystore.jks -alias morimail -keyalg RSA -keysize 2048 -validity 10000"
    echo "别放进 git；丢了它就没法发升级版了。"
    exit 1
  fi
  "$BT/apksigner" sign --ks "$KS" --ks-pass "pass:$KEYSTORE_PASS" --key-pass "pass:$KEYSTORE_PASS" \
      --out "dist/morimail-v$VERSION.apk" $OUT/app-aligned.apk
  "$BT/apksigner" verify --print-certs "dist/morimail-v$VERSION.apk" | head -3
  ls -lh "dist/morimail-v$VERSION.apk"
else
  cp $OUT/app-aligned.apk "dist/morimail-v$VERSION-unsigned.apk"
  echo "未签名 APK：dist/morimail-v$VERSION-unsigned.apk"
  echo "用自己的钥匙签名，或运行：KEYSTORE_PASS=... ./build.sh --release"
  ls -lh "dist/morimail-v$VERSION-unsigned.apk"
fi
echo "构建成功"
