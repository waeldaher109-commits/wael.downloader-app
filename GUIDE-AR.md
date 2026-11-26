# دليل التعديل والصيانة — Wael Downloader 3.11

كل ما تحتاجه لتعديل التطبيق بنفسك، بدون أن تلمس أي شيء آخر.

---

## 1) بنية المشروع (أين تجد كل شيء)

```
app/
  build.gradle.kts                  ← الإصدار، رابط التحديث، مفتاح التوقيع، المكتبات
  wael-debug.jks                    ← مفتاح التوقيع (لا تحذفه ولا تغيّره)
  src/main/AndroidManifest.xml      ← الصلاحيات والخدمة
  src/main/res/values/strings.xml   ← نصوص الإنجليزية
  src/main/res/values-ar/strings.xml← نصوص العربية
  src/main/java/wael/downloader/
    data/Models.kt          ← قوائم الجودة وقوائم لغات الترجمة
    data/RequestBuilder.kt  ← أوامر yt-dlp (الجودة، الصوت، جلب الترجمة)
    data/FfmpegBin.kt       ← تشغيل ffmpeg/ffprobe من مكتبات التطبيق
    data/YtDlp.kt           ← تشغيل yt-dlp المباشر
    service/DownloadService.kt ← قائمة التحميل، المحاولات، دمج الترجمة
    ui/…                    ← الشاشات (الرئيسية، التحميلات، المكتبة، الإعدادات)
README.md                   ← وصف المشروع
GUIDE-AR.md                 ← هذا الملف
```

---

## 2) كيف تبني نسخة جديدة (Windows / Linux / macOS)

المتطلبات: **JDK 17** و **Android SDK** (Platform 35 + Build-Tools 35).

```bash
# لينكس / ماك
export JAVA_HOME=/path/to/jdk-17
export ANDROID_HOME=/path/to/android-sdk
./gradlew :app:assembleDebug
```

```bat
:: ويندوز (PowerShell أو CMD)
set JAVA_HOME=C:\path\to\jdk-17
set ANDROID_HOME=C:\path\to\android-sdk
gradlew.bat :app:assembleDebug
```

الملف الناتج:

```
app/build/outputs/apk/debug/app-debug.apk
```

أو افتح المجلد في **Android Studio** واضغط Run.

> لا تحتاج أي حساب أو خدمة خارجية. كل شيء محلي.

---

## 3) كيف تغيّر رقم الإصدار (إلزامي لكل نسخة جديدة)

افتح `app/build.gradle.kts` وعدّل:

```kotlin
versionCode = 16       // يجب أن يزيد 1 في كل نسخة (17، 18، …)
versionName = "3.11"   // الاسم الذي يظهر للمستخدم
```

بدون زيادة `versionCode` لن يُثبَّت التحديث فوق النسخة القديمة.

---

## 4) كيف توقّع النسخة لتُثبَّت فوق القديمة

التوقيع الحالي في `app/build.gradle.kts`:

```kotlin
create("wael") {
    storeFile = file("wael-debug.jks")
    storePassword = "android"
    keyAlias = "androiddebugkey"
    keyPassword = "android"
}
```

**قاعدة ذهبية:** استخدم نفس ملف `wael-debug.jks` ونفس كلمات المرور في كل نسخة.
إن غيّرته، سيرفض أندرويد التثبيت فوق النسخة القديمة (سيطلب إزالة التطبيق أولًا).

للتحقق من بصمة التوقيع لأي APK:

```bash
apksigner verify --print-certs app-debug.apk
```

بصمة 3.11: `03439a78c256e3f6eacacdc36210629a5f7625391d099f6cbbbd53e6b703a1c6`

---

## 5) كيف تغيّر خيارات الجودة على الشاشة

افتح `data/Models.kt`:

```kotlin
val VideoQualities: List<Pair<Int, String>> = listOf(
    0 to "الأفضل",
    2160 to "2160p · 4K",
    ...
)
```

- الرقم هو أقصى ارتفاع بالبكسل (0 = الأفضل المتاح).
- لإضافة 4320 (8K): أضف `4320 to "4320p · 8K"` في أعلى القائمة.

### كيف يعمل اختيار الجودة فعليًا

في `data/RequestBuilder.kt` داخل `buildVideo`:

