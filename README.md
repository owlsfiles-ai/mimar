# مِعمار Mi'mar CAD

عارض ومحرّر علامات لمخططات CAD على أندرويد، حرّ ومفتوح المصدر
**GPL-3.0-or-later** (انظر `LICENSE` و`NOTICE.md`).
الإصدار الحالي **0.11.1** أندرويد (versionCode 16، توقيع debug للتجربة، arm64-v8a فقط) و**0.3.1** حاسوب.

> **تصريح:** هذا المشروع يطوّره وكيل ذكاء اصطناعي (حُميد، مساعد حمزة)
> بمراجعة بشرية من حمزة، وتجربته على جهازه هي الحكم النهائي على كل إصدار.

![نسخة الحاسوب التجريبية تفتح العيّنة الأصلية بواجهة عربية RTL](desktop/screenshots/01-sample.png)

*لقطة حقيقية من حزمة الحاسوب التجريبية (لينكس، Xvfb) تفتح العيّنة
الأصلية: مخطط أرضي وواجهة ومقطع، 19 طبقة دلالية. لا لقطة هاتف حقيقي
بعد — انظر «حدود باقية» أدناه.*

![معاينة العيّنة الأصلية بعربية سليمة التشكيل والاتجاه](preview/preview-0.9.0-sample.png)

*معاينة العيّنة نفسها (`tools/render_sample_preview.py`، تشكيل واتجاه
عربي سليم).*

## ما الجديد في 0.11.1 / 0.3.1

توطين الواجهتين في 20 لغة (ترجمات آلية تحتاج مراجعة ناطقين)، بحث الحاسوب في النصوص والطبقات، Electron 45.8.3، تصدير DXF يحفظ bulge، اتجاه البثق OCS، فك `$DWGCODEPAGE`، وتشفير مفتاح الذكاء الاصطناعي في أندرويد بـKeystore AES-256-GCM واستبعاده من النسخ الاحتياطي.

## الذكاء الاصطناعي بجميع الطرق

مساعد داخل مِعمار (تبويب في الحاسوب، قائمة في أندرويد) يعمل بأي طريق
لديك: مفتاح API (OpenAI / Claude / Gemini / DeepSeek / Groq /
OpenRouter / Mistral / xAI)، نموذج محلي بلا مفتاح (Ollama / LM
Studio)، نقطة نهاية مخصصة متوافقة مع OpenAI، متغيرات بيئة، أو
نسخًا ولصقًا يدويًا. اسأل عن المخطط، دقّقه، أو اطلب الرسم بلغة
طبيعية — الإجراءات المقترحة تُراجع وتُؤكَّد قبل التطبيق.

## ما الجديد في 0.10.0

- مكتبة مرتبة فعلًا (الأحدث أولًا، ترحيل تلقائي من 0.9.0) مع مفضلة
  ملفات وبحث عربي مطبّع؛ بحث موحّد في النصوص والطبقات والكتل
  والعلامات بسقف عرض معلن؛ بحث طبقات وملاءمة حدود طبقة بضغط مطوّل؛
  خصائص بلا تحديد تعرض إحصاء الرسم؛ أوامر لوحة لأدوات كانت غائبة
  عنها. إصلاح مقياس إشارة العرض ومصغّرة الحدود المنحلّة.
  التفاصيل والحدود الصريحة: `ANDROID-0.10.0.md`.

## ما الجديد في 0.9.0

- **فتح الملفات الكبيرة تدفقيًا وتقدميًا:** محلّل DXF سطرًا بسطر بلا
  نسخ النص كاملًا في الذاكرة، وأول لقطة قابلة للعرض بعد 20 ألف كيان
  ثم تحديثات تحفظ العرض والطبقات والعلامات؛ وفكّ نموذج DWG بمرورين
  مع لقطات تقدمية كل 50 ألف كيان بعد اكتمال العامل الأصلي.
