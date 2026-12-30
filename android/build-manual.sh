#!/usr/bin/env bash
# بناء يدوي بلا Gradle: kotlinc + aapt2 + d8 + zipalign + apksigner.
# الأدوات من .tools/ داخل المشروع (bash tools/setup-tools.sh من جذر المشروع)
# أو من متغيرات بيئة: MIMAR_TOOLS / JAVA_HOME / ANDROID_SDK_ROOT / KOTLINC_HOME /
# JUNIT_JAR / HAMCREST_JAR / MIMAR_KEYSTORE. لا اعتماد على أي مجلد خارج المشروع.
set -euo pipefail
cd "$(dirname "$0")"
ROOT="$(cd .. && pwd)"
TOOLS="${MIMAR_TOOLS:-$ROOT/.tools}"
# JDK المجلوب إلى .tools يسبق JAVA_HOME الموروث: في CI يضبط الـrunner
# JAVA_HOME على JDK أحدث (25) فينهار kotlinc 2.0.20 وهو يحلّل رقم
# إصداره، رغم أن setup-tools.sh جلب JDK17. تجاوز صريح: MIMAR_JAVA_HOME.
# The fetched .tools JDK wins over an inherited JAVA_HOME: CI runners
# preset JAVA_HOME to a newer JDK (25) and kotlinc 2.0.20 crashes parsing
# its version string, even though setup-tools.sh fetched JDK17.
# Explicit override: MIMAR_JAVA_HOME.
if [ -n "${MIMAR_JAVA_HOME:-}" ]; then export JAVA_HOME="$MIMAR_JAVA_HOME"
elif [ -x "$TOOLS/jdk-17/bin/java" ]; then export JAVA_HOME="$TOOLS/jdk-17"
else export JAVA_HOME="${JAVA_HOME:-$TOOLS/jdk-17}"; fi
SDK="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-$TOOLS/android-sdk}}"
BT="$SDK/build-tools/35.0.0"
AJAR="$SDK/platforms/android-35/android.jar"
KOTLINC_HOME="${KOTLINC_HOME:-$TOOLS/kotlinc}"
KOTLINC="$KOTLINC_HOME/bin/kotlinc"; STD="$KOTLINC_HOME/lib/kotlin-stdlib.jar"
JUNIT="${JUNIT_JAR:-$TOOLS/junit.jar}"; HAMCREST="${HAMCREST_JAR:-$TOOLS/hamcrest.jar}"
for f in "$JAVA_HOME/bin/java" "$BT/aapt2" "$AJAR" "$KOTLINC" "$STD" "$JUNIT" "$HAMCREST"; do
  [ -e "$f" ] || { echo "✗ أداة غائبة: $f" >&2
    echo "  اجلب الأدوات:  bash $ROOT/tools/setup-tools.sh" >&2
    echo "  أو اضبط MIMAR_TOOLS/JAVA_HOME/ANDROID_SDK_ROOT/KOTLINC_HOME على أدواتك." >&2
    exit 1; }
done
OUT=build-manual; rm -rf "$OUT"; mkdir -p "$OUT/classes" "$OUT/test-classes" "$OUT/res" ../dist
export JAVA_OPTS="-Xmx512m"; export PATH="$JAVA_HOME/bin:$PATH"
echo "• تجميع المصادر…"
"$KOTLINC" -cp "$AJAR" -d "$OUT/classes" app/src/main/java/com/owl/mimar/*.kt
echo "• الاختبارات…"
"$KOTLINC" -cp "$AJAR:$OUT/classes:$JUNIT:$HAMCREST" -d "$OUT/test-classes" app/src/test/java/com/owl/mimar/*.kt
"$JAVA_HOME/bin/java" -Xmx256m -cp "$OUT/classes:$OUT/test-classes:$STD:$JUNIT:$HAMCREST" org.junit.runner.JUnitCore com.owl.mimar.DxfTest com.owl.mimar.EditTest com.owl.mimar.FeaturesTest com.owl.mimar.FixesTest com.owl.mimar.Dwg031Test com.owl.mimar.SafeInsetsTest com.owl.mimar.DwgModelTest com.owl.mimar.ArchiveGeomTest com.owl.mimar.StartupInsetsTest com.owl.mimar.Perf050Test com.owl.mimar.Pro060Test com.owl.mimar.Parity070Test com.owl.mimar.Worker071Test com.owl.mimar.Model3DTest com.owl.mimar.LangChoiceTest com.owl.mimar.NumeralsTest com.owl.mimar.SampleTest com.owl.mimar.Perf090Test com.owl.mimar.Library100Test com.owl.mimar.AiTest com.owl.mimar.SecretStoreTest
echo "• فحص مفاتيح اللغات 20…"
python3 - <<'PYEOF'
import glob, re, sys
ref=None; locs=sorted(glob.glob('app/src/main/res/values-*/strings.xml'))
assert len(locs)==20, locs
def load(f):
    txt=open(f).read()
    return dict(re.findall(r'<string name="([^"]+)">([^<]*)</string>', txt))
