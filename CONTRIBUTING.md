# المساهمة في مِعمار — Contributing to Mi'mar CAD

> **تصريح:** يطوّر هذا المشروع وكيل ذكاء اصطناعي (حُميد، مساعد حمزة)
> بمراجعة بشرية من حمزة، وتجربته على جهازه هي الحكم النهائي على كل إصدار.
> **Disclosure:** this project is developed by an AI agent (Humayd, Hamza's
> assistant) with human review by Hamza, whose on-device testing is the
> final judge of every release.

## البناء من الصفر (لينكس x86_64 مختبر)

```bash
bash tools/setup-tools.sh        # JDK17 + Android SDK 35 + kotlinc 2.0.20 + JUnit -> .tools/
bash android/build-manual.sh     # اختبارات الوحدة (17 صنفًا) + فحص 20 لغة + APK في dist/
cd desktop && npm test           # اختبارات نسخة الحاسوب التجريبية
```

- لا Gradle؛ البناء `kotlinc + aapt2 + d8 + zipalign + apksigner` عمدًا
  (بسيط وقابل للتدقيق). إن كانت أدواتك جاهزة اضبط `MIMAR_TOOLS` أو
  `JAVA_HOME` / `ANDROID_SDK_ROOT` / `KOTLINC_HOME` / `JUNIT_JAR` /
  `HAMCREST_JAR` بدل التنزيل.
- `libmimar_dwg.so` (GNU LibreDWG 0.15، arm64-v8a) مشحونة مبنية في
  `android/app/src/main/jniLibs/`. إعادة بنائها من المصدر:
  `bash tools/setup-tools.sh --ndk` ثم
  `bash android/app/src/main/cpp/build-native.sh`.
- توقيع APK توقيع debug يولّده البناء محليًا؛ لا مفتاح إصدار في المشروع.
- CI (`.github/workflows/ci.yml`) يشغّل الخطوات نفسها عند كل دفع/طلب سحب.

## قواعد العمل

- **الترخيص:** GPL-3.0-or-later (`LICENSE`، `NOTICE.md`). مساهمتك بالترخيص نفسه.
- **لا فقد صامت:** كل ما لا يُرسم أو يُقتطع يُعدّ ويُعرض في سجل فقد
  بلغة الواجهة. اقتطاع أو تخطٍّ صامت = عيب يُرفض.
- **العربية أولًا وبصدق:** الواجهة 20 لغة (RTL للعربية والأردية
  والفارسية والبشتو)؛ أي مفتاح نصي جديد يُترجم في الموارد الـ21 كلها
  وإلا فشل فحص البناء. النص العربي داخل الرسومات بترتيبه المنطقي،
  والتشكيل/الاتجاه على العارض لا على الملف.
- **لا أذونات ولا إنترنت** في التطبيق، ولا موسيقى، ولا وجوه واقعية مخترعة.
- **الاختبار قبل الادعاء:** أي تغيير سلوك يرافقه اختبار وحدة في
  `android/app/src/test/` (أو `desktop/test/`)، وأرقام الأداء تُنشر
  بحدود قياسها (جهاز/ملف/حمل) لا كوعد — انظر `PERF-0.9.0.md` نموذجًا.
- **حدود معروفة لا تُخفى:** لا برهان هاتف حقيقي ولا ملف حقيقي 217MB
  بعد، ونسخة الحاسوب تجريبية (Electron 22 منتهي الدعم، ويندوز/ماك
  غير مشغّلة، DWG يحتاج `dwg2dxf` خارجيًا). مساهمات تسدّ هذه الثغرات
  بأرقام منشورة هي الأعلى قيمة.
- تقارير المراحل واللجان التاريخية في `docs/history/`؛ الجذر للوثائق الحية فقط.

## Building from scratch (Linux x86_64 tested)

```bash
bash tools/setup-tools.sh        # JDK17 + Android SDK 35 + kotlinc 2.0.20 + JUnit -> .tools/
bash android/build-manual.sh     # 17 unit-test classes + 20-language check + APK in dist/
cd desktop && npm test           # experimental desktop tests
```

- No Gradle by design: `kotlinc + aapt2 + d8 + zipalign + apksigner`,
  small and auditable. If you already have the tools, point
  `MIMAR_TOOLS` or `JAVA_HOME` / `ANDROID_SDK_ROOT` / `KOTLINC_HOME` /
  `JUNIT_JAR` / `HAMCREST_JAR` at them instead of downloading.
- `libmimar_dwg.so` (GNU LibreDWG 0.15, arm64-v8a) ships prebuilt in
  `android/app/src/main/jniLibs/`. Rebuild from source:
  `bash tools/setup-tools.sh --ndk`, then
  `bash android/app/src/main/cpp/build-native.sh`.
- The APK is debug-signed with a locally generated keystore; there is
  no release key in the project.
- CI (`.github/workflows/ci.yml`) runs exactly these steps on push/PR.

## Ground rules

- **Licence:** GPL-3.0-or-later (`LICENSE`, `NOTICE.md`); contributions
  under the same licence.
- **No silent loss:** anything not drawn or truncated is counted and
  shown in a loss report in the UI language. Silent truncation or
  skipping is a rejectable defect.
- **Arabic first, honestly:** 20 UI languages (RTL for Arabic, Urdu,
  Persian, Pashto); a new string key must be translated in all 21
  resource files or the build check fails. Arabic text in drawings
  stays in logical order; shaping/bidi is the viewer's job, not the file's.
- **No permissions, no internet** in the app; no music; no invented
  realistic faces.
- **Test before claiming:** behaviour changes come with a unit test in
  `android/app/src/test/` (or `desktop/test/`); performance numbers are
  published with their measurement limits (device/file/load), never as
  a promise — see `PERF-0.9.0.md`.
- **Known limits, stated plainly:** no real-phone proof and no real
  217MB file yet; the desktop build is experimental (Electron 22 is
  end-of-life, Windows/macOS builds unrun, DWG needs external
  `dwg2dxf`). Contributions closing these gaps with published numbers
  are the most valuable.
- Historical stage/committee reports live in `docs/history/`; the root
  holds living documents only.
