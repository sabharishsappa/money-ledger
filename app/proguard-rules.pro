# Rules for the published (R8-optimised) build.

# Keep real class and method names: crash reports stay readable, and anything stored by name (saved
# filters, the backup job registered with WorkManager) keeps matching after an update.
-dontobfuscate
-keepattributes SourceFile,LineNumberTable,Signature,InnerClasses,EnclosingMethod,*Annotation*

# Ktor (Wi-Fi web access) refers to desktop-Java classes that do not exist on Android.
-dontwarn java.lang.management.**
-dontwarn org.slf4j.**
-dontwarn io.ktor.**
-keep class io.ktor.server.cio.** { *; }
-keep class kotlinx.io.** { *; }

# The scheduled backup is created by class name.
-keep class com.example.backup.** extends androidx.work.ListenableWorker { <init>(...); }
