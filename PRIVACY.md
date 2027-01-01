# Mi'mar CAD — Privacy Policy / سياسة الخصوصية

Last updated: 2027-01-01 · Applies to the Android app `com.owl.mimar`
(version 0.16.0). The desktop build is a separate program; its AI summary
can include more drawing context, as described in its own documentation.

آخر تحديث: 2027-01-01 · تسري على تطبيق أندرويد `com.owl.mimar`
(الإصدار 0.16.0). نسخة الحاسوب برنامج منفصل وملخص ذكائها قد يشمل
سياقًا أوسع من المخطط كما في توثيقها.

## What the app does not do / ما لا يفعله التطبيق

- No accounts, no ads, no analytics, no tracking, no crash reporting SDKs.
  لا حسابات ولا إعلانات ولا تحليلات ولا تتبّع ولا أدوات تقارير أعطال.
- Your drawings, marks and settings stay on your device. Files you open
  are read locally; exports go only where you save/share them.
  مخططاتك وعلاماتك وإعداداتك تبقى على جهازك؛ الملفات تُقرأ محليًا
  والتصدير إلى حيث تحفظ/تشارك أنت فقط.
- Android backup and device transfer exclude the app's preferences,
  files and databases, so no secret material leaves in a backup.
  النسخ الاحتياطي ونقل الجهاز يستبعدان تفضيلات التطبيق وملفاته
  وقواعده، فلا مادة سرية تغادر في نسخة احتياطية.

## Optional AI assistant (your key, your provider) / مساعد الذكاء الاصطناعي الاختياري

The app has an optional AI assistant. It is off until you configure a
provider and press Send. Before the first send to each provider host,
the app shows a prominent disclosure and asks for your consent; you can
revoke that consent in the AI dialog at any time.

للتطبيق مساعد ذكاء اصطناعي اختياري، مطفأ حتى تهيّئ مزوّدًا وتضغط
«إرسال». قبل أول إرسال لكل مضيف مزوّد يعرض التطبيق إفصاحًا بارزًا
ويطلب موافقتك، ويمكنك إلغاءها من حوار الذكاء في أي وقت.

When you send, the app transmits **only**:

- your question text;
- the entity count and layer names of the currently open drawing;
- your API key, as the authentication header the provider requires.

عند الإرسال ينقل التطبيق **فقط**: نص سؤالك، وعدد كيانات المخطط
المفتوح وأسماء طبقاته، ومفتاح API الخاص بك في ترويسة المصادقة التي
يطلبها المزوّد.

The drawing file and its geometry are **not** sent. What the provider
does with what it receives is governed by that provider's privacy
policy (e.g. OpenAI, Anthropic, Google, DeepSeek, Groq, OpenRouter,
Mistral, xAI, or any custom endpoint you enter). Mi'mar has no server
and receives nothing.

ملف المخطط وهندسته **لا يُرسلان**. ما يفعله المزوّد بما يصله تحكمه
سياسة خصوصيته هو. لا خادم لمِعمار ولا يصله شيء.

Your API key is stored encrypted with AES-256-GCM under a key in the
Android Keystore that never leaves the device; it is excluded from
backup and device transfer. Cleartext http is disabled globally; the
only http endpoints allowed are loopback (a local model on the device
itself, e.g. Ollama/LM Studio on localhost). A LAN server must use
https.

مفتاح API يُحفظ مشفّرًا AES-256-GCM بمفتاح في Android Keystore لا
يغادر الجهاز، ومستبعد من النسخ الاحتياطي ونقل الجهاز. http الصريح
مطفأ عالميًا؛ الاستثناء الوحيد loopback ومضيف المحاكي
(localhost/127.0.0.1/10.0.2.2) لنموذج محلي، وخادم الشبكة المحلية يحتاج https.

AI output can be wrong. Drawing actions proposed by a model are shown
for your review and applied only after you confirm. A "Report AI
output" button lets you share a report about an output through an app
you choose; Mi'mar has no reporting server.

مخرجات الذكاء قد تخطئ. إجراءات الرسم المقترحة تُعرض لمراجعتك ولا
تُطبَّق إلا بتأكيدك. زر «الإبلاغ عن مخرجات الذكاء الاصطناعي» يتيح
مشاركة إبلاغ عبر تطبيق تختاره أنت؛ لا خادم إبلاغ لمِعمار.

## Permissions / الأذونات

- `INTERNET` — only for the optional AI assistant described above.
  للمساعد الاختياري أعلاه فقط.
- No storage, location, contacts, camera or microphone permissions;
  files are opened through the system file picker.
  لا أذونات تخزين أو موقع أو جهات أو كاميرا أو ميكروفون؛ الملفات
  تُفتح بمنتقي ملفات النظام.

## Children / الأطفال

The app is a professional CAD tool, not directed at children.
التطبيق أداة CAD مهنية وليس موجّهًا للأطفال.

## Contact / التواصل

Contact: hamzaadsyi@gmail.com
Source code and issue tracker: https://github.com/owlsfiles-ai/mimar
التواصل: hamzaadsyi@gmail.com · المصدر ومتتبّع المشكلات في الرابط أعلاه.
Web copy: https://owlsfiles-ai.github.io/mimar/privacy.html

## License / الرخصة

GPL-3.0-or-later. Bundles GNU LibreDWG 0.15 (GPL-3.0-or-later).
See `LICENSE` and `NOTICE.md`.
