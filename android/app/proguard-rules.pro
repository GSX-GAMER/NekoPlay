# Keep UniFFI generated JNA bindings and native symbols
-keep class uniffi.nekoplay_core.** { *; }
-keep class com.sun.jna.** { *; }
-keepclassmembers class * extends com.sun.jna.** { public *; }
-dontwarn com.sun.jna.**
-dontwarn java.awt.**

# Keep Kotlinx Serialization generated serializers & domain models
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.nekoplay.app.domain.**$$serializer { *; }
-keepclassmembers class com.nekoplay.app.domain.** {
    *** Companion;
}
-keepclasseswithmembers class com.nekoplay.app.domain.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Keep Media3 & WebView JS bridge
-keepclassmembers class com.nekoplay.app.auth.** {
    @android.webkit.JavascriptInterface <methods>;
}
-dontwarn androidx.media3.**
