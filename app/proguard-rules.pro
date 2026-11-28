# Add project specific ProGuard rules here.

# kotlinx.serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** { *** Companion; }
-keepclasseswithmembers class kotlinx.serialization.json.** { kotlinx.serialization.KSerializer serializer(...); }
-keep,includedescriptorclasses class com.record.app.**$$serializer { *; }
-keepclassmembers class com.record.app.** {
    *** Companion;
}
-keepclasseswithmembers class com.record.app.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# CameraX
-keep class androidx.camera.** { *; }
-dontwarn androidx.camera.**

# Coil
-dontwarn coil.**

# Kotlin
-keep class kotlin.Metadata { *; }
-keepclassmembers class ** {
    @kotlin.jvm.JvmStatic *;
}

# Jetpack Compose
-keep class androidx.compose.** { *; }
-dontwarn androidx.compose.**
