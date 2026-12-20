# ML Kit (إزالة الخلفية على الجهاز) — حماية من تصغير الكود
-keep class com.google.mlkit.** { *; }
-dontwarn com.google.mlkit.**
-keep class com.google.android.gms.tasks.** { *; }
-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod

# Kotlin coroutines
-dontwarn kotlinx.coroutines.**
