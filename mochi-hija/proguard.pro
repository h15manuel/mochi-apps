# Solo se recorta BouncyCastle (queda el J-PAKE). Todo lo demás se deja tal cual, como con d8.
-dontobfuscate
-dontoptimize
-dontwarn **
-keepattributes *
-keep class !org.bouncycastle.** { *; }
