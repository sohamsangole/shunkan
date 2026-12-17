# Keep kotlinx.serialization DTOs and generated serializers for R8 release builds
-keepattributes *Annotation*, InnerClasses, Signature
-dontnote kotlinx.serialization.SerializationKt
-keep,includedescriptorclasses class com.shunkan.app.**$$serializer { *; }
-keepclassmembers class com.shunkan.app.** {
    *** Companion;
}
-keepclasseswithmembers class com.shunkan.app.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep class com.shunkan.app.data.KanjiJsonDto { *; }
-keep class com.shunkan.app.data.ExampleJsonDto { *; }
-keep class com.shunkan.app.data.MetadataJsonDto { *; }

# Keep Room entities & generated database implementation
-keep class com.shunkan.app.data.local.** { *; }
