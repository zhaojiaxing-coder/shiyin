# kotlinx.serialization：保留生成的 serializer 与伴生对象
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**
-keepclassmembers class **$$serializer {
    *;
}
-keepclasseswithmembers class * {
    kotlinx.serialization.KSerializer serializer(...);
}

# Retrofit：泛型签名与注解是运行时反射的输入
-keepattributes Signature, RuntimeVisibleAnnotations, AnnotationDefault, Exceptions
-keep,allowobfuscation,allowshrinking interface retrofit2.Call
-keep,allowobfuscation,allowshrinking class retrofit2.Response
-keep,allowobfuscation,allowshrinking class kotlin.coroutines.Continuation

# Media3 的 MediaSession 由系统绑定，服务类名不能被混淆
-keep class com.shiyin.core.media.PlaybackService { *; }
