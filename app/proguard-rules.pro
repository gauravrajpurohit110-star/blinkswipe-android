# Keep ML Kit & CameraX classes used via reflection
-keep class com.google.mlkit.vision.face.** { *; }
-keep class androidx.camera.camera2.** { *; }
-dontwarn com.google.mlkit.**
