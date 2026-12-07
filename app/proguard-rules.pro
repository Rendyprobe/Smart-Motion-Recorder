# Keep rules for Google Mobile Ads and app models
-keep class com.google.android.gms.ads.** { *; }
-keep class com.smartmotionrecorder.ads.** { *; }
-dontwarn com.google.android.gms.ads.**
-dontwarn android.media.LoudnessCodecController
-dontwarn android.media.LoudnessCodecController$OnLoudnessCodecUpdateListener
