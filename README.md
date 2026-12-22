# ZOET

مستودع **النواة المشتركة (`rust/otium-core`)** وتطبيق **Android TV (`android/`)** لمنصة ZOET.

## المستودعات المنفصلة في المنظومة
- **`ZOET` (هذا المستودع):** محرك Rust/JNI (`otium-core`) + تطبيق التلفاز `com.krmzi.app` (Kotlin + Compose + ExoPlayer).
- **`ZOETX`:** تطبيق الهاتف والتابلت (`com.otium.zoet` — Kotlin + Compose + ExoPlayer + Room + Downloads).
- **`ZOET-Web`:** تطبيق الويب والـ PWA المبني بـ Rust WebAssembly (`rust/otium-ui`).

## أبرز ميزات محرك `otium-core`
- جلب مباشر من سينمانا مع حماية صارمة من SSRF/DNS Rebinding وقائمة سماح لنطاق `*.shabakaty.com`.
- Singleflight + كاش ذكي مع إعادة محاولة (`Exponential Backoff`) و `stale-if-error` للكتالوج والبحث والأعمال المشابهة (دون المساس بروابط التشغيل الموقّتة).
- مسار `/api/similar?url=cinemana:<id>` مربوط بمسار سينمانا الحي `relatedVideos/id/<id>`.
- إزالة الروابط المكررة وترتيب الجودات من الأعلى للأدنى وترتيب الترجمة العربية أولاً.
- إعادة كتابة قوائم HLS عبر الوكيل المحلي.

## البناء والتحقق

### 1. اختبارات وتحليل نواة Rust
```powershell
cargo test --manifest-path rust/otium-core/Cargo.toml --locked
cargo clippy --manifest-path rust/otium-core/Cargo.toml --locked --all-targets -- -D warnings
```

### 2. بناء مكتبات JNI لـ Android
```powershell
.\scripts\build-rust-android.ps1
```
*(يتطلب Android NDK والأهداف الأربعة: `aarch64-linux-android`، `armv7-linux-androideabi`، `i686-linux-android`، `x86_64-linux-android`.)*

### 3. بناء Android TV Release
```powershell
gradle -p android assembleRelease
```
راجع [SIGNING.md](SIGNING.md) لتفاصيل التوقيع المحلي الثابت، و [HANDOFF.md](HANDOFF.md) لحالة العمل الحالية. لا ترفع مفاتيح التوقيع أو `ep.json` أو `home.json` إلى GitHub.

## حدود معروفة
- الاعتماد الحالي على مصدر سينمانا (`cinemana.shabakaty.com`)؛ توفر المحتوى مرتبط بمزوّد الإنترنت.
- تم التحقق من `relatedVideos/id/<id>` حيّاً، بينما اختبارات الجهاز الفعلي (Android TV/Phone) تحتاج تشغيل التطبيق على عتاد حقيقي.
