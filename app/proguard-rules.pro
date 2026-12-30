# Proguard rules for Aitap (personal sideload app)
# Minification is disabled by default; keep these for future release builds.

# Keep Hilt
-keep class * extends androidx.hilt.HiltAndroidApp
-keep class * extends androidx.hilt.ViewModelInject
-keep class * extends dagger.hilt.android.AndroidEntryPoint

# Keep Room entities and TypeConverters
-keep class com.aitap.data.room.** { *; }

# Keep ML Kit classes
-keep class com.google.mlkit.** { *; }
-keep class com.google.android.gms.** { *; }

# Keep AndroidX
-keep class androidx.** { *; }

# Keep custom views and activities
-keep class com.aitap.ui.** { *; }
-keep class com.aitap.services.** { *; }

-keepnames class * implements android.os.Parcelable
-keepclassmembers class * implements android.os.Parcelable {
    public static final android.os.Parcelable$Creator *;
}
