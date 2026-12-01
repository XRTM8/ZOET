# ProGuard / R8 rules for ZOET (com.krmzi.app)
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod

# Keep JNI native bridge and methods called from Rust
-keep class com.krmzi.app.RustApi {
    native <methods>;
    public <methods>;
}
-keep class com.krmzi.app.RustApi$* { *; }

# Keep WebView JavaScript bridge methods
-keepclassmembers class com.krmzi.app.MainActivity$KrmziBridge {
    @android.webkit.JavascriptInterface <methods>;
}
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}

-dontwarn okhttp3.**
-dontwarn okio.**