- **تدهور رشيق معلن لا فشل كامل:** سقف 500 ألف كيان و4 ملايين نقطة
  لـDXF (و700 ألف توسّع لـDWG)؛ بلوغه يقتطع ويعرض ما اكتمل مع تنبيه
  «اقتُطع عند حد أمان» بلغة الواجهة وسجل فقد مفصّل — لا اقتطاع صامت.
  حدّ ملف DXF صار 1GiB (السقف الحاكم الكيانات)، والشبكيات
  OBJ/STL/GLB بحدّها الخاص 128MiB لأنها تُقرأ في الذاكرة.
- **تكبير وتحرير أخفّ:** فهرس مكاني مسطّح، تجهيز خلفي (فهرس/نصوص/
  ملاءمة متينة)، رسم مجمّع بمسارات لكل لون، لقطة إيماءة خلفية بهامش
  حول النافذة، وانجذاب/تحديد عبر الفهرس لا مسح كل الكيانات.
- **لغة تلقائية:** الافتراضي لغة الجهاز إن كانت من العشرين المدعومة
  وإلا الإنجليزية، والاختيار اليدوي المحفوظ يتقدّم دائمًا، مع RTL
  للعربية والأردية والفارسية والبشتو.
- **عيّنة أصلية جديدة** بدل القديمة المحذوفة نهائيًا: مركز حيّ ثقافي
  26.40×13.20م (مخطط أرضي وواجهة جنوبية ومقطع، 19 طبقة دلالية،
  518 كيانًا بعد توسّع الكتل، صفر متخطّى)، مولّدة من تصميم المشروع
  نفسه بـ`tools/gen_mimar_sample.py`، ومضمّنة في التطبيق
  (`samples/mimar-sample.dxf`).

## قياسات الأداء — صادقة بحدودها

قيست على JVM المضيف بملفات DXF اصطناعية مختلطة الأنواع، والمضيف كان
مضغوطًا بأعمال متوازية فالأزمنة المطلقة منتفخة ولا تصلح وعدًا لزمن
الهاتف؛ أرقام الذاكرة والنسب قبل/بعد بنفس الملفات هي الحجة
(التفاصيل في `PERF-0.9.0.md`):

| الحالة | قبل | بعد |
|---|---|---|
| DXF ‏100 ألف كيان (5.9MB) ذروة ذاكرة | 310MB | 103MB |
| DXF ‏500 ألف كيان (31MB)، كومة 512MB | OOM لا يفتح | يفتح، ذروة 302MB |
| DXF ‏500 ألف كيان، كومة 256MB | — | يفتح، ذروة 214MB |
| DXF ‏مليون كيان | فشل كامل | لقطة أولى ثم 500 ألف مقتطع معلن |
| استعلام ملء شاشة 300 ألف ×60 | 28.7 ث | 0.90 ث |
| انجذاب موضعي ×60 | مسح كامل 2.9 ث | ~0 عبر الفهرس |

حدود صريحة: لا قياس على هاتف حقيقي ولا ملف حقيقي بحجم 217MB في
المشروع بعد؛ ذروة DXF الكبير ما تزال مرتفعة بسبب قمامة الأسطر،
وسقف الكيانات باقٍ حتى نموذج كيانات مسطّح؛ لقطة الإيماءة قد تبهت
عند قرص يتجاوز ~2.5× مقياس الالتقاط حتى الاستقرار؛ وزمن LibreDWG
نفسه لم يتغير إلا بمهلة عامل تتناسب مع حجم الملف.

## المزايا

- **DXF نصي** (تدفقي): طبقات (إظهار/تجميد/قفل/عزل/لون/بحث)، قياس
  بانجذاب (طرف/وسط/مركز/تقاطع/عمودي/مماسي/شبكة)، علامات وتحرير
  وحفظ تلقائي لكل ملف، أبعاد ونصوص عربية، تهشير صلب/نمطي/متدرج،
  كتل متداخلة، فضاء ورق، بحث واستبدال في النصوص، قوالب معمارية/
  إنشائية، عرض مزدوج.
