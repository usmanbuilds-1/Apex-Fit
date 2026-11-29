# Add project specific ProGuard rules here.
# You can control the set of applied configuration files using the
# proguardFiles setting in build.gradle.
#
# For more details, see
#   http://developer.android.com/guide/developing/tools/proguard.html

# If your project uses WebView with JS, uncomment the following
# and specify the fully qualified class name to the JavaScript interface
# class:
#-keepclassmembers class fqcn.of.javascript.interface.for.webview {
#   public *;
#}

# Preserve line number information for debugging stack traces.
-keepattributes SourceFile,LineNumberTable

# Hide the original source file name.
-renamesourcefileattribute SourceFile

# Keep BuildConfig
-keep class com.apexfit.app.BuildConfig { *; }

# Keep generic type signatures for reflection
-keepattributes Signature, *Annotation*

# Keep enum values (used in ProgressionEngine.OutcomeType etc.)
-keepclassmembers enum * {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# Gson serialization — keep all fields used by reflection
-keepattributes Signature
-keepattributes *Annotation*
-dontwarn sun.misc.**

-keep class * implements com.google.gson.TypeAdapterFactory
-keep class * implements com.google.gson.JsonSerializer
-keep class * implements com.google.gson.JsonDeserializer

# Keep data classes serialized by Gson
-keep class com.apexfit.app.data.ActiveSession { *; }
-keep class com.apexfit.app.data.ActiveSession$* { *; }

# Durable JSON uses reflection and persisted field names, including nested values.
# Preserve the exact wire contract across minified release updates.
-keep class com.apexfit.app.SessionCommitResult { *; }
-keep class com.apexfit.app.data.PersonalRecord { *; }
-keep class com.apexfit.app.data.ExerciseSet { *; }
-keep class com.apexfit.app.utils.ConfirmedProgressionProposal { *; }
-keep class com.apexfit.app.utils.SetVolumeAdjustment { *; }

# The separately compiled instrumentation runner references this shared AndroidX
# class by its original name. Preserve its API in the minified target APK.
-keep class androidx.tracing.Trace { public *; }

# AndroidX Test's FileTestStorage/TestDirCalculator accesses Kotlin's lazy
# facade from the tested APK. Preserve the facade and its implementation
# parts (including inherited static factory methods) across the APK boundary.
-keep class kotlin.LazyKt { *; }
-keep class kotlin.LazyKt__* { *; }
-keep interface kotlin.Lazy { *; }
