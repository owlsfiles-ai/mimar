#!/usr/bin/env bash
# بناء libmimar_dwg.so (arm64-v8a، API 26) من GNU LibreDWG 0.15 + mimar_dwg.c
# GPL-3.0-or-later. يتطلب Android NDK r27 في المسار الموثّق أدناه (أو NDK_HOME).
# الأدوات: bash tools/setup-tools.sh --ndk من جذر المشروع (أو NDK_HOME).
# الاستعمال: bash build-native.sh [مجلد-عمل]   (الافتراضي: /tmp — انتبه: /tmp
# على مضيف البناء الحالي tmpfs بحجم 512MiB فقط، فمرّر مجلدًا على القرص.)
set -euo pipefail
cd "$(dirname "$0")"
CPP_DIR="$(pwd)"
APP_DIR="$(cd ../../../../.. && pwd)"          # dwg-android-app/
WORK="${1:-$APP_DIR/.native-work}"
NDK="${NDK_HOME:-${MIMAR_TOOLS:-$APP_DIR/.tools}/android-sdk/ndk/27.0.12077973}"
TC="$NDK/toolchains/llvm/prebuilt/linux-x86_64"
API=26
LIBREDWG_VER=0.15
LIBREDWG_SHA256=0be320387464f1ef272cd0fdfe89ef3cebe2f9e01de53371a98e4baf6e7784ac
mkdir -p "$WORK"
cd "$WORK"

if [ ! -f "libredwg-$LIBREDWG_VER.tar.xz" ]; then
  nice -n 19 curl -L --fail -o "libredwg-$LIBREDWG_VER.tar.xz" \
    "https://ftp.gnu.org/gnu/libredwg/libredwg-$LIBREDWG_VER.tar.xz"
fi
echo "$LIBREDWG_SHA256  libredwg-$LIBREDWG_VER.tar.xz" | sha256sum -c -

rm -rf "libredwg-$LIBREDWG_VER" android-build
tar -xf "libredwg-$LIBREDWG_VER.tar.xz"
cp -a "libredwg-$LIBREDWG_VER" android-build
cd android-build

# تهيئة متقاطعة: قارئ DWG فقط (بلا كتابة DWG/DXF/JSON/روابط/وثائق)؛
# 0.4.0 قراءة مباشرة بكيانات LibreDWG، لا مخرج DXF وسيط
nice -n 19 ./configure \
  --host=aarch64-linux-android \
  --disable-bindings --disable-docs --disable-python \
  --disable-write --disable-json --disable-shared --enable-static \
  CC="$TC/bin/aarch64-linux-android$API-clang" \
  AR="$TC/bin/llvm-ar" RANLIB="$TC/bin/llvm-ranlib" \
  STRIP="$TC/bin/llvm-strip" \
  CFLAGS="-Os -DNDEBUG -fstack-protector-strong -fPIC -ffunction-sections -fdata-sections -Wno-error=sign-compare -Wno-error=unknown-attributes" \
  > ../android-configure.log 2>&1
nice -n 19 make -j1 -C src > ../android-make-src.log 2>&1
ls -lh src/.libs/libredwg.a

# الجسر: ترويسات مصدر LibreDWG (config.h المولّد + bits.h الداخلي لتحويل codepage)
"$TC/bin/aarch64-linux-android$API-clang" -O2 -DNDEBUG -fstack-protector-strong -fPIC \
  -ffunction-sections -fdata-sections \
  -Wall -Wextra \
  -I src -I include -I "$CPP_DIR" \
  -c "$CPP_DIR/mimar_dwg.c" -o ../mimar_dwg.o

OUT="$APP_DIR/android/app/src/main/jniLibs/arm64-v8a/libmimar_dwg.so"
mkdir -p "$(dirname "$OUT")"
# محاذاة صفحات 16KB + تجريد + gc-sections لإسقاط ما لا يُستعمل
"$TC/bin/aarch64-linux-android$API-clang" -shared \
  -Wl,-z,max-page-size=16384 -Wl,--gc-sections \
  -Wl,--version-script="$CPP_DIR/mimar_dwg.map" \
  -Wl,-soname,libmimar_dwg.so \
  ../mimar_dwg.o src/.libs/libredwg.a -lm -o "$OUT"
"$TC/bin/llvm-strip" --strip-unneeded "$OUT"
ls -lh "$OUT"; sha256sum "$OUT"
"$TC/bin/llvm-readelf" -h "$OUT" | grep -E 'Class|Machine|Type'
"$TC/bin/llvm-readelf" -lW "$OUT" | grep -E 'LOAD' || true
"$TC/bin/llvm-nm" -D "$OUT" | grep -i mimar || true
