# ==============================================================================
# NexPCB Pro — Commercial R8 / ProGuard Configuration
# ==============================================================================

# 1. Keep C++ JNI Bridge (libnexpcb_spice_engine.so)
-keepclasseswithmembernames class * {
    native <methods>;
}
-keep class com.nexpcb.pro.engine.SpiceSimulator { *; }

# 2. Keep Domain & Serialization Models (JSON v3 Schema, IPC-7351, glTF 2.0)
-keep class com.nexpcb.pro.domain.model.** { *; }
-keep class com.nexpcb.pro.domain.footprint.** { *; }
-keep class com.nexpcb.pro.model.** { *; }
-keep class com.nexpcb.pro.data.** { *; }

# 3. Preserve Kotlin Enum entries() / values() & SourceFile line numbers for Play Console crash reports
-keepclassmembers enum * {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}
-keepattributes SourceFile,LineNumberTable,Signature,InnerClasses,EnclosingMethod

# 4. Android OpenGL ES 3.0 & org.json
-dontwarn android.opengl.**
-keep class org.json.** { *; }
