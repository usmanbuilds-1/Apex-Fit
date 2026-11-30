# Only used with -Papexfit.releaseSmoke=true. Not part of the shipping R8 configuration.
# The separate test APK invokes shared dependency APIs that R8 can otherwise
# remove or rewrite when optimizing only the target app.
-keep class androidx.tracing.Trace { *; }
-keep class kotlin.** { *; }
-keep interface kotlin.** { *; }
-keep class kotlinx.coroutines.** { *; }
-keep interface kotlinx.coroutines.** { *; }
-keep class com.google.gson.** { *; }
-keep interface com.google.gson.** { *; }
-keep class androidx.room.** { *; }
-keep interface androidx.room.** { *; }
# Direct app entry points used by the white-box test (not the model wire fields).
-keep class com.apexfit.app.ApexFitApplication { public *; }
-keep class com.apexfit.app.ApexFitApplication$StartupState { *; }
-keep class com.apexfit.app.data.AppDatabase { public *; }
-keep interface com.apexfit.app.data.FitnessDao { *; }
-keepclassmembers class com.apexfit.app.data.WeightEntry { public *; }
