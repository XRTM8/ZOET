# Keep JNI bridge
-keep class com.otium.zoet.core.RustBridge { *; }
-keep class com.krmzi.app.RustApi { *; }

# Kotlinx Serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** { *** Companion; }
-keepclasseswithmembers class kotlinx.serialization.json.** { kotlinx.serialization.KSerializer serializer(...); }
-keep,includedescriptorclasses class com.otium.zoet.**$$serializer { *; }
-keepclassmembers class com.otium.zoet.** { *** Companion; }
-keepclasseswithmembers class com.otium.zoet.** { kotlinx.serialization.KSerializer serializer(...); }
