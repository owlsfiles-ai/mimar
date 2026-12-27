# مِعمار 0.4.1 — إصلاح انهيار الإقلاع على MIUI

## السبب
في 0.4.0 كان `applyEdgeToEdge()` يُستدعى في `onCreate` قبل
`setContentView`، فيلمس `window.insetsController` بينما DecorView
الداخلي غير منشأ بعد على MIUI، فينهار التطبيق فورًا بـ
NullPointerException في `DecorView.getWindowInsetsController()`
(MainActivity.kt:250 من onCreate:60)، كما في تقرير هاتف حمزة.

## الإصلاح
- لا لمس لـDecorView أو InsetsController قبل `setContentView`.
- الاستدعاء بعد `setContentView(root)`، وداخليًا مؤجل إلى
  `decorView.post` بعد الالتصاق، مع `runCatching` وحماية
  `isFinishing/isDestroyed`: فشل مظهر الشريطين وحده لا يقتل الإقلاع.
- حدود الشاشة كما هي: حشوة WindowInsets على الجذر لشريطي الحالة
  والتنقل والنتوء والمفاتيح، و`requestApplyInsets` بعد التأجيل.
- اختبار انحدار جديد `StartupInsetsTest` يثبت الترتيب والتأجيل.

## أرقام
- اختبارات 86/86، 17 لغة × 218 مفتاحًا.
- APK: dist/mimar-0.4.1-debug.apk — 2,880,369 بايت، versionCode 6،
  sha256 44a3526f7fd4a56c38ca0a79538abaa7d158949f8181cab3de026011b8939b37،
  نفس شهادة توقيع 0.4.0 فيثبت فوقه.
- رُفع إلى مجلد «مِعمار» Drive؛ الرابط في رسالة التسليم.
- العينة المضمنة في هذا الإصدار ملف DWG ‏125,502 بايت اعتمده حمزة
  صراحة عينةً لهذا الإصدار (رابط Drive الذي أرسله 20:44)؛ اختُبر بمسار
  التطبيق مضيفيًا: نموذج 59,234 بايت، 1,297 كيانًا و14 طبقة، صفر تحذيرات.
- لم يُختبر على هاتف حمزة بعد؛ تجربته الحكم، وأول ما يُفحص: فتح
  التطبيق دون خروج، ثم العينة وملفه وحدود الشاشة.