```kotlin
val selector = if (height > 0) {
    "bv*[height<=$height]+ba[acodec^=mp4a]/bv*[height<=$height]+ba/b[height<=$height]/b"
} else {
    "bv*+ba[acodec^=mp4a]/bv*+ba/b"
}
cmd.addOption("-f", selector)
cmd.addOption("-S", "res,vcodec:h264,vcodec:vp9,fps")
```

- الدقة **أولًا** في المحدد (`height<=…`) حتى لا يُختار 1080p بدل 2160p.
- `-S res` يختار أعلى دقة مسموحة، ثم يفضّل H.264 ثم VP9.
- لا تضف شرط `[vcodec^=avc1]` قبل الدقة: H.264 على يوتيوب لا يتجاوز 1080، وهذا بالضبط ما كان يُثبّت الجودة على 1080 سابقًا.

---

## 6) كيف تعمل الترجمة (المسار الجديد في 3.11)

الترجمة **لم تعد داخل أمر التحميل**. صارت خطوة مستقلة بعد نجاح الفيديو:

1. `DownloadService.attachSubtitles` تُستدعى بعد اكتمال الفيديو.
2. `RequestBuilder.subtitleRequest` تجلب ملف الترجمة فقط (`--skip-download --write-subs --write-auto-subs`).
3. `FfmpegBin.exec` تدمج الملف داخل الفيديو (`mov_text` لـ MP4، `srt` لـ MKV).
4. `FfmpegBin.probe` (ffprobe) تتحقق فعليًا من وجود مسار ترجمة داخل الملف الناتج.
5. أي فشل في أي خطوة ⇒ يُحفظ الفيديو كاملًا وبدون ترجمة + رسالة واضحة. **لا يفشل التحميل أبدًا بسبب الترجمة.**

### إضافة لغة ترجمة جديدة

افتح `data/Models.kt` وأضف سطرًا في `SubtitleLanguages`:

```kotlin
SubtitleLang("sv", "السويدية", "Swedish"),
```

الرمز هو رمز اللغة عند يوتيوب (`ar`, `en`, `zh-Hans` …).
وإن أردت الاسم العربي للغة جديدة، أضف ترجمتها في `data/DownloadService.kt` دالة `iso639Two` (رمز ISO 639-2، مثل `swe` للسويدية) ليظهر وسم اللغة داخل الملف.

### كيف تُطابَق اللغات

```kotlin
fun subtitlePattern(lang: String): String =
    listOf(lang, "${lang}-.*", "${lang}_.*", ".*-${lang}", ".*_${lang}").joinToString(",")
```

yt-dlp يطابق الأنماط بـ `fullmatch` (مؤكَّد من كوده)، فالنمط أعلاه يجلب:
`ar` و `ar-orig` و `en-ar` (الترجمة التلقائية المترجمة). لا تستخدم نمطًا مثل `*-ar` (غير صالح ويُفشل الطلب).

---

## 7) كيف تعمل أدوات ffmpeg (لا تعطّلها)

- تُنفَّذ من `nativeLibraryDir/libffmpeg.so` فقط، لأن أندرويد 10+ يمنع تنفيذ أي ملف من مجلد بيانات التطبيق.
- `libffmpeg.zip.so` داخل الـAPK هو حزمة المكتبات المشتركة؛ **لا تحذفه**.
- `FfmpegBin.repairLinks` يستبدل الروابط الرمزية التالفة (التي وصلت كنص) بملفات حقيقية.
- لتشخيص أي مشكلة: الإعدادات ← «أدوات ffmpeg» ← «فحص» يعرض نسخة ffmpeg أو سبب الفشل.

---

## 8) كيف تغيّر نصوص التطبيق

- العربية: `app/src/main/res/values-ar/strings.xml`
- الإنجليزية: `app/src/main/res/values/strings.xml`

أضف نفس المفتاح في الملفين. استخدم `%1$s` / `%1$d` للمتغيّرات.

رسائل الترجمة الحالية:

| المفتاح | المعنى |
|---|---|
| `subtitle_skipped` | ffmpeg غير جاهز ⇒ الفيديو يُنزَّل بدون ترجمة |
| `subtitle_not_found` | لا توجد ترجمة بهذه اللغة لهذا الفيديو |
| `subtitle_failed_video_saved` | تعذّر الدمج ⇒ حُفظ الفيديو كاملًا بدونه |
| `subtitle_added` | تم دمج الترجمة |

