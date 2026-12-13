# MediaPipe Tasks (JNI + protobuf lite)
-keep class com.google.mediapipe.** { *; }
-dontwarn com.google.mediapipe.**
-keep class com.google.protobuf.** { *; }
-dontwarn com.google.protobuf.**
# Annotations utilisées par MediaPipe (AutoValue)
-dontwarn javax.annotation.**
-dontwarn com.google.auto.value.**

# Release : supprime les journaux de débogage (aucune info interne dans logcat).
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
    public static int i(...);
}
