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

# خدمة التحديث بالخلفية
-keep class com.xezn.imageresizer.UpdateJobService { *; }