- **DWG** عبر GNU LibreDWG 0.15 مضمّنًا (`libmimar_dwg.so`،
  arm64-v8a فقط) في عملية معزولة `:dwg` بمهلة تتناسب مع الحجم
  وحراسة ذاكرة؛ تحذيرات التحويل والفقد تُعدّ وتُعرض في سجل قابل
  للتمرير — لا فقد صامت. حدّ فتح عام 3GiB ببثّ إلى ملف مؤقت.
- **شبكيات** OBJ/STL/GLB تُفتح كرسم أيزومتري، وبثق دلالي بالطبقات
  (جدران/أعمدة/سقف/نوافذ/أبواب/سلالم/أساسات) وتصدير **GLB/OBJ**.
- **تصدير** DXF/SVG/PNG/PDF/CSV/GLB/OBJ وحزمة، حفظًا ومشاركة.
- **20 لغة** تلقائية أو يدوية، بلا أذونات وبلا إنترنت. APK نحو 3MB:
  المكتبة الأصلية مضغوطة داخل APK وتُستخرج عند التثبيت.

## نسخة الحاسوب — تجريبية

`desktop/` نسخة حاسوب **تجريبية** مستقلة الرقم (**0.3.1**،
GPL-3.0-or-later)، ليست منتجًا بخمس منصات: عارض DXF نصي واسع
البدائيات مع طبقات وقياس بانجذاب وتصدير PNG/OBJ/GLB ولغة عربية
RTL/إنجليزية. حدودها الصريحة:

- **Electron 45.8.3** وحزمها كبيرة (~90MB)؛ بديل أخف عمل لاحق.
- **DWG في ويندوز/لينكس** يستعمل `dwg2dxf` المضمّن في الحزمة؛
  **ماك تجريبي** بلا أداة مضمّنة ويحتاج `dwg2dxf` خارجيًا.
- لينكس AppImage تُختبر في بيئة البناء؛ ويندوز x64 وماك x64/arm64
  zip تُبنى متقاطعًا **ولم تُشغَّل على نظاميها بعد**، وكلها بلا
  توقيع كود (تحذير SmartScreen/Gatekeeper متوقع).

اختباراتها بالعيّنة الأصلية ناجحة (`cd desktop && npm test`).
التفاصيل في `desktop/REPORT.md` و`desktop/README.md`.

## حدود باقية (لا يمكن إثباتها عندنا)

- **تجربة هاتف حمزة على 0.9.0 لم تحصل بعد**، فلا لقطة جهاز حقيقي
  ولا قياس إطار/ذاكرة على هاتف؛ حكمه على جهازه هو الحكم النهائي.
- **ملف حقيقي بحجم 217MB لم يُفتح بعد**؛ أرقام الملفات الكبيرة
  اصطناعية على JVM المضيف (`PERF-0.9.0.md` بحدودها).
- سقفا اقتطاع معلنان (500 ألف كيان DXF / 700 ألف توسّع DWG)،
  وDWG arm64-v8a فقط، وتوقيع APK توقيع debug للتجربة.
- بوابة الاستحقاق ودرجاتها بصدق: `GATE-0.9.0.md`.

## البناء (مستقل، من الصفر)

```bash
bash tools/setup-tools.sh     # JDK17 + Android SDK 35 + kotlinc + JUnit -> .tools/
bash android/build-manual.sh  # اختبارات وحدة (17 صنفًا) + فحص 20 لغة + APK في dist/
cd desktop && npm test        # اختبارات الحاسوب التجريبي
```

لا Gradle ولا اعتماد على مجلدات خارج المشروع؛ من عنده الأدوات يضبط
`MIMAR_TOOLS` أو `JAVA_HOME`/`ANDROID_SDK_ROOT`/`KOTLINC_HOME`.
`libmimar_dwg.so` مشحونة مبنية؛ إعادة بنائها:
`bash tools/setup-tools.sh --ndk` ثم
`bash android/app/src/main/cpp/build-native.sh`.
CI في `.github/workflows/ci.yml`، ودليل المساهمة `CONTRIBUTING.md`،
وسجل التغييرات `CHANGELOG.md`، وتقارير المراحل التاريخية في
`docs/history/`. تقارير هذا الإصدار: `PERF-0.9.0.md` (الأداء)،
`LANG-SAMPLE-0.9.0.md` (اللغة والعيّنة)، `desktop/REPORT.md`
(الحاسوب). الصيغ وبواباتها: `FORMATS.md`.