refd=load(locs[0]); ref=set(refd)
def specs(v): return sorted(re.findall(r'%(?:\d+\$)?[ds]', v))
for f in locs+['app/src/main/res/values/strings.xml']:
    d=load(f); keys=set(d)
    assert keys==ref, (f, ref-keys, keys-ref)
    for k,v in d.items():
        assert v.strip(), (f,k)
        assert specs(v)==specs(refd[k]), (f,k,specs(v),specs(refd[k]))
print(f"✓ {len(locs)} لغة × {len(ref)} مفتاحًا بلا نقص، ومواضع % متطابقة")
PYEOF
echo "• الموارد والأيقونة…"
"$BT/aapt2" compile --dir app/src/main/res -o "$OUT/res.zip"
mkdir -p app/src/main/assets
"$BT/aapt2" link -o "$OUT/base.apk" -I "$AJAR" --manifest app/src/main/AndroidManifest.xml \
  -A app/src/main/assets \
  --min-sdk-version 26 --target-sdk-version 35 "$OUT/res.zip"
echo "• dex…"
(cd "$OUT/classes" && "$JAVA_HOME/bin/jar" cf ../classes.jar .)
"$BT/d8" --lib "$AJAR" --min-api 26 --output "$OUT" "$OUT/classes.jar" "$STD"
add_to_zip() {
  local archive="$1" entry="$2" level="${3:-}"
  if command -v zip >/dev/null 2>&1; then
    if [ -n "$level" ]; then zip -q "$level" "$archive" "$entry"
    else zip -q "$archive" "$entry"; fi
  else
    python3 - "$archive" "$entry" "$level" <<'PYZIP'
import sys, zipfile
arch, entry, lvl = sys.argv[1], sys.argv[2], sys.argv[3]
comp = zipfile.ZIP_DEFLATED
kw = {"compresslevel": 9} if lvl == "-9" else {}
with zipfile.ZipFile(arch, "a", compression=comp, **kw) as zf:
    zf.write(entry, entry)
PYZIP
  fi
}
cp "$OUT/base.apk" "$OUT/unsigned.apk"; (cd "$OUT" && add_to_zip unsigned.apk classes.dex)
echo "• المكتبة الأصلية DWG (arm64-v8a)…"
SO="app/src/main/jniLibs/arm64-v8a/libmimar_dwg.so"
[ -f "$SO" ] || { echo "✗ غائبة: $SO — ابنِها بـ app/src/main/cpp/build-native.sh" >&2; exit 1; }
mkdir -p "$OUT/lib/arm64-v8a"; cp "$SO" "$OUT/lib/arm64-v8a/"
# مضغوطة deflate داخل APK (كانت مخزّنة -0 فتضخّم APK إلى 7.7MB):
# extractNativeLibs=true في البيان فيستخرجها النظام عند التثبيت بمحاذاة
# صفحاتها الداخلية 16KB (max-page-size في رابط .so)، ولا حاجة لمحاذاة
# إدخال zip للمكتبة المضغوطة. الهدف APK دون 3.5MB.
(cd "$OUT" && add_to_zip unsigned.apk lib/arm64-v8a/libmimar_dwg.so -9)
"$BT/zipalign" -f 4 "$OUT/unsigned.apk" "$OUT/aligned.apk"
"$BT/zipalign" -c 4 "$OUT/aligned.apk" && echo "✓ محاذاة zip، و.so مضغوطة داخل APK"
KS="${MIMAR_KEYSTORE:-$TOOLS/debug.keystore}"
if [ ! -f "$KS" ]; then
  echo "• توليد مخزن مفاتيح debug محلي (للتوقيع التجريبي فقط)…"
  mkdir -p "$(dirname "$KS")"
  "$JAVA_HOME/bin/keytool" -genkeypair -keystore "$KS" -storepass android -keypass android \
    -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 10000 \
    -dname "CN=Android Debug,O=Android,C=US" >/dev/null 2>&1
fi
"$BT/apksigner" sign --ks "$KS" --ks-pass pass:android --key-pass pass:android \
  --out ../dist/mimar-0.11.0-debug.apk "$OUT/aligned.apk"
"$BT/apksigner" verify ../dist/mimar-0.11.0-debug.apk
"$BT/aapt2" dump badging ../dist/mimar-0.11.0-debug.apk | sed -n "1,5p"
ls -l ../dist/mimar-0.11.0-debug.apk; sha256sum ../dist/mimar-0.11.0-debug.apk
