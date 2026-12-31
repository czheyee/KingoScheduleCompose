# Kotlinx Serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.kingoschedule.app.model.**$$serializer { *; }
-keepclassmembers class com.kingoschedule.app.model.** {
    *** Companion;
}
-keepclasseswithmembers class com.kingoschedule.app.model.** {
    kotlinx.serialization.KSerializer serializer(...);
}
