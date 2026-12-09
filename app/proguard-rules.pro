# Preserve readable stack traces for diagnostics and debugging
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Keep OBD Auto Pro AI public entry points and domain models
-keep class com.obdautopro.ai.MainActivity { *; }
-keep class com.obdautopro.ai.domain.models.** { *; }

# Preserve Kotlin Coroutines & DataStore serialization reflection hooks
-keepnames class kotlinx.coroutines.internal.MainDispatcherFactory {}
-keepnames class kotlinx.coroutines.CoroutineExceptionHandler {}
-keepclassmembers class * {
    @kotlinx.coroutines.* <fields>;
}
