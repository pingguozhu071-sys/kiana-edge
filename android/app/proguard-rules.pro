# ProGuard / R8 rules for Kiana Crawler

# --- Rust JNI Bridge ---
-keep class com.kiana.crawler.bridge.RustBridge { *; }
-keepclassmembers class com.kiana.crawler.bridge.RustBridge {
    native <methods>;
}

# --- Python Bridge (Chaquopy) ---
-keep class com.chaquo.python.** { *; }
-keep class com.kiana.crawler.bridge.PythonBridge { *; }
-keepclassmembers class com.kiana.crawler.bridge.PythonBridge$* { *; }

# --- Data Models ---
-keep class com.kiana.crawler.data.** { *; }

# --- OkHttp ---
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.conscrypt.**

# --- Kotlin Coroutines ---
-keepnames class kotlinx.coroutines.internal.MainDispatcherFactory {}
-keepnames class kotlinx.coroutines.CoroutineExceptionHandler {}
-keepclassmembernames class kotlinx.** { volatile <fields>; }

# --- Compose ---
-keep class androidx.compose.** { *; }
-dontwarn androidx.compose.**

# --- JNI ---
-keepclasseswithmembernames class * {
    native <methods>;
}
