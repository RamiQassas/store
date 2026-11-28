# تطبيق رقميات للأندرويد الأصلي | Raqamiyat Native Android App (`v4.0.0`)

تطبيق **رقميات | Raqamiyat** (`com.raqamiyat.app`) مبني كتطبيق أندرويد أصلي متكامل (**100% Mobile Native**) باستخدام **Kotlin + Jetpack Compose (Material 3)** ومعمارية **MVVM + Repository + StateFlow**، ومرتبط مباشرة بالخادم الرسمي `https://raqamiyatapp.com`.

---

## 1. هيكلة المشروع المعمارية (`android/`)

```text
android/
├── build.gradle                         # AGP 8.2.2 + Kotlin 1.9.22
├── settings.gradle
└── app/
    ├── build.gradle                     # Jetpack Compose Material 3, Coil, Security-Crypto, CameraX
    ├── release.keystore                 # مفتاح توقيع الإصدارات
    └── src/main/
        ├── AndroidManifest.xml          # الصلاحيات، App Links المحددة، Deep Links، وخدمة الإشعارات
        └── java/com/raqamiyat/app/
            ├── MainActivity.kt          # النشاط الرئيسي، التنقل السفلي، الروابط العميقة، وفتح شام كاش
            ├── NativeCameraStudioActivity.java # استوديو تصوير المنتجات وعزل الخلفية للإدارة
            ├── AppNotificationSync.java # قناة ومزامنة إشعارات أندرويد الفورية
            ├── AppNotificationJobService.java
            ├── security/
            │   └── SecureSessionStorage.kt     # تخزين الجلسة والتفضيلات بتشفير AES256-GCM
            ├── model/
            │   └── ComposeModels.kt            # نماذج البيانات ومُنسق العملات (USD / SYP)
            ├── data/
            │   └── RaqamiyatApiService.kt      # عميل HTTPS الرسمي مع مفاتيح Idempotency-Key
            ├── viewmodel/
            │   └── RaqamiyatViewModel.kt       # إدارة الحالة الموحدة (StateFlow) وكافة العمليات
            └── ui/
                ├── theme/Theme.kt              # الهوية البصرية الفاخرة ودعم RTL الكامل
                ├── components/RaqamiyatComponents.kt # بطاقات المنتجات، البوابات، وShimmer Skeletons
                └── screens/
                    ├── OnboardingScreen.kt          # شاشة الترحيب التفاعلية للتثبيت والاستخدام الأول
                    ├── CatalogScreens.kt            # الرئيسية، الأقسام، البحث والفرز، وتفاصيل المنتج
                    ├── CartAndWalletScreens.kt      # السلة، كوبونات الخصم، المحفظة، ونافذة MTN OTP
                    └── OrdersAndAccountScreens.kt   # الطلبات، تفاصيل الطلب، الحساب، المصادقة، والسياسات
```

---

## 2. تعليمات البناء والتشغيل المحلي (Build Instructions)

### المتطلبات:
- **JDK 17** (Temurin أو Android Studio JBR 17)
- **Android SDK 34** (`compileSdk 34`, `minSdk 24`, `targetSdk 34`)
- **Gradle 8.2+** (أو فتح مجلد `android/` مباشرة في **Android Studio Iguana / Jellyfish / Koala+**)

### أوامر التوليد من الطرفية:
```bash
cd android

# 1. توليد ملف APK الموقع والجاهز للتثبيت المباشر:
gradle assembleRelease --stacktrace
# المسار الناتج:
# android/app/build/outputs/apk/release/app-release.apk

# 2. توليد حزمة AAB الجاهزة للرفع على متجر Google Play Console:
gradle bundleRelease --stacktrace
# المسار الناتج:
# android/app/build/outputs/bundle/release/app-release.aab

# 3. توليد نسخة Debug للاختبار السريع:
gradle assembleDebug --stacktrace
```

---

## 3. توثيق نقاط الاتصال الخلفية (Backend REST APIs)

يعتمد التطبيق حصرياً على واجهات الموقع الرسمي `https://raqamiyatapp.com` (في `apps/site/views.py` و`apps/site/views_app_api.py`):

