# kotlinx.serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**
-keepclassmembers class io.github.temenossavant.lattice.core.** {
    *** Companion;
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class io.github.temenossavant.lattice.core.**$$serializer { *; }

# Bouncy Castle: we use the lightweight API directly; keep the ML-KEM and Argon2 classes.
-keep class org.bouncycastle.pqc.crypto.mlkem.** { *; }
-keep class org.bouncycastle.crypto.generators.Argon2BytesGenerator { *; }
-dontwarn org.bouncycastle.**
-dontwarn javax.naming.**

# Tesseract OCR: native code looks up these classes and fields by name.
-keep class com.googlecode.tesseract.android.** { *; }
-keep class com.googlecode.leptonica.android.** { *; }
