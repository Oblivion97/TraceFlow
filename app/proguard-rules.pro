# kotlinx.serialization: keep generated serializers for the project manifest.
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**
-keepclassmembers class com.traceflow.core.data.** {
    *** Companion;
}
-keepclasseswithmembers class com.traceflow.core.data.** {
    kotlinx.serialization.KSerializer serializer(...);
}