---

## 9) كيف تغيّر قائمة المحاولات (عند حجب يوتيوب)

في `data/RequestBuilder.kt`:

- `YOUTUBE_VIDEO`: ترتيب عملاء يوتيوب لمحاولات الفيديو (الأسرع أولًا).
- `YOUTUBE_AUDIO`: محاولات الصوت.
- `SUBTITLE_CLIENTS`: عملاء جلب الترجمة.

عند فشل عميل يوتيوب ينتقل التطبيق للعميل التالي تلقائيًا. إن تكرر خطأ `Sign in to confirm you're not a bot` فحدّث المحرك من الإعدادات.

---

## 10) كيف تفعّل التحديث التلقائي داخل التطبيق

1. ارفع `WaelDownloader-3.11.apk` على GitHub Releases (أو أي رابط مباشر).
2. عدّل `release/update.json`:

```json
{
  "versionCode": 16,
  "versionName": "3.11",
  "url": "https://github.com/USERNAME/REPO/releases/download/v3.11/WaelDownloader-3.11.apk",
  "notes": "ملاحظات الإصدار"
}
```

3. ارفع الملف على GitHub (raw أو في المستودع).
4. في `app/build.gradle.kts` عدّل:

```kotlin
buildConfigField(
    "String",
    "UPDATE_URL",
    "\"https://raw.githubusercontent.com/USERNAME/REPO/main/update.json\""
)
```

5. ابنِ نسخة جديدة. التطبيق سيقارن `versionCode` ويعرض التحديث.

---

## 11) اختبار سريع قبل النشر (5 دقائق)

1. ثبّت الـAPK فوق النسخة القديمة (بدون إزالة) ⇒ يجب أن يُثبَّت.
2. الإعدادات ← «أدوات ffmpeg» ← «فحص» ⇒ يجب أن تظهر «جاهزة · ffmpeg version …».
3. نزّل فيديو 4K بجودة 2160p ثم نفس الفيديو بـ1080p ⇒ يجب أن يختلف الحجم بوضوح.
4. نزّل فيديو مع ترجمة عربية ⇒ رسالة «تم دمج الترجمة داخل الفيديو»، والتشغيل من مشغّل يدعم الترجمة.
5. نزّل فيديو بلغة ترجمة غير متوفرة ⇒ يكتمل الفيديو مع رسالة «لا توجد ترجمة…».

---

## 12) أخطاء شائعة وحلولها

| المشكلة | السبب | الحل |
|---|---|---|
| «التطبيق لم يُثبَّت» | توقيع مختلف أو `versionCode` غير أكبر | استخدم `wael-debug.jks` نفسه وزد `versionCode` |
| ffmpeg «غير جاهز» | مكتبات مشتركة تالفة | أعد تثبيت التطبيق (يفكّ المكتبات من جديد) |
| الجودة لا تتغير | تعديل المحدد وإضافة شرط ترميز قبل الدقة | أبقِ `height<=…` أولًا و`-S res` |
| «Wrong regex for subtitlelangs» | نمط لغة غير صالح مثل `*-ar` | استخدم `subtitlePattern()` كما هي |
| الترجمة لا تُضاف | الفيديو من موقع لا يوفّر ترجمة لهذه اللغة | جرّب لغة أخرى؛ الرسالة توضّح ذلك |

---

## 13) ما الذي تغيّر في 3.11؟

- الترجمة صارت خطوة مستقلة بعد اكتمال الفيديو، فلا تُفشل التحميل ولا تُعلّم ffmpeg معطوبًا.
- جلب الترجمة بـ3 عملاء مع إعادة محاولة، ويشمل الترجمة التلقائية المترجمة (`en-ar`).
- تحقق فعلي بـ`ffprobe` من أن الترجمة دخلت الملف قبل اعتباره ناجحًا.
- إصلاح اختيار الملف الناتج: لم يعد يختار ملف صيغة وسيطة (`id.f137.mp4`) أو ملفًا بلا صوت بعد فشل دمج.
- عند فشل ffmpeg أثناء الدمج يتحوّل التطبيق تلقائيًا إلى خطة بملف واحد كامل بدل تسليم ملف ناقص.
- رسائل واضحة لكل حالة: لا ترجمة متاحة / تعذّر الدمج / تم الدمج.
