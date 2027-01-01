# Keep kotlinx.serialization serializers
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.personal.garminglance.**$$serializer { *; }
-keepclassmembers class com.personal.garminglance.** {
    *** Companion;
}
-keepclasseswithmembers class com.personal.garminglance.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Keep Jetpack Glance ActionCallbacks (instantiated reflectively by class name from RemoteViews)
-keep class * implements androidx.glance.appwidget.action.ActionCallback {
    public <init>();
    *;
}
-keep class com.personal.garminglance.widget.RefreshWidgetAction { *; }

# Keep Garmin Connect IQ Companion SDK (uses Binder IPC, Parcelables & reflection with Garmin Connect Mobile)
-keep class com.garmin.android.connectiq.** { *; }
-keep interface com.garmin.android.connectiq.** { *; }
-dontwarn com.garmin.android.connectiq.**

# Keep AndroidX Health Connect records & metadata
-keep class androidx.health.connect.** { *; }
-dontwarn androidx.health.connect.**

# OkHttp / Retrofit / Coroutines optional warnings
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
