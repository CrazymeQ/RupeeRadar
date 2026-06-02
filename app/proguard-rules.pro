# ═════════════════════════════════════════════════════════════════════════════
# Expense Tracker — ProGuard / R8 rules
#
# Applied only in release builds (isMinifyEnabled = true).
# Debug builds run without minification for faster incremental compilation.
#
# Rule philosophy:
#   Keep the minimum needed; let R8 shrink everything else.
#   Each block explains WHY the rule is needed.
# ═════════════════════════════════════════════════════════════════════════════


# ─── MPAndroidChart ───────────────────────────────────────────────────────────
# PhilJay's library uses reflection for renderer lookup and ValueFormatter
# callbacks. R8 cannot trace these call-sites so we keep the entire package.
-keep class com.github.mikephil.charting.** { *; }
-dontwarn com.github.mikephil.charting.**


# ─── Room ─────────────────────────────────────────────────────────────────────
# Room's annotation processor generates implementation classes at compile time;
# the runtime references them by name via Class.forName().
-keep class * extends androidx.room.RoomDatabase { *; }
-keep @androidx.room.Entity class * { *; }
-keep @androidx.room.Dao interface * { *; }
# Column names, query parameter names and return-type field names must survive.
-keepclassmembers class * {
    @androidx.room.ColumnInfo *;
    @androidx.room.Embedded *;
    @androidx.room.Relation *;
    @androidx.room.PrimaryKey *;
    @androidx.room.Query *;
    @androidx.room.Insert *;
    @androidx.room.Update *;
    @androidx.room.Delete *;
    @androidx.room.Transaction *;
}
# Projection data classes (CategorySum, DailySpend, …) are created reflectively
# by Room's cursor-mapping code — their no-arg constructors and fields must stay.
-keep class com.expensetracker.data.db.CategorySum      { *; }
-keep class com.expensetracker.data.db.DailySpend       { *; }
-keep class com.expensetracker.data.db.WeeklySpend      { *; }
-keep class com.expensetracker.data.db.CategoryWeekSpend { *; }


# ─── Kotlin ───────────────────────────────────────────────────────────────────
# R8 handles most of Kotlin's standard library, but these metadata pieces are
# needed for reflection-based serialisation (Compose compiler, Room, etc.).
-keepattributes *Annotation*
-keepattributes Signature
-keepattributes InnerClasses
-keepattributes EnclosingMethod
# Kotlin metadata annotation is used by reflection at runtime.
-keep class kotlin.Metadata { *; }
-dontwarn kotlin.**
-dontnote kotlin.**


# ─── Kotlin Coroutines ────────────────────────────────────────────────────────
# The dispatcher service-loader mechanism uses class names to locate
# MainDispatcherFactory and CoroutineExceptionHandler.
-keepnames class kotlinx.coroutines.internal.MainDispatcherFactory {}
-keepnames class kotlinx.coroutines.CoroutineExceptionHandler {}
-keepnames class kotlinx.coroutines.android.AndroidExceptionPreHandler {}
-keepclassmembers class kotlinx.coroutines.** {
    volatile <fields>;
}
-keepclassmembers class kotlin.coroutines.** {
    volatile <fields>;
}
-dontwarn kotlinx.coroutines.**


# ─── Jetpack Compose ──────────────────────────────────────────────────────────
# Compose uses @Composable annotation + lambda stability metadata at runtime.
# The compiler inserts class-level annotations that R8 must not strip.
-keep @interface androidx.compose.runtime.Stable
-keep @interface androidx.compose.runtime.Immutable
-keepclassmembers class * {
    @androidx.compose.runtime.Stable *;
    @androidx.compose.runtime.Immutable *;
}
-dontwarn androidx.compose.**


# ─── AndroidX ViewModel ───────────────────────────────────────────────────────
# AndroidViewModel subclasses are instantiated reflectively by ViewModelProvider.
-keep class * extends androidx.lifecycle.ViewModel { <init>(...); }
-keep class * extends androidx.lifecycle.AndroidViewModel { <init>(...); }


# ─── AndroidX Navigation Compose ─────────────────────────────────────────────
-keep class androidx.navigation.** { *; }
-dontwarn androidx.navigation.**


# ─── AndroidX WorkManager ────────────────────────────────────────────────────
# WorkManager looks up Worker subclasses by class name stored in the DB.
-keep class * extends androidx.work.Worker { <init>(...); }
-keep class * extends androidx.work.CoroutineWorker { <init>(...); }
-keep class * extends androidx.work.ListenableWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}
-keepclassmembers class * extends androidx.work.Worker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}
-dontwarn androidx.work.**


# ─── AndroidX Biometric ───────────────────────────────────────────────────────
-keep class androidx.biometric.** { *; }
-dontwarn androidx.biometric.**


# ─── AndroidX Security Crypto ─────────────────────────────────────────────────
# EncryptedSharedPreferences and MasterKey use Android Keystore via JCA
# provider names resolved at runtime.
-keep class androidx.security.crypto.** { *; }
-dontwarn androidx.security.crypto.**


# ─── javax.crypto / Java Security (PBKDF2, AES-GCM) ─────────────────────────
# CryptoHelper uses standard JCA/JCE APIs. R8 knows these but the dontwarn
# suppresses noise from stubs that appear in the Android SDK jar.
-dontwarn javax.crypto.**
-dontwarn java.security.**


# ─── org.json (BackupManager) ─────────────────────────────────────────────────
# org.json is part of the Android SDK — always present, never needs keeping.
# The dontwarn suppresses stubs references in some AGP versions.
-dontwarn org.json.**


# ─── FileProvider (Analytics CSV export) ─────────────────────────────────────
-keep class androidx.core.content.FileProvider { *; }


# ─── Application + AppContainer ──────────────────────────────────────────────
# ExpenseApp is referenced by name in the manifest; AppContainer fields are
# accessed from all ViewModels — keep both.
-keep class com.expensetracker.ExpenseApp { *; }
-keep class com.expensetracker.di.AppContainer { *; }


# ─── AppLog (referenced in release by name from multiple call-sites) ─────────
# AppLog is an object singleton; the no-op inline path relies on the class
# being present even when minified.
-keep class com.expensetracker.AppLog { *; }


# ─── Suppress noisy notes from third-party libs ──────────────────────────────
-dontnote com.github.mikephil.**
-dontnote kotlinx.**
-dontnote androidx.**
