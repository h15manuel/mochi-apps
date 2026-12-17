# Sin reglas especiales: no hay reflexión ni WebView.

# ML Kit (traducción de sinopsis): instancia sus registradores por reflexión; R8 no debe quitarlos.
-keep class com.google.mlkit.** { *; }
-keep class com.google.android.gms.internal.mlkit_translate.** { *; }
-keep class com.google.android.gms.internal.mlkit_common.** { *; }
-keep class * implements com.google.firebase.components.ComponentRegistrar { <init>(); }
-dontwarn com.google.mlkit.**

# WorkManager (avisos): crea su base Room y los trabajadores por reflexión; R8 no debe quitar esos constructores.
-keep class androidx.work.** { *; }
-keep class * extends androidx.room.RoomDatabase { <init>(); }
-keep class * extends androidx.work.ListenableWorker { <init>(android.content.Context, androidx.work.WorkerParameters); }
-keep class androidx.startup.** { *; }
-dontwarn androidx.work.**