---

# Mi'mar CAD (English)

An Android CAD drawing viewer and markup editor, free and open source
under **GPL-3.0-or-later** (see `LICENSE` and `NOTICE.md`).
Current release: Android **0.11.1** (versionCode 16, debug-signed for testing, arm64-v8a only) and desktop **0.3.1**.

 > **Disclosure:** this project is developed by an AI agent (Humayd,
> Hamza's assistant) with human review by Hamza, whose testing on his
> own device is the final judge of every release.

![Experimental desktop build opening the original sample, Arabic RTL UI](desktop/screenshots/01-sample.png)

*Real screenshot from the experimental desktop package (Linux, Xvfb)
opening the original sample: floor plan, elevation and section, 19
semantic layers. No real-phone screenshot yet — see "Remaining
limits" below.*

![Preview of the original sample with correctly shaped Arabic](preview/preview-0.9.0-sample.png)

*Preview of the same sample (`tools/render_sample_preview.py`, correct
Arabic shaping and direction).*

## What's new in 0.9.0

- **Streaming, progressive opening of large files:** the DXF parser
  reads line by line without holding the whole text in memory; the
  first viewable snapshot appears after 20k entities, then updates
  preserve view, layers and marks. DWG model decoding is two-pass
  with progressive snapshots every 50k entities once the native
  worker finishes.
- **Graceful, announced degradation instead of total failure:** caps
  of 500k entities / 4M points for DXF (700k expansion for DWG);
  hitting a cap truncates, shows what completed, and says so in the
  UI language with a detailed loss report — never silent truncation.
  The DXF file limit is now 1GiB (entities are the governing cap);
  OBJ/STL/GLB meshes keep their own 128MiB limit as they load into
  memory.
- **Lighter zoom and pan:** flat spatial index, background
  preparation (index/text/robust fit), batched per-colour path
  drawing, a background gesture snapshot with margin, and
  snap/selection through the index instead of scanning all entities.
- **Automatic language:** defaults to the device language when it is
  one of the 20 supported, otherwise English; a saved manual choice
  always wins; RTL for Arabic, Urdu, Persian and Pashto.
- **New original sample** replacing the old one, which was removed
  entirely: a neighbourhood community centre, 26.40×13.20 m (floor
  plan, south elevation and section, 19 semantic layers, 518
  entities after block expansion, zero skipped), generated from the
  project's own design by `tools/gen_mimar_sample.py` and bundled in
  the app (`samples/mimar-sample.dxf`).

## Performance measurements — honest, with limits

Measured on the host JVM with mixed-type synthetic DXF files while the
host was heavily loaded by parallel work, so absolute times are
inflated and are not a promise for phone timings; memory figures and
before/after ratios on identical files are the evidence (details in
`PERF-0.9.0.md`):

| Case | Before | After |
|---|---|---|
| DXF 100k entities (5.9MB), peak memory | 310MB | 103MB |
| DXF 500k entities (31MB), 512MB heap | OOM, would not open | opens, 302MB peak |
| DXF 500k entities, 256MB heap | — | opens, 214MB peak |
| DXF 1M entities | total failure | first snapshot, then 500k announced-truncated |
| Full-screen query 300k ×60 | 28.7s | 0.90s |
| Local snap query ×60 | full scan 2.9s | ~0 via index |

Explicit limits: no measurement on a real phone and no real 217MB
file in the project yet; large-DXF peak memory is still high due to
line garbage, and the entity cap remains until a flat entity model;
the gesture snapshot may blur when pinching beyond ~2.5× its capture
scale until settle; LibreDWG's own time is unchanged except for a
size-proportional worker timeout.

## Features

- **Text DXF** (streaming): layers (show/freeze/lock/isolate/colour/
  search), snapping measurement (endpoint/midpoint/centre/
  intersection/perpendicular/tangent/grid), marks and editing with
  per-file autosave, dimensions and Arabic text, solid/pattern/
  gradient hatch, nested blocks, paper space, text search/replace,
  architectural/structural templates, dual view.
- **DWG** via bundled GNU LibreDWG 0.15 (`libmimar_dwg.so`,
  arm64-v8a only) in an isolated `:dwg` process with a
  size-proportional timeout and memory guard; conversion warnings
  and losses are counted and shown in a scrollable report — no
  silent loss. General open limit 3GiB, streamed to a temp file.
- **Meshes** OBJ/STL/GLB open as an isometric drawing; semantic
  layer extrusion (walls/columns/roof/windows/doors/stairs/
  foundations) and **GLB/OBJ** export.
- **Export** DXF/SVG/PNG/PDF/CSV/GLB/OBJ and package, save or share.
- **20 languages**, automatic or manual; no permissions, no internet.
  APK ≈3MB: the native library is deflate-compressed inside the APK
  and extracted at install.

## Desktop build — experimental

`desktop/` is an **experimental**, independently versioned desktop
build (**0.3.1**, GPL-3.0-or-later) — not a five-platform product: a
broad-primitive text-DXF viewer with layers, snapping measurement,
PNG/OBJ/GLB export and Arabic RTL / English UI. Its explicit limits:

- **Electron 45.8.3**; packages are large (~90MB), and a lighter shell is future work.
- **DWG on Windows/Linux** uses the bundled `dwg2dxf`; **macOS is experimental**, has no bundled tool, and needs an external `dwg2dxf`.
- The Linux AppImage is tested in the build environment; Windows x64 and macOS x64/arm64 zips are cross-built and **not yet run on their own systems**, all unsigned (SmartScreen/Gatekeeper warnings expected).

Its tests pass against the original sample (`cd desktop && npm test`).
Details: `desktop/REPORT.md` and `desktop/README.md`.

## Remaining limits (cannot be proven here)

- **Hamza has not tested 0.9.0 on his phone yet**: no real-device
  screenshot and no on-phone frame/memory measurement; his on-device
  verdict is final.
- **No real 217MB file has been opened yet**; large-file numbers are
  synthetic, on the host JVM (`PERF-0.9.0.md`, with its limits).
- Announced truncation caps remain (500k DXF entities / 700k DWG
  expansion), DWG is arm64-v8a only, and the APK is debug-signed.
- The worthiness gate, honestly scored: `GATE-0.9.0.md`.

## Building (standalone, from scratch)

```bash
bash tools/setup-tools.sh     # JDK17 + Android SDK 35 + kotlinc + JUnit -> .tools/
bash android/build-manual.sh  # 17 unit-test classes + 20-language check + APK in dist/
cd desktop && npm test        # experimental desktop tests
```

No Gradle and no dependence on folders outside the project; if you
already have the tools, set `MIMAR_TOOLS` or
`JAVA_HOME`/`ANDROID_SDK_ROOT`/`KOTLINC_HOME`. `libmimar_dwg.so`
ships prebuilt; rebuild it with `bash tools/setup-tools.sh --ndk`
then `bash android/app/src/main/cpp/build-native.sh`. CI:
`.github/workflows/ci.yml`; contributing: `CONTRIBUTING.md`;
changelog: `CHANGELOG.md`; historical stage reports:
`docs/history/`. This release's reports: `PERF-0.9.0.md`
(performance), `LANG-SAMPLE-0.9.0.md` (language and sample),
`desktop/REPORT.md` (desktop). Formats and their gates: `FORMATS.md`.

## الشفرات المصدرية لجميع النسخ

| النسخة | الشفرة |
|---|---|
| أندرويد واللوحي | `android/` في هذا المستودع |
| سطح المكتب (ويندوز/لينكس/ماك) | `desktop/` في هذا المستودع |
| نواة Rust | https://github.com/owlsfiles-ai/mimar-rust |
| نواة Blood | https://github.com/owlsfiles-ai/mimar-blood |

كلها GPL-3.0-or-later؛ مفاتيح التوقيع ليست في المستودعات، وكل من يبني يوقّع بمفتاحه.
