# ML Kit (إزالة الخلفية على الجهاز) — حماية من تصغير الكود
-keep class com.google.mlkit.** { *; }
-dontwarn com.google.mlkit.**
-keep class com.google.android.gms.tasks.** { *; }
-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod

# Kotlin coroutines
-dontwarn kotlinx.coroutines.**

# أسماء كلاسات التطبيق وأرقام الأسطر تبقى مقروءة بتقارير الكراش (CrashLogger)
-keepattributes SourceFile,LineNumberTable
-keepnames class com.xezn.imageresizer.**


# ONNX Runtime (تشغيل PP-Matting و MODNet): كود الـ C++ ينادي كلاسات الجافا بأسمائها
-keep class ai.onnxruntime.** { *; }
-dontwarn ai.onnxruntime.**
-keepclasseswithmembernames,includedescriptorclasses class * {
    native <methods>;
}

# محرك القص ونماذجه
-keep class com.xezn.imageresizer.MatteEngine { *; }
-keep class com.xezn.imageresizer.MatteModels { *; }
-keep class com.xezn.imageresizer.MatteModels$Spec { *; }
-keep class com.xezn.imageresizer.Matte { *; }

-keep class com.google.mediapipe.** { *; }
-keep class com.google.protobuf.** { *; }
-dontwarn com.google.mediapipe.**
-dontwarn com.google.protobuf.**

# MediaPipe يسجل بـ Flogger، وإذا R8 غيّره يفشل تشغيل الكلاس Graph
-keep class com.google.common.flogger.** { *; }
-dontwarn com.google.common.flogger.**
