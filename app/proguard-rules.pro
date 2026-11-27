# FluxPlayer ProGuard/R8 rules
# libmpv JNI bridge: keep every class/member the native library reflects into.
-keep class dev.jdtech.mpv.** { *; }
-keepclasseswithmembernames class * {
    native <methods>;
}
# App data models used with kotlinx.serialization.
-keep class io.github.tahamerab.fluxplayer.data.** { *; }
-keep class io.github.tahamerab.fluxplayer.backup.** { *; }
-keep class io.github.tahamerab.fluxplayer.vault.** { *; }
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**
# Coil / Okio safety
-dontwarn org.bouncycastle.**
-dontwarn org.conscrypt.**
-dontwarn org.openjsse.**
