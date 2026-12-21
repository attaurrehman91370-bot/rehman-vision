# Preserve Media3 Transformer and ExoPlayer reflection / codec integration.
-keep class androidx.media3.transformer.** { *; }
-keep class androidx.media3.exoplayer.** { *; }
-keep class androidx.media3.common.** { *; }

# ML Kit model loading and internal component discovery.
-keep class com.google.mlkit.** { *; }
-keep class com.google.android.gms.internal.mlkit_vision_common.** { *; }

# Keep Room entities / generated database accessors if Room is used by a build variant.
-keep class androidx.room.** { *; }
-keep @androidx.room.Entity class * { *; }
-keep @androidx.room.Dao interface * { *; }
-keep @androidx.room.Database class * { *; }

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
