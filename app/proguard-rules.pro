# Sherpa-ONNX JNI classes & native callbacks must be preserved for R8 release builds
-keep class com.k2fsa.sherpa.onnx.** { *; }
-keepclassmembers class com.k2fsa.sherpa.onnx.** { *; }
-keep class kotlin.jvm.functions.Function1 { *; }
-keep class id.tutur.app.tts.SherpaPiperEngine** { *; }
-keepclassmembers class * implements kotlin.jvm.functions.Function1 {
    public java.lang.Integer invoke(float[]);
    public java.lang.Object invoke(java.lang.Object);
}

# Room entities & DAO
-keep class id.tutur.app.data.db.** { *; }

# PdfBox-Android & optional desktop/BouncyCastle/commons-compress classes not needed on Android
-dontwarn com.gemalto.jp2.JP2Decoder
-dontwarn org.bouncycastle.**
-dontwarn org.apache.commons.compress.**
-dontwarn org.tukaani.xz.**
-dontwarn com.github.luben.zstd.**
-dontwarn org.brotli.dec.**
-dontwarn javax.naming.**
-dontwarn java.awt.**
-dontwarn javax.imageio.**
-dontwarn org.jsoup.**
