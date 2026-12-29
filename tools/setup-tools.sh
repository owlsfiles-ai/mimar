#!/usr/bin/env bash
# جلب أدوات بناء مِعمار إلى .tools/ داخل المشروع (لا اعتماد على أي مجلد خارجي).
# Fetch Mi'mar build tools into .tools/ inside the project (no external folders).
#
# الاستعمال / Usage:
#   bash tools/setup-tools.sh            # JDK17 + Android SDK + kotlinc + JUnit
#   bash tools/setup-tools.sh --ndk      # + NDK r27 (لإعادة بناء libmimar_dwg.so فقط)
#
# متغيرات اختيارية / Optional overrides:
#   MIMAR_TOOLS=/path   مجلد الأدوات بدل .tools/ (يقرأه build-manual.sh أيضًا)
#   JAVA_HOME, ANDROID_SDK_ROOT, KOTLINC_HOME: إن ضُبطت وكانت صالحة تُستعمل كما هي
#   ولا تُنزَّل نسخة منها (انظر android/build-manual.sh).
#
# الإصدارات المثبتة هي التي بُني واختُبر بها 0.9.0:
#   Temurin JDK 17, Android build-tools 35.0.0, platform android-35,
#   Kotlin 2.0.20, JUnit 4.13.2, hamcrest-core 1.3, NDK 27.0.12077973 (اختياري).
# لينكس x86_64 هو المضيف المختبر؛ على مضيف آخر عدّل روابط التنزيل أدناه.
set -euo pipefail
cd "$(dirname "$0")/.."
TOOLS="${MIMAR_TOOLS:-$PWD/.tools}"
mkdir -p "$TOOLS"
DL="$TOOLS/.downloads"; mkdir -p "$DL"

fetch() { # fetch URL FILE
  if [ ! -s "$DL/$2" ]; then
    echo "• تنزيل $2 …"
    curl -fL --retry 3 -o "$DL/$2.part" "$1" && mv "$DL/$2.part" "$DL/$2"
  fi
}

# --- JDK 17 (Temurin) ---
if [ ! -x "$TOOLS/jdk-17/bin/java" ]; then
  fetch "https://api.adoptium.net/v3/binary/latest/17/ga/linux/x64/jdk/hotspot/normal/eclipse" jdk17.tar.gz
  mkdir -p "$TOOLS/jdk-17.tmp" && tar -xzf "$DL/jdk17.tar.gz" -C "$TOOLS/jdk-17.tmp" --strip-components=1
  mv "$TOOLS/jdk-17.tmp" "$TOOLS/jdk-17"
fi
export JAVA_HOME="$TOOLS/jdk-17"; export PATH="$JAVA_HOME/bin:$PATH"
java -version 2>&1 | head -1

# --- Kotlin compiler 2.0.20 ---
if [ ! -x "$TOOLS/kotlinc/bin/kotlinc" ]; then
  fetch "https://github.com/JetBrains/kotlin/releases/download/v2.0.20/kotlin-compiler-2.0.20.zip" kotlin-compiler-2.0.20.zip
  (cd "$TOOLS" && unzip -qo "$DL/kotlin-compiler-2.0.20.zip")
fi
"$TOOLS/kotlinc/bin/kotlinc" -version 2>&1 | head -1

# --- JUnit 4.13.2 + hamcrest-core 1.3 (Maven Central) ---
if [ ! -s "$TOOLS/junit.jar" ]; then
  fetch "https://repo1.maven.org/maven2/junit/junit/4.13.2/junit-4.13.2.jar" junit.jar
  cp "$DL/junit.jar" "$TOOLS/junit.jar"
fi
if [ ! -s "$TOOLS/hamcrest.jar" ]; then
  fetch "https://repo1.maven.org/maven2/org/hamcrest/hamcrest-core/1.3/hamcrest-core-1.3.jar" hamcrest.jar
  cp "$DL/hamcrest.jar" "$TOOLS/hamcrest.jar"
fi

# --- Android SDK: cmdline-tools ثم build-tools 35.0.0 وplatform android-35 ---
SDK="$TOOLS/android-sdk"
if [ ! -x "$SDK/cmdline-tools/latest/bin/sdkmanager" ]; then
  # رابط cmdline-tools الرسمي من Google (linux)؛ حدّث الرقم عند تغيّره.
  fetch "https://dl.google.com/android/repository/commandlinetools-linux-11076708_latest.zip" cmdline-tools.zip
  mkdir -p "$SDK/cmdline-tools/latest"
  (cd "$SDK/cmdline-tools/latest" && unzip -qo "$DL/cmdline-tools.zip" && \
   [ -d cmdline-tools ] && mv cmdline-tools/* . && rmdir cmdline-tools || true)
fi
export ANDROID_SDK_ROOT="$SDK"
yes | "$SDK/cmdline-tools/latest/bin/sdkmanager" --sdk_root="$SDK" --licenses >/dev/null 2>&1 || true
PKGS=("build-tools;35.0.0" "platforms;android-35" "platform-tools")
if [ "${1:-}" = "--ndk" ]; then PKGS+=("ndk;27.0.12077973"); fi
"$SDK/cmdline-tools/latest/bin/sdkmanager" --sdk_root="$SDK" "${PKGS[@]}"

# في CI: صدّر الأدوات المجلوبة للخطوات التالية، وإلا تسرّب JAVA_HOME
# الخاص بالـrunner (JDK أحدث) إلى خطوة البناء فانهار kotlinc 2.0.20
# وهو يحلّل رقم إصداره. / In CI, export the fetched toolchain to later
# steps; otherwise the runner's own JAVA_HOME leaks into the build step
# and kotlinc 2.0.20 crashes parsing its version string.
if [ -n "${GITHUB_ENV:-}" ]; then
  { echo "JAVA_HOME=$TOOLS/jdk-17"
    echo "ANDROID_SDK_ROOT=$SDK"
    echo "KOTLINC_HOME=$TOOLS/kotlinc"; } >> "$GITHUB_ENV"
fi

echo "✓ الأدوات جاهزة في $TOOLS"
echo "  البناء:  bash android/build-manual.sh"
echo "  (libmimar_dwg.so مشحونة مبنية في android/app/src/main/jniLibs/؛"
echo "   إعادة بنائها من المصدر: bash tools/setup-tools.sh --ndk ثم"
echo "   bash android/app/src/main/cpp/build-native.sh)"