| المسار | الطريقة | الوظيفة |
|---|---|---|
| `/api/app/home/` | `GET` | تغذية الصفحة الرئيسية (البنرات، الأقسام، المميزة، العروض، الأكثر مبيعاً، الرقمية، الأحدث، سعر الصرف، البوابات) |
| `/api/app/auth/login/` | `POST` | تسجيل الدخول الأصلي وإصدار `app_auth_token` |
| `/api/app/auth/register/` | `POST` | إنشاء حساب جديد وإرسال رمز تحقق البريد (OTP) |
| `/api/app/auth/verify-otp/` | `POST` | تأكيد أو إعادة إرسال رمز التحقق عبر البريد |
| `/api/app/auth/forgot-password/` | `POST` | إرسال رابط استعادة كلمة المرور للبريد المسجل |
| `/api/app/auth/logout/` | `POST` | إنهاء الجلسة وتسجيل الخروج الآمن |
| `/api/app/profile/` | `GET/POST` | عرض وتحديث بيانات الملف الشخصي وإحصائيات الطلبات |
| `/api/app/profile/change-password/` | `POST` | تغيير كلمة المرور بعد التحقق من الحالية |
| `/api/app/coupons/validate/` | `POST` | التحقق الفوري من صلاحية كوبون الخصم وحساب قيمة الخصم |
| `/api/app/orders/create/` | `POST` | إنشاء طلب فوري (منتج مباشر أو سلة متعددة) مع حماية `X-Idempotency-Key` |
| `/api/app/orders/` | `GET` | قائمة طلبات المستخدم وحالاتها |
| `/api/app/orders/<uuid>/` | `GET` | تفاصيل الطلب الكاملة، خزنة الأكواد الرقمية، وسجل التتبع |
| `/api/app/orders/<uuid>/action/` | `POST` | مزامنة حالة الطلب (`sync`)، إلغاء الطلب غير المدفوع (`cancel`)، أو تقديم طلب استرداد (`request_refund`) |
| `/api/app/wallet/` | `GET` | رصيد المحفظة (USD/SYP)، بوابات الدفع مع الشعارات وحالات القفل، وآخر الإيداعات |
| `/api/app/payments/deposit/` | `POST` | بدء إيداع إلكتروني أو يدوي مع حماية `X-Idempotency-Key` |
| `/api/app/payments/deposit/<uuid>/status/` | `GET` | التحقق الفوري من حالة عملية شام كاش عند العودة للتطبيق |
| `/api/app/payments/mtn/initiate/` & `confirm/` | `POST` | الدفع المباشر عبر كاش موبايل (MTN) برمز SMS OTP من داخل التطبيق |
| `/api/app/wallet/redeem-card/` | `POST` | شحن الرصيد عبر بطاقات رقميات مسبقة الدفع |
| `/api/app/notifications/` & `mark-read/` | `GET/POST` | جلب الإشعارات وتعليمها كمقروءة |
| `/api/app/legal/` | `GET` | سياسة الخصوصية، الشروط والأحكام، سياسة الاسترجاع، وبيانات التواصل |

---

## 4. الميزات المنفذة بالكامل مقابل ما يحتاج بيانات خارجية اختيارية

### منجز ويعمل بالكامل 100%:
- شاشة ترحيب تفاعلية للتثبيت والاستخدام الأول (`OnboardingScreen`).
- واجهات أصلية بالكامل (Jetpack Compose Material 3 + RTL + الوضع الداكن الفاخر).
- الصفحة الرئيسية، الأقسام، البحث، الفلاتر، الفرز، والمفضلة المحفوظة.
- سلة المشتريات وكوبونات الخصم المتصلة بالخادم.
- جميع بوابات الدفع المعتمدة (محفظة رقميات، شام كاش عبر تطبيق ShamCash الأصلي، كاش موبايل MTN عبر SMS OTP داخلي، بيميرا، الإيداعات اليدوية، وكروت الشحن).
- إدارة الحساب الكاملة، خزنة الأكواد الرقمية، تفاصيل الطلبات، وطلب استرداد الأموال.
- إشعارات أندرويد الفورية عبر `AppNotificationJobService` + تخزين مشفر `EncryptedSharedPreferences`.
- توليد ملف `APK` وحزمة `AAB` موقعة وجاهزة للنشر.

### يتطلب حسابات خارجية اختيارية عند الرغبة مستقبلاً:
1. **حساب مطور Google Play Console**: لرفع ملف `Raqamiyat-Release.aab` ونشره رسمياً على متجر Play (الحزمة جاهزة وموقعة بالكامل).
2. **ملف Firebase (`google-services.json`) اختياري**: في حال الرغبة مستقبلاً بإضافة إشعارات FCM السحابية إلى جانب نظام `JobScheduler` الفوري المدمج حالياً في التطبيق.
