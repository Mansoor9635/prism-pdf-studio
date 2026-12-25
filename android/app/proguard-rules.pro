# PrismPDF Studio ProGuard / R8 keep rules
-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod

# kotlinx.serialization
-keepattributes RuntimeVisibleAnnotations, AnnotationDefault
-keepclassmembers class kotlinx.serialization.json.** { *** Companion; }
-keepclasseswithmembers class kotlinx.serialization.json.** { kotlinx.serialization.KSerializer serializer(...); }
-keep,includedescriptorclasses class com.prismpdf.studio.**$$serializer { *; }
-keepclassmembers class com.prismpdf.studio.** {
    *** Companion;
}

# PdfBox-Android (uses reflection for glyph lists, AFM, font encoding tables, BouncyCastle)
-dontwarn com.tom_roush.**
-dontwarn org.bouncycastle.**
-dontwarn java.awt.**
-dontwarn javax.imageio.**
-keep class com.tom_roush.pdfbox.** { *; }
-keep class com.tom_roush.fontbox.** { *; }
-keep class com.tom_roush.harmony.** { *; }
-keep class org.bouncycastle.** { *; }

# ML Kit bundled OCR
-dontwarn com.google.mlkit.**
-keep class com.google.mlkit.** { *; }

# Haze visual effects
-dontwarn dev.chrisbanes.haze.**
