# Keep JNI bridge methods intact under R8 minification
-keep class io.github.wgquic.android.nativebridge.WgQuicNative {
    native <methods>;
}

# Keep kotlinx.serialization generated serializers
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class io.github.wgquic.android.model.**$$serializer { *; }
-keepclassmembers class io.github.wgquic.android.model.** {
    *** Companion;
}
-keepclasseswithmembers class io.github.wgquic.android.model.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class io.github.wgquic.android.data.**$$serializer { *; }
-keepclassmembers class io.github.wgquic.android.data.** {
    *** Companion;
}
-keepclasseswithmembers class io.github.wgquic.android.data.** {
    kotlinx.serialization.KSerializer serializer(...);
}
