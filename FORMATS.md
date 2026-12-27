# مِعمار Mi'mar CAD — الصيغ المدعومة وبواباتها (0.9.0)

الاسم المعتمد: **«مِعمار» Mi'mar CAD**. لا صيغة تُعلن مدعومة قبل بوابة
قبولها، وكل ما لا يُرسم أو يُقتطع يُعدّ ويُعرض في سجل فقد بلغة
الواجهة — لا فقد صامت. هذه الوثيقة تصف 0.9.0 كما هي؛ تقارير المراحل
السابقة في `docs/history/`.

## المعمارية

واجهة قارئ واحدة لكل صيغة: كشف بالمحتوى لا الامتداد وحده، تحليل
معزول (عملية `:dwg` للـDWG، خيوط خلفية لغيره) بحد حجم وذاكرة ووقت،
نموذج كيانات موحّد، لقطات تقدمية أثناء الفتح، سجل فقد مرئي لكل ملف،
وعيّنة قبول لكل صيغة قبل إعلانها.

## جدول الصيغ في 0.9.0

| الصيغة | الحالة في 0.9.0 | المحرك والحدود |
|---|---|---|
| DXF نصي | **مدعومة** | محلل أصلي تدفقي سطرًا بسطر؛ حد ملف 1GiB، سقف 500 ألف كيان و4 ملايين نقطة باقتطاع معلن وسجل فقد؛ أول لقطة بعد 20 ألف كيان؛ طبقات/كتل متداخلة/تهشير/أبعاد/نصوص عربية/فضاء ورق |
| DWG | **مدعومة** (arm64-v8a فقط) | GNU LibreDWG 0.15 مضمّنًا (`libmimar_dwg.so`) في عملية معزولة `:dwg` بمهلة تتناسب مع الحجم وحراسة ذاكرة؛ حد فتح عام 3GiB ببثّ لملف مؤقت؛ فك نموذج بمرورين ولقطات كل 50 ألف كيان؛ سقف توسّع 700 ألف؛ تحذيرات التحويل والفقد معدودة ومعروضة |
| OBJ / STL (نصي) / GLB | **مدعومة** | محللات أصلية؛ تُقرأ في الذاكرة فحدّها 128MiB؛ عرض أيزومتري، وبثق دلالي بالطبقات وتصدير GLB/OBJ من الرسومات |
| DXF ثنائي / STL ثنائي | غير مدعومة | رسالة صريحة عند الكشف، لا فتح مشوّه |
| DGN | مخططة | دراسة libopencad/بدائل؛ بوابتها عيّنة V7/V8 |
| STEP | مخططة 3D | Open CASCADE (LGPL) أو محلل جزئي؛ بوابتها عيّنة AP214/AP242 |
| IFC | مخططة BIM | دراسة IfcOpenShell؛ بوابتها عيّنة IFC4 |
| PDF/SVG | تصدير فقط | التصدير DXF/SVG/PNG/PDF/CSV/GLB/OBJ؛ لا استيراد PDF/SVG بعد |

## حدود صريحة باقية

- لا برهان على هاتف حقيقي ولا ملف حقيقي بحجم 217MB بعد؛ أرقام
  الأداء وحدودها في `PERF-0.9.0.md`.
- DWG على arm64-v8a فقط، وسقفا الاقتطاع (500 ألف DXF / 700 ألف
  توسّع DWG) باقيان حتى نموذج كيانات مسطّح — لكنهما معلنان في
  الواجهة وسجل الفقد، لا صامتان.
- نسخة الحاسوب (`desktop/`، تجريبية) أضيق: DXF نصي، وDWG عبر
  `dwg2dxf` خارجي إن وُجد على النظام؛ تفاصيلها في `desktop/REPORT.md`.

كل صيغة جديدة: عيّنة حقيقية، نسبة فتح وكيانات مقاسة، سجل فقد داخل
التطبيق، واختبار ملف خبيث/ضخم، قبل نقلها من «مخططة» إلى «مدعومة».

---

# Formats in 0.9.0 (English summary)

No format is announced as supported before its acceptance gate, and
anything not drawn or truncated is counted and shown in a loss report
in the UI language — never silent loss.

| Format | Status in 0.9.0 | Engine and limits |
|---|---|---|
| Text DXF | **Supported** | Native streaming parser; 1GiB file limit, 500k-entity / 4M-point caps with announced truncation and loss report; first snapshot after 20k entities |
| DWG | **Supported** (arm64-v8a only) | Bundled GNU LibreDWG 0.15 in an isolated `:dwg` process, size-proportional timeout and memory guard; 3GiB general open limit; 700k expansion cap; conversion warnings counted and shown |
| OBJ / ASCII STL / GLB | **Supported** | Native parsers, loaded into memory so capped at 128MiB; isometric view; semantic layer extrusion and GLB/OBJ export |
| Binary DXF / binary STL | Not supported | Explicit message on detection, no garbled open |
| DGN / STEP / IFC | Planned | Gate: real samples (V7/V8, AP214/AP242, IFC4) with measured open/entity ratios |
| PDF/SVG | Export only | Export DXF/SVG/PNG/PDF/CSV/GLB/OBJ; no PDF/SVG import yet |

Explicit remaining limits: no real-phone proof and no real 217MB file
yet (see `PERF-0.9.0.md`); DWG is arm64-v8a only; the truncation caps
remain until a flat entity model, but they are announced in the UI and
loss report, not silent. The experimental desktop build is narrower:
text DXF, and DWG only via an external `dwg2dxf` when present.
