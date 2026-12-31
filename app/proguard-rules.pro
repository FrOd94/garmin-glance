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
