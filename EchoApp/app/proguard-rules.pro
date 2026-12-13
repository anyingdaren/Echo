# sherpa-onnx 的 JNI 通过反射读取这些配置类的字段，必须保留
-keep class com.k2fsa.sherpa.onnx.** { *; }

# OkHttp
-dontwarn okhttp3.**
-dontwarn okio.**

# 保留行号，方便线上排查
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
