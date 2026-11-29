# sherpa-onnx y piper-phonemize se usan desde JNI: el código nativo busca clases y campos por nombre.
-keep class com.k2fsa.sherpa.onnx.** { *; }
-keep class com.github.csukuangfj.piper.phonemize.** { *; }
# pdfbox-android carga recursos y clases por reflexión.
-keep class com.tom_roush.pdfbox.** { *; }
-keep class com.tom_roush.fontbox.** { *; }
-dontwarn com.gemalto.jp2.**
-dontwarn org.bouncycastle.**
-dontwarn org.brotli.dec.**
-dontwarn com.github.luben.zstd.**
-dontwarn org.tukaani.xz.**
-dontwarn org.objectweb.asm.**
-dontwarn org.osgi.**
-dontwarn javax.annotation.**
-dontwarn org.jspecify.**
-dontwarn com.google.re2j.**
# El callback de progreso se invoca por JNI con la firma invoke([F)Ljava/lang/Integer;
-keep class app.lectorvoz.voz.AvisoProgreso { *; }
