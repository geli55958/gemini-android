# Keep kotlinx.serialization serializers
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.geminidesktop.android.domain.model.**$$serializer { *; }
-keepclassmembers class com.geminidesktop.android.domain.model.** {
    *** Companion;
}
-keepclasseswithmembers class com.geminidesktop.android.domain.model.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Keep JLaTeXMath reflection-loaded TeX symbols and fonts
-keep class org.scilab.forge.jlatexmath.** { *; }
-keep class ru.noties.jlatexmath.** { *; }
