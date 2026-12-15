# Pocket Dev — R8 rules for release builds (minify + shrink enabled in build.gradle.kts).
# Keep debug line info so crash stack traces stay readable on low-end devices.
-keepattributes SourceFile,LineNumberTable,Signature,InnerClasses,EnclosingMethod

# kotlinx.serialization: @Serializable models in the anime engine are (de)serialized by name.
-keep,includedescriptorclasses class com.pocket.dev.runtime.anime.** { *; }
-if class * extends kotlinx.serialization.Serializer
-keepclassmembers class <1> {
    public static kotlinx.serialization.KSerializer serializer(...);
}
-keepclasseswithmembers class kotlinx.serialization.json.Json {
    kotlinx.serialization.KSerializer serializer(...);
}
-dontwarn kotlinx.serialization.**

# Enums are looked up by name (provider kinds, agent kinds, dev stacks persisted as strings).
-keepclassmembers enum * {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# SnakeYAML builds objects reflectively from YAML configs.
-keep class org.yaml.snakeyaml.** { *; }
-dontwarn org.yaml.snakeyaml.**

# Native libraries: zstd-jni and the PRoot loader resolve natives by class/method name.
-keepclasseswithmembernames class * {
    native <methods>;
}
-keep class com.github.luben.zstd.** { *; }

# Media3 ships consumer rules; silence optional classes referenced only by other variants.
-dontwarn com.google.android.exoplayer2.**
-dontwarn androidx.media3.**
-dontwarn org.chromium.**
-dontwarn com.google.errorprone.**
-dontwarn com.google.j2objc.**
-dontwarn org.jetbrains.annotations.**

# AndroidX/Compose runtime keeps (mostly covered by AAR consumer rules; belt & braces).
-dontwarn androidx.lifecycle.**
-dontwarn org.jetbrains.kotlinx.coroutines.**
-keep class androidx.compose.runtime.** { *; }
