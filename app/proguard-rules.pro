# === Media3 / ExoPlayer ===
-keep class androidx.media3.** { *; }
-dontwarn androidx.media3.**
-keep class com.google.android.exoplayer2.** { *; }

# === Room ===
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class *
-dontwarn androidx.room.paging.**

# === Hilt / Dagger ===
-keep class dagger.hilt.** { *; }
-keep class javax.inject.** { *; }
-keep class * extends dagger.hilt.android.lifecycle.HiltViewModel
-keepclassmembers class * { @dagger.hilt.android.lifecycle.HiltViewModel <init>(...); }
-keep,allowobfuscation,allowshrinking class kotlin.coroutines.Continuation
-keep,allowobfuscation,allowshrinking interface kotlin.coroutines.Continuation

# === Coroutines ===
-keepclassmembernames class kotlinx.** { volatile <fields>; }
-keep class kotlinx.coroutines.android.AndroidExceptionPreHandler { *; }

# === Compose ===
-keep class androidx.compose.** { *; }
-dontwarn androidx.compose.**

# === Coil ===
-keep class coil.** { *; }
-dontwarn coil.**

# === Palette ===
-keep class androidx.palette.** { *; }

# === App Entity / Model classes ===
-keep class com.asmrplayer.data.entity.** { *; }
-keep class com.asmrplayer.data.model.** { *; }

# === Keep enums ===
-keepclassmembers enum * {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# === Kotlin Metadata ===
-keep class kotlin.Metadata { *; }
-keepattributes *Annotation*, InnerClasses, EnclosingMethod, Signature, Exceptions
