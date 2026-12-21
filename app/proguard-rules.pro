# Preserve Media3 Transformer and ExoPlayer reflection / codec integration.
-keep class androidx.media3.transformer.** { *; }
-keep class androidx.media3.exoplayer.** { *; }
-keep class androidx.media3.common.** { *; }

# ML Kit model loading and internal component discovery.
-keep class com.google.mlkit.** { *; }
# Keep Room runtime and generated accessors if a Room-backed build variant is added.
-keep class androidx.room.** { *; }
-dontwarn androidx.room.**

# Preserve any WebView JavaScript bridge methods.
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}

# Preserve runtime annotations and generic signatures used by libraries.
-keepattributes RuntimeVisibleAnnotations,RuntimeInvisibleAnnotations,AnnotationDefault,Signature,InnerClasses,EnclosingMethod

# Android-instantiated components and the foreground export service.
-keep class com.personal.aivideostudio.MainActivity { *; }
-keep class com.personal.aivideostudio.EditorActivity { *; }
-keep class com.personal.aivideostudio.MediaImportActivity { *; }
-keep class com.personal.aivideostudio.ExportService { *; }
