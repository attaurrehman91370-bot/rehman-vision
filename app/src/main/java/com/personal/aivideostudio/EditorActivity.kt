package com.personal.aivideostudio

import android.app.Activity
import android.animation.ObjectAnimator
import kotlin.random.Random
import android.Manifest
import android.content.pm.PackageManager
import android.media.MediaRecorder
import android.media.audiofx.Equalizer
import android.media.audiofx.BassBoost
import android.media.audiofx.LoudnessEnhancer
import android.media.audiofx.PresetReverb
import android.media.audiofx.Virtualizer
import android.media.audiofx.AudioEffect
import android.media.MediaMuxer
import android.media.MediaCodec
import java.nio.ByteBuffer
import android.speech.SpeechRecognizer
import android.speech.RecognizerIntent
import android.speech.RecognitionListener
import android.widget.ProgressBar
import android.app.ProgressDialog
import android.app.AlertDialog
import android.text.InputType
import android.text.TextPaint
import android.text.StaticLayout
import android.text.Layout
import android.text.TextDirectionHeuristics
import android.content.Context
import android.content.Intent
import android.media.MediaPlayer
import android.media.MediaMetadataRetriever
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.PlaybackParams
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.nio.ByteOrder
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.Segmentation
import com.google.mlkit.vision.segmentation.selfie.SelfieSegmenterOptions
import com.google.mlkit.vision.label.ImageLabeler
import com.google.mlkit.vision.label.ImageLabeling
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions
import com.google.android.gms.tasks.Tasks
import com.personal.aivideostudio.data.ProjectStore
import android.graphics.Matrix
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.content.ContentValues
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import androidx.media3.common.C
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.audio.ChannelMixingAudioProcessor
import androidx.media3.common.audio.ChannelMixingMatrix
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Size
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.AlphaScale
import androidx.media3.effect.Contrast
import androidx.media3.effect.GaussianBlur
import androidx.media3.effect.GaussianBlurWithFrameOverlaid
import androidx.media3.effect.FrameDropEffect
import androidx.media3.effect.HslAdjustment
import androidx.media3.effect.OverlayEffect
import androidx.media3.common.OverlaySettings
import androidx.media3.effect.StaticOverlaySettings
import androidx.media3.effect.MatrixTransformation
import androidx.media3.effect.Presentation
import androidx.media3.effect.RgbFilter
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Composition
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.AudioEncoderSettings
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.VideoEncoderSettings
import java.io.File
import java.io.FileOutputStream
import kotlin.math.PI
import kotlin.math.sin
import kotlin.math.exp
import android.widget.EditText
import android.widget.Toast
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Build
import android.graphics.RenderEffect
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.ViewGroup
import android.view.SurfaceView
import android.view.TextureView
import android.widget.Button
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.ImageView
import android.widget.VideoView
import android.net.Uri
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.ViewCompat
import org.json.JSONArray
import org.json.JSONObject

@UnstableApi
private class FadeEnvelopeProcessor(
    private val fadeInMs: Long,
    private val fadeOutMs: Long,
    private val totalDurationMs: Long,
    private val duckIntervals: List<Pair<Long, Long>> = emptyList(),
    private val duckFactor: Float = 0.28f,
    private val timeOffsetMs: Long = 0L
) : BaseAudioProcessor() {
    private var samplesProcessed = 0L

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        return if (inputAudioFormat.encoding == C.ENCODING_PCM_16BIT) inputAudioFormat else AudioProcessor.AudioFormat.NOT_SET
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        if (!inputBuffer.hasRemaining()) return
        val output = replaceOutputBuffer(inputBuffer.remaining())
        val sampleRate = inputAudioFormat.sampleRate.coerceAtLeast(1)
        val channels = inputAudioFormat.channelCount.coerceAtLeast(1)
        while (inputBuffer.remaining() >= 2) {
            val sample = inputBuffer.short.toInt()
            val framePosition = samplesProcessed / channels
            val timeMs = framePosition * 1000L / sampleRate
            val gain = audioEnvelopeGain(timeMs + timeOffsetMs, fadeInMs, fadeOutMs, totalDurationMs, duckIntervals, duckFactor)
            output.putShort((sample * gain).toInt().coerceIn(-32768, 32767).toShort())
            samplesProcessed++
        }
        output.flip()
    }

    override fun onFlush() { samplesProcessed = 0L }
    override fun onReset() { samplesProcessed = 0L }
}

@UnstableApi
class EditorActivity : Activity() {
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLocale.wrap(newBase))
    }

    private lateinit var root: LinearLayout
    private lateinit var preview: FrameLayout
    private var canvasContainer: FrameLayout? = null
    private var videoView: VideoView? = null
    private var exoPlayer: ExoPlayer? = null
    private var exoPlayerView: TextureView? = null
    private var exoPreviewListener: Player.Listener? = null
    private val previewPlayerLifecycle by lazy(LazyThreadSafetyMode.NONE) {
        PreviewPlayerLifecycle(
            pausePlayback = { pausePreviewPlayersForLifecycle() },
            releasePlayback = { releasePreviewPlayersForLifecycle() }
        )
    }
    private var pendingPreviewSourceStartMs: Long? = null
    private val previewLoadGuard = PreviewLoadGuard()
    private val previewOverlapLoadGuard = PreviewLoadGuard()
    private val editorAsyncGuard = PreviewLoadGuard()
    private val backgroundRemovalGuard = PreviewLoadGuard()
    private val previewOverlapFallbacks = PreviewOverlapFallbackRegistry()
    private var imagePreviewView: ImageView? = null
    private var videoPlayer: MediaPlayer? = null
    private var splitPreviewAudioPlayer: MediaPlayer? = null
    private var splitPreviewAudioUri: String? = null
    private var splitPreviewAudioClipIndex = -1
    private var splitPreviewAudioPrepared = false
    private var splitPreviewAudioPendingSeekMs = 0L
    private var splitPreviewAudioSourceStartMs = 0L
    private var splitPreviewAudioSourceEndMs = 0L
    private var audioPlayer: MediaPlayer? = null
    private var voicePlayer: MediaPlayer? = null
    private var voiceUri: String? = null
    private var audioTargetTrack = "Music"
    private var flashOverlay: View? = null
    private var transitionFlashOverlay: View? = null
    private var audioUri: String? = null
    private var audioStartMs = 0L
    private var voiceStartMs = 0L
    private var overlayUri: String? = null
    private var backgroundRemovalUri: String? = null
    private var backgroundRemovedBitmap: Bitmap? = null
    private var backgroundRemovalInProgress = false
    private var pendingExportAfterBackgroundRemoval = false
    private val selfieSegmenterLazy = lazy {
        Segmentation.getClient(SelfieSegmenterOptions.Builder().setDetectorMode(SelfieSegmenterOptions.SINGLE_IMAGE_MODE).build())
    }
    private val selfieSegmenter by selfieSegmenterLazy
    private var overlayVideoView: VideoView? = null
    private var previewOverlapVideoView: VideoView? = null
    private var previewOverlapPlayer: MediaPlayer? = null
    private var previewOverlapImageView: ImageView? = null
    private var previewOverlapNextIndex = -1
    private var previewOverlapIsSplit = false
    private var previewOverlapSplitSourceMs = 0L
    private var previewOverlapDurationMs = 0L
    private var previewOverlapStartElapsedMs = 0L
    private var previewOverlapName = "Fade"
    private var shakeAnimator: ObjectAnimator? = null
    private var textOverlay = ""
    private var textSizeSp = 22
    private var trimStartMs = 0
    private var trimEndMs = 0
    private var playbackSpeed = 1f
    private var audioVolume = 1f
    private var voiceVolume = 1f
    private var audioMuted = false
    private var audioNormalizationInProgress = false
    private val musicAudioEffects = mutableListOf<AudioEffect>()
    private val voiceAudioEffects = mutableListOf<AudioEffect>()
    private var aspectRatio = "9:16"
    private var exportResolution = "1080p"
    private var filterPreset = "Original"
    private var previewFilterName: String? = null
    private var filterScope: String = "all"
    private var pendingFilterName = "Cinematic Gold"
    private var animationCategory = "All"
    private var animationKind = "In"
    private var pendingAnimationName = ""
    private var previewAnimationName: String? = null
    private var soundCategory = "All"
    private var pendingSoundName = "Soft Whoosh"
    private var sfxPreviewPlayer: MediaPlayer? = null
    private var animationPreviewAnimator: android.animation.AnimatorSet? = null
    private var fxPreset = "None"
    private var previewEffectId: String? = null
    private var fxMode = "Effects"
    private var brightness = 0
    private var contrast = 100
    private var saturation = 100
    private val splitMarkers = mutableListOf<Long>()
    private var activeTransformer: Transformer? = null
    private var activeDenoiseTransformer: Transformer? = null
    private var activeDenoiseCancellationGuard: ExportCancellationGuard? = null
    private var activeDenoiseOutput: File? = null
    private var activeAutoMotion = false
    private var activeAutoTransitions = false
    private var autoTransitionCategory = "all"
    private var autoReframeThread: Thread? = null
    private var autoKeyframeThread: Thread? = null
    private var autoReframeDialog: ProgressDialog? = null
    private var autoTransitionsDialog: ProgressDialog? = null
    private var autoMotionDialog: ProgressDialog? = null
    private var normalizationDialog: ProgressDialog? = null
    private val denoiseProgressHandler = Handler(Looper.getMainLooper())
    private val denoiseProgressTask = object : Runnable {
        override fun run() {
            val transformer = activeDenoiseTransformer ?: return
            val holder = ProgressHolder()
            if (transformer.getProgress(holder) == Transformer.PROGRESS_STATE_AVAILABLE) {
                denoiseDialog?.let { dialog ->
                    if (dialog.isShowing) {
                        val percent = holder.progress.coerceIn(0, 100)
                        dialog.progress = percent
                        dialog.setMessage("AI Noise Removal · " + percent + "%")
                    }
                }
            }
            denoiseProgressHandler.postDelayed(this, 400L)
        }
    }
    private var denoiseDialog: ProgressDialog? = null
    private var exportDialog: ProgressDialog? = null
    private val exportProgressHandler = Handler(Looper.getMainLooper())
    private val exportProgressTask = object : Runnable {
        override fun run() {
            val transformer = activeTransformer ?: return
            val holder = ProgressHolder()
            if (transformer.getProgress(holder) == Transformer.PROGRESS_STATE_AVAILABLE) exportDialog?.let { dialog -> dialog.progress = holder.progress.coerceIn(0, 100); dialog.setMessage("Exporting video · " + holder.progress.coerceIn(0, 100) + "%") }
            exportProgressHandler.postDelayed(this, 500L)
        }
    }
    private var playButton: Button? = null
    private var timeLabel: TextView? = null
    private var timelineScrubber: SeekBar? = null
    private var pendingPreviewSeekMs: Long? = null
    private var pendingTimelineSeekMs: Long = -1L
    private val timelineSeekRunnable = object : Runnable {
        override fun run() {
            val target = pendingTimelineSeekMs
            if (target >= 0L && !previewPlaying) seekToProjectTime(target, finalize = false)
        }
    }
    private val playbackHandler = Handler(Looper.getMainLooper())
    private val mediaDurationCache = MediaDurationCache(256)
    private val mediaAspectRatioCache = android.util.LruCache<String, Float>(256)
    private val clipDurationCache = ClipDurationCache(512)
    private val firstVideoIndexCache = FirstVideoIndexCache()
    private var previewMediaUris: List<Uri> = emptyList()
        set(value) {
            field = value
            firstVideoIndexCache.invalidate()
        }
    private fun firstVideoClipIndex(): Int = firstVideoIndexCache.find(previewMediaUris) {
        (resolvedMediaMimeType(it) ?: "").startsWith("video/")
    }
    private val previewClipIds = mutableListOf<String>()
    private fun clipStateKey(index: Int): String = ClipInstanceIdentity.key(previewClipIds.getOrNull(index).orEmpty().ifBlank { "missing-$index" })
    private fun migrateLegacyClipState() {
        val uris = previewMediaUris.map { it.toString() }
        val migratedTrims = ClipInstanceIdentity.migrateLegacyEntries(uris, previewClipIds, clipTrims)
        val migratedSplits = ClipInstanceIdentity.migrateLegacyEntries(uris, previewClipIds, clipSplits)
        clipTrims.clear(); clipTrims.putAll(migratedTrims)
        clipSplits.clear(); clipSplits.putAll(migratedSplits)
    }
    private var savedMediaOrder: List<String> = emptyList()
    private var currentPreviewIndex = 0
    private var previewPlaying = false
    private var lastPlaybackAudioSyncMs = 0L
    private var imagePreviewStartedAt = 0L
    private var imagePreviewBaseTime = 0L
    private var currentClipTimelineStartMs = 0L
    private var currentPreviewSourceStartMs = 0L
    private var currentPreviewSourceEndMs = 0L
    private val clipTrims = mutableMapOf<String, ClipTrim>()
    private val clipSplits = mutableMapOf<String, MutableList<Long>>()
    private var splitTargetAudio = false
    private val clipAudioEffects = mutableListOf<AudioEffect>()
    private val imagePreviewDurationMs = 3000L
    private val playbackTicker = object : Runnable {
        override fun run() {
            if (!previewPlaying) return
            val exo = exoPlayer
            if (exo != null && exo.currentMediaItem != null) {
                if (exo.playbackState == Player.STATE_READY && exo.isPlaying) {
                    val sourcePositionMs = exo.currentPosition.coerceAtLeast(0L)
                    if (currentPreviewSourceEndMs > currentPreviewSourceStartMs && sourcePositionMs >= currentPreviewSourceEndMs) {
                        exo.pause()
                        advancePreviewMedia()
                        return
                    }
                    applyExoPreviewSpeed(sourcePositionMs)
                    val incomingSourcePosition = runCatching { previewOverlapPlayer?.currentPosition?.toLong() }.getOrNull() ?: sourcePositionMs
                    applyPreviewPlaybackSpeed(previewOverlapPlayer, incomingSourcePosition)
                    val clipElapsedMs = previewOutputElapsedMs(currentPreviewSourceStartMs, sourcePositionMs)
                    playhead = currentClipTimelineStartMs + clipElapsedMs
                    syncSplitPreviewAudioToVideo(sourcePositionMs)
                    updatePreviewOverlap(sourcePositionMs, clipElapsedMs)
                } else if (exo.playbackState != Player.STATE_ENDED) {
                    playbackHandler.postDelayed(this, 180L)
                    return
                }
            } else if (isVideoPreviewPlaying()) {
                val sourcePositionMs = currentVideoPositionMs() ?: 0L
                if (currentPreviewSourceEndMs > currentPreviewSourceStartMs && sourcePositionMs >= currentPreviewSourceEndMs) {
                    pauseVideoPreview()
                    advancePreviewMedia()
                    return
                }
                applyPreviewPlaybackSpeed(videoPlayer, sourcePositionMs)
                val incomingSourcePosition = runCatching { previewOverlapPlayer?.currentPosition?.toLong() }.getOrNull() ?: sourcePositionMs
                applyPreviewPlaybackSpeed(previewOverlapPlayer, incomingSourcePosition)
                val clipElapsedMs = previewOutputElapsedMs(currentPreviewSourceStartMs, sourcePositionMs)
                playhead = currentClipTimelineStartMs + clipElapsedMs
                syncSplitPreviewAudioToVideo(sourcePositionMs)
                updatePreviewOverlap(sourcePositionMs, clipElapsedMs)
            } else if (videoView != null || (exo != null && exo.currentMediaItem != null)) {
                playbackHandler.postDelayed(this, 180L)
                return
            } else if (imagePreviewView != null) {
                val imageElapsedMs = android.os.SystemClock.elapsedRealtime() - imagePreviewStartedAt
                playhead = imagePreviewBaseTime + imageElapsedMs
                updatePreviewOverlap(-1L, imageElapsedMs)
                if (playhead >= imagePreviewBaseTime + clipDurationMs(currentPreviewIndex)) {
                    advancePreviewMedia()
                    return
                }
            } else {
                previewPlaying = false
                return
            }
            timeLabel?.text = clock(playhead)
            timelineScrubber?.progress = playhead.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
            applyInterpolatedTransform()
            applyFadeEffect()
            val audioSyncNow = android.os.SystemClock.elapsedRealtime()
            if (audioSyncNow - lastPlaybackAudioSyncMs >= 180L) {
                lastPlaybackAudioSyncMs = audioSyncNow
                applyTrackVolumes()
            }
            playbackHandler.postDelayed(this, 33L)
        }
    }
    private var screen = "editor"
    private var playhead = 0L
    private var scale = 100
    private var xPos = 0
    private var yPos = 0
    private var rotation = 0
    private var previewScaleDetector: ScaleGestureDetector? = null
    private var previewGestureLastX = 0f
    private var previewGestureLastY = 0f
    private var previewGestureMoved = false
    private var opacity = 100
    private var step = 1
    private var sheet: View? = null
    private var editorFrameView: FrameLayout? = null
    private var editorToolbarView: View? = null
    private var sheetTrigger: View? = null
    private var activeToolName: String = ""
    private var sheetTriggerLabel: String = ""
    private var voiceRecorder: MediaRecorder? = null
    private var voiceRecordingFile: File? = null
    private var voiceRecordingStartMs = 0L
    private var isVoiceRecording = false
    private var recordingMeter: ProgressBar? = null
    private var speechRecognizer: SpeechRecognizer? = null
    private val recordingHandler = Handler(Looper.getMainLooper())
    private var recordingMeterTask: Runnable? = null
    private val toolSettings = JSONObject()
    private var selectedEasing = "Linear"
    private val frames = mutableListOf<Frame>()
    private var keyframePreviewCacheClipId: String? = null
    private var keyframePreviewCacheTimelineStartMs = Long.MIN_VALUE
    private var keyframePreviewCacheFrameCount = -1
    private var keyframePreviewCacheFrames: List<Frame> = emptyList()
    private var keyframePreviewCachePoints: List<KeyframeInterpolator.Point> = emptyList()
    private val undo = ArrayDeque<State>()
    private val redo = ArrayDeque<State>()
    private var undoButton: Button? = null
    private var redoButton: Button? = null
    private val tracks = listOf("Main Video", "Overlay / PiP", "Text / Captions", "FX", "Music", "SFX / Voiceover", "Filter", "Animation")
    data class Frame(val time: Long, val zoom: Int, val x: Int, val y: Int, val rotation: Int, val opacity: Int, val easing: String, val clipId: String = "", val origin: String = "manual")
    data class ClipTrim(val startMs: Int, val endMs: Int)
    data class State(val mediaUris: List<String>, val clipIds: List<String>, val selectedClipIndex: Int, val zoom: Int, val x: Int, val y: Int, val rotation: Int, val opacity: Int, val time: Long, val easing: String, val frames: List<Frame>, val trimStart: Int, val trimEnd: Int, val speed: Float, val volume: Float, val muted: Boolean, val audio: String?, val overlay: String?, val text: String, val textSize: Int, val ratio: String, val filter: String, val fx: String, val brightness: Int, val contrast: Int, val saturation: Int, val splits: List<Long>, val voice: String?, val resolution: String, val voiceVol: Float, val clipTrims: Map<String, ClipTrim>, val clipSplits: Map<String, List<Long>>, val settingsJson: String, val audioStartMs: Long, val voiceStartMs: Long)
    companion object { const val EXTRA_PROJECT_ID = "project_id"; const val EXTRA_PROJECT_TITLE = "project_title"; const val EXTRA_MEDIA_URIS = "media_uris"; private const val REQUEST_AUDIO = 4101; private const val REQUEST_OVERLAY = 4102; private const val REQUEST_VOICE = 4103; private const val REQUEST_REPLACE = 4105; private const val REQUEST_CANVAS = 4106 }
    private val bg: Int get() = when (getSharedPreferences("vcs_settings", MODE_PRIVATE).getString("theme.mode", "Black")) { "Black" -> Color.BLACK; "Light" -> 0xfff5f5f5.toInt(); else -> Color.BLACK }
    private val tile: Int get() = if (getSharedPreferences("vcs_settings", MODE_PRIVATE).getString("theme.mode", "Black") == "Light") 0xffe5e5e5.toInt() else 0xff141414.toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val cleanupNow = System.currentTimeMillis()
        ExportTempFileCleanup.cleanup(cacheDir, cleanupNow)
        ExportTempFileCleanup.cleanup(File(filesDir, "exports"), cleanupNow)
        window.statusBarColor = bg
        window.navigationBarColor = bg
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }
        loadDraft()
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = android.graphics.drawable.ColorDrawable(Color.BLACK)
            setPadding(dp(8), dp(6), dp(8), dp(6))
        }
        setContentView(root)
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, ins ->
            val b = ins.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(dp(8)+b.left, dp(6)+b.top, dp(8)+b.right, dp(6)+b.bottom)
            ins
        }
        configurePreviewGestures()
        render()
    }

    private fun render() {
        sheet?.let { (it.parent as? ViewGroup)?.removeView(it) }
        root.removeAllViews()
        when (screen) {
            "home" -> renderHome()
            "settings" -> renderSettings()
            else -> renderEditor()
        }
    }

    private fun renderHome() {
        root.gravity = Gravity.CENTER
        root.addView(label(getString(com.personal.aivideostudio.R.string.home_title), 24, Color.WHITE), lp(-1, dp(64)))
        root.addView(label("Create and edit videos", 14, Color.LTGRAY), lp(-1, dp(44)))
        // Place the primary action a little lower, closer to the physical
        // volume-button area, while keeping the home screen vertically balanced.
        root.addView(View(this).apply { isFocusable = false }, lp(1, dp(54)))
        root.addView(button("New Project", "Open video editor") {
            screen = "editor"
            render()
        }, LinearLayout.LayoutParams(-1, dp(46)).apply {
            leftMargin = dp(18)
            rightMargin = dp(18)
        })
        root.addView(button("Settings", "Open settings") {
            screen = "settings"
            render()
        }, lp(-1, dp(52)))
        root.addView(label("Vision Craft Studio", 11, Color.GRAY), lp(-1, dp(40)))
    }

    private fun refreshEditorSheet() {
        val frame = editorFrameView ?: run { render(); return }
        editorToolbarView?.visibility = if (sheet == null) View.VISIBLE else View.GONE
        if (frame.childCount > 1) frame.removeViewAt(1)
        sheet?.let { dock ->
            dock.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
            dock.isFocusable = false
            frame.addView(dock, FrameLayout.LayoutParams(-1, dp(240), Gravity.BOTTOM))
            frame.post {
                if (dock.parent === frame) {
                    val height = (frame.height * 0.36f).toInt().coerceIn(dp(190), dp(280))
                    dock.layoutParams = FrameLayout.LayoutParams(-1, height, Gravity.BOTTOM)
                }
            }
        }
    }

    private fun renderSettings() {
        root.gravity = Gravity.TOP
        root.addView(label("Settings", 22, Color.WHITE), lp(-1, dp(58)))
        root.addView(label("App settings will be added in the settings stage.", 14, Color.LTGRAY), lp(-1, dp(60)))
        root.addView(button("Back to Home", "Return to home screen") {
            screen = "home"
            render()
        }, lp(-1, dp(52)))
    }

    private fun renderEditor() {
        root.gravity = Gravity.TOP
        val editorFrame = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        editorFrameView = editorFrame
        val base = LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setBackgroundColor(Color.BLACK) }
        base.addView(topBar(), lp(-1, dp(46)))
        preview = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
            contentDescription = "Video preview for " + (intent.getStringExtra(EXTRA_PROJECT_TITLE) ?: "new project") + ". Playback and editing preview."
            canvasContainer = FrameLayout(this@EditorActivity).apply { setBackgroundColor(Color.BLACK) }
            addView(canvasContainer, FrameLayout.LayoutParams(-1,-1,Gravity.CENTER))
            if (!attachMediaPreview()) canvasContainer?.addView(label("VIDEO PREVIEW  •  9:16",13,Color.LTGRAY).apply { gravity=Gravity.CENTER })
            addPreviewOverlays()
            clipChildren = true
            clipToPadding = true
            addOnLayoutChangeListener { _,_,_,_,_,_,_,_,_ -> applyAspectRatio() }
        }
        base.addView(preview, LinearLayout.LayoutParams(-1,0,4f))
        base.addView(playback(),lp(-1,dp(48)))
        base.addView(timeline(),LinearLayout.LayoutParams(-1,0,3.2f))
        editorToolbarView = toolbar().apply { visibility = if (sheet == null) View.VISIBLE else View.GONE }
        base.addView(editorToolbarView,lp(-1,dp(104)))
        base.importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
        editorFrame.addView(base,FrameLayout.LayoutParams(-1,-1))
        refreshEditorSheet()
        root.addView(editorFrame,lp(-1,-1))
        applyTransform()
        applyFadeEffect()
    }

    private fun topBar() = LinearLayout(this).apply {
        gravity=Gravity.CENTER_VERTICAL
        addView(button("Export", "Export project") { exportProject() }, LinearLayout.LayoutParams(0,dp(48),1f))
        addView(button("$exportResolution · Auto FPS ▾","Change export resolution") {
            saveSnapshot()
            exportResolution = when (exportResolution) { "480p" -> "720p"; "720p" -> "1080p"; "1080p" -> "4K"; else -> "480p" }
            saveDraft()
            render()
            announce("Export resolution set to $exportResolution")
        }, LinearLayout.LayoutParams(0,dp(44),2f))
        addView(button("✕","Save draft and close editor") { saveDraft(); announce("Draft saved."); finish() }, LinearLayout.LayoutParams(0,dp(48),1f))
    }
    private fun playback() = LinearLayout(this).apply {
        gravity=Gravity.CENTER_VERTICAL; setBackgroundColor(bg)
        timeLabel=label(clock(playhead),12,Color.WHITE)
        addView(timeLabel,LinearLayout.LayoutParams(0,-1,1f))
        addView(button("−5s","Rewind 5 seconds"){ move(-5000) },lp(dp(48),dp(42)))
        playButton=button(if(isVideoPreviewPlaying()) "Ⅱ" else "▶",if(isVideoPreviewPlaying()) "Pause preview" else "Play preview"){ togglePlayback() }
        addView(playButton,lp(dp(48),dp(42)))
        addView(button("+5s","Forward 5 seconds"){ move(5000) },lp(dp(48),dp(42)))
        undoButton = button("↶","Undo"){ undoEdit() }.also { addView(it,lp(dp(42),dp(42))) }
        redoButton = button("↷","Redo"){ redoEdit() }.also { addView(it,lp(dp(42),dp(42))) }
        updateHistoryButtons()
    }
    private fun timeline() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setBackgroundColor(bg)
        addView(label("TIMELINE · Drag the scrubber to seek the preview", 11, Color.LTGRAY).apply {
            setPadding(dp(6), dp(5), 0, dp(4))
        }, lp(-1, dp(28)))
        val scroll = HorizontalScrollView(this@EditorActivity).apply { isHorizontalScrollBarEnabled = true }
        val rows = LinearLayout(this@EditorActivity).apply { orientation = LinearLayout.VERTICAL }
        val hasEditAnimation = listOf("edit.animation_in", "edit.animation_out", "edit.animation_combo")
            .any { toolSettings.optString(it, "None") != "None" }
        val hasTextAnimation = listOf("text.animation_in", "text.animation_out", "text.animation_loop")
            .any { toolSettings.optString(it, "None") != "None" }
        val activeTrackIndices = when (activeToolName) {
            "Audio","Audio Volume","Audio Fade","Audio Enhance" -> buildList { if (!audioUri.isNullOrBlank()) add(4); if (!voiceUri.isNullOrBlank()) add(5) }
            "Split" -> if (splitTargetAudio) if (audioTargetTrack == "SFX/Voiceover") { if (!voiceUri.isNullOrBlank()) listOf(5) else emptyList() } else { if (!audioUri.isNullOrBlank()) listOf(4) else emptyList() } else if (previewMediaUris.isNotEmpty()) listOf(0) else emptyList()
            "Text" -> if (textOverlay.isNotBlank() || (toolSettings.optJSONArray("text.captions")?.length() ?: 0) > 0) listOf(2) else emptyList()
            "Overlay" -> if (!overlayUri.isNullOrBlank()) listOf(1) else emptyList()
            "FX" -> if (fxPreset != "None" || toolSettings.optString("fx.video_fx", "None") != "None") listOf(3) else emptyList()
            "Filter" -> if (filterPreset != "Original" || toolSettings.optString("filter.filter", "None") != "None") listOf(6) else emptyList()
            "Edit", "Trim", "Clip Duration", "Animation", "Transform", "Reverse", "Move Clip", "Replace Clip", "Duplicate Clip", "Freeze Frame", "Extract Audio", "Delete Clip", "Crop", "Center Reframe", "Speed", "Clip Audio", "Pro", "" -> buildList {
                if (previewMediaUris.isNotEmpty()) add(0)
                if (hasEditAnimation || hasTextAnimation) add(7)
            }
            else -> if (previewMediaUris.isNotEmpty()) listOf(0) else emptyList()
        }
        activeTrackIndices.forEach { i ->
            val name = tracks[i]
            val row = LinearLayout(this@EditorActivity).apply {
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(4), dp(2), dp(4), dp(2))
                setBackgroundColor(if (i % 2 == 0) tile else bg)
            }
            row.addView(label(name, 10, Color.WHITE), lp(dp(112), dp(38)))
            val clipTitle = when (i) {
                0 -> "${previewMediaUris.size} source clips"
                1 -> "Overlay image"
                2 -> "Text / captions"
                3 -> "Video effects"
                4 -> "Music"
                5 -> "SFX / Voiceover"
                6 -> "Applied filter"
                else -> "Applied animation"
            }
            if (i == 0 && previewMediaUris.isNotEmpty()) {
                val clipButtons = LinearLayout(this@EditorActivity).apply { gravity = Gravity.CENTER_VERTICAL }
                val clipScroll = HorizontalScrollView(this@EditorActivity).apply {
                    isHorizontalScrollBarEnabled = false
                    addView(clipButtons)
                    // Keep the fixed center playhead able to reach both exact timeline ends.
                    // Without half-viewport end insets, the first and last frames are
                    // physically unreachable by horizontal scrubbing.
                    addOnLayoutChangeListener { view, left, _, right, _, _, _, _, _ ->
                        val endInset = ((right - left).coerceAtLeast(0)) / 2
                        if (clipButtons.paddingLeft != endInset || clipButtons.paddingRight != endInset) {
                            clipButtons.setPadding(endInset, clipButtons.paddingTop, endInset, clipButtons.paddingBottom)
                        }
                    }
                }
                var renderedClipCount = 0
                var videoNumber = 0
                var photoNumber = 0
                val boosterEnabled = getSharedPreferences("vcs_settings", MODE_PRIVATE).getBoolean("performance.booster", false)
                val clipBatchSize = if (boosterEnabled) 16 else 40
                fun appendClipBatch() {
                    val end = (renderedClipCount + clipBatchSize).coerceAtMost(previewMediaUris.size)
                    while (renderedClipCount < end) {
                        val clipIndex = renderedClipCount++
                        val clipUri = previewMediaUris[clipIndex]
                        val isVideoClip = resolvedMediaMimeType(clipUri).startsWith("video/")
                        val mediaLabel = if (isVideoClip) "Video ${++videoNumber}" else "Photo ${++photoNumber}"
                        // Each clip occupies one flush timeline cell. The transition handle is
                        // drawn inside the cell edge so it never creates artificial timeline spacing.
                        val cell = FrameLayout(this@EditorActivity).apply {
                            clipChildren = true
                            clipToPadding = true
                            setBackgroundColor(if (clipIndex == currentPreviewIndex) 0xff176b48.toInt() else 0xff292930.toInt())
                        }
                        val clipCell = TextView(this@EditorActivity).apply {
                            text = mediaLabel + if (clipIndex == currentPreviewIndex) " ✓" else ""
                            text = text.toString() + "\n" + clock(clipDurationMs(clipIndex))
                            textSize = 11f
                            gravity = Gravity.CENTER
                            setTextColor(Color.WHITE)
                            setPadding(dp(2), 0, dp(if (clipIndex < previewMediaUris.lastIndex) 34 else 2), 0)
                            contentDescription = "Select ${if (isVideoClip) "video" else "photo"} clip ${clipIndex + 1}. Duration ${clock(clipDurationMs(clipIndex))}"
                            isClickable = true
                            isFocusable = true
                            setOnClickListener { selectPreviewClip(clipIndex) }
                        }
                        cell.addView(clipCell, FrameLayout.LayoutParams(-1, -1))
                        if (clipIndex < previewMediaUris.lastIndex) {
                            FrameLayout(this@EditorActivity).apply {
                                contentDescription = "Transition after clip ${clipIndex + 1}"
                                isClickable = true
                                isFocusable = true
                                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
                                setOnClickListener {
                                    saveSnapshot()
                                    toolSettings.put("fx.transition_clip", clipIndex)
                                    saveDraft()
                                    openTool("Transition")
                                }
                                addView(View(this@EditorActivity).apply {
                                    setBackgroundColor(0xffffc857.toInt())
                                }, FrameLayout.LayoutParams(dp(5), -1, Gravity.END))
                            }.also { marker ->
                                // Keep the visible marker slim while providing a usable TalkBack/touch target.
                                cell.addView(marker, FrameLayout.LayoutParams(dp(32), -1, Gravity.END))
                            }
                        }
                        // Scale clip cells by duration so a single long clip can be scrubbed.
                        val durationMs = clipDurationMs(clipIndex).coerceAtLeast(1L)
                        val timelineCellWidth = (durationMs / 1000L * dp(100).toLong())
                            .coerceIn(dp(120).toLong(), dp(2400).toLong())
                            .toInt()
                        clipButtons.addView(cell, LinearLayout.LayoutParams(timelineCellWidth, dp(56)))
                    }
                }
                appendClipBatch()
                clipScroll.setOnScrollChangeListener { view, scrollX, _, oldScrollX, _ ->
                    val horizontal = view as HorizontalScrollView
                    if (renderedClipCount < previewMediaUris.size &&
                        scrollX + horizontal.width >= clipButtons.width - dp(240)
                    ) appendClipBatch()

                    if (scrollX != oldScrollX && previewMediaUris.isNotEmpty()) {
                        // Timeline dragging owns the playhead. Pause playback first so the
                        // seek callback is not discarded while preview playback is active.
                        if (previewPlaying) {
                            previewPlaying = false
                            playbackHandler.removeCallbacks(playbackTicker)
                            pauseVideoPreview()
                            overlayVideoView?.pause()
                            previewOverlapVideoView?.pause()
                            audioPlayer?.pause()
                            voicePlayer?.pause()
                            playButton?.text = "▶"
                            playButton?.contentDescription = "Play preview"
                        }
                        // Map the visible timeline position through the actual clip cells.
                        // A whole-project scroll fraction is inaccurate when clip widths are
                        // clamped or clips have very different durations.
                        val timelineX = (scrollX + horizontal.width / 2)
                            .coerceIn(0, (clipButtons.width - 1).coerceAtLeast(0))
                        val activeCellIndex = (0 until clipButtons.childCount).firstOrNull { index ->
                            val child = clipButtons.getChildAt(index)
                            timelineX >= child.left && timelineX < child.right
                        } ?: (clipButtons.childCount - 1).coerceAtLeast(0)
                        val activeCell = clipButtons.getChildAt(activeCellIndex)
                        val activeClipDurationMs = clipDurationMs(activeCellIndex).coerceAtLeast(1L)
                        val cellWidth = (activeCell?.width ?: 1).coerceAtLeast(1)
                        val cellOffset = (timelineX - (activeCell?.left ?: 0))
                            .coerceIn(0, cellWidth).toFloat() / cellWidth.toFloat()
                        val clipTimelineStart = previewClipTimelineStarts().getOrElse(activeCellIndex) { 0L }
                        val targetMs = (clipTimelineStart + activeClipDurationMs * cellOffset)
                            .toLong().coerceIn(0L, (previewProjectDurationMs() - 1L).coerceAtLeast(0L))
                        pendingTimelineSeekMs = targetMs
                        playbackHandler.removeCallbacks(timelineSeekRunnable)
                        playbackHandler.postDelayed(timelineSeekRunnable, 90L)
                    }
                }
                row.addView(clipScroll, LinearLayout.LayoutParams(0, dp(56), 1f))
            } else if (i == 4 || i == 5) {
                val rawAudio = if (i == 4) audioUri else voiceUri
                val trackStart = if (i == 4) audioStartMs else voiceStartMs
                if (!rawAudio.isNullOrBlank()) {
                    val sourceDuration = mediaDurationMs(Uri.parse(rawAudio)).coerceAtLeast(1L)
                    val audioSplitPoints = clipSplits["audio:" + rawAudio].orEmpty().filter { it > 0L && it < sourceDuration }.distinct().sorted()
                    val boundaries = (listOf(0L) + audioSplitPoints + listOf(sourceDuration)).distinct().sorted()
                    val segmentRow = LinearLayout(this@EditorActivity).apply { gravity = Gravity.CENTER_VERTICAL }
                    for (segmentIndex in 0 until boundaries.size - 1) {
                        val segmentStart = boundaries[segmentIndex]
                        val segmentEnd = boundaries[segmentIndex + 1]
                        val selected = playhead >= trackStart + segmentStart && playhead < trackStart + segmentEnd
                        TextView(this@EditorActivity).apply {
                            text = "Part ${segmentIndex + 1}" + if (selected) " ✓" else ""
                            textSize = 10f
                            gravity = Gravity.CENTER
                            setTextColor(Color.WHITE)
                            setPadding(dp(3), 0, dp(3), 0)
                            setBackgroundColor(if (selected) 0xff315b45.toInt() else 0xff303038.toInt())
                            contentDescription = "Select ${if (i == 4) "music" else "voiceover"} audio segment ${segmentIndex + 1}"
                            isClickable = true
                            isFocusable = true
                            setOnClickListener {
                                audioTargetTrack = if (i == 4) "Music" else "SFX/Voiceover"
                                playhead = (trackStart + segmentStart).coerceAtLeast(0L)
                                if (i == 4) runCatching { audioPlayer?.seekTo(segmentStart.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()) }
                                else runCatching { voicePlayer?.seekTo(segmentStart.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()) }
                                applyAudioEnvelope(); render(); announce("Audio segment ${segmentIndex + 1} selected.")
                            }
                            segmentRow.addView(this, LinearLayout.LayoutParams(dp(84), dp(40)))
                        }
                        if (segmentIndex < boundaries.size - 2) {
                            segmentRow.addView(View(this@EditorActivity).apply { setBackgroundColor(0xff15151a.toInt()) }, lp(dp(1), dp(40)))
                        }
                    }
                    row.addView(HorizontalScrollView(this@EditorActivity).apply { isHorizontalScrollBarEnabled=false; addView(segmentRow) },LinearLayout.LayoutParams(0,dp(40),1f))
                } else {
                    val targetTool = "Audio"
                    row.addView(button(clipTitle, "$name timeline track. $clipTitle") { audioTargetTrack = if (i == 4) "Music" else "SFX/Voiceover"; openTool(targetTool) }, lp(dp(220), dp(34)))
                }
            } else {
                val targetTool = when (i) { 1 -> "Overlay"; 2 -> "Text"; 3 -> "FX"; 6 -> "Filter"; else -> "Edit" }
                row.addView(button(clipTitle, "$name timeline track. $clipTitle") { openTool(targetTool) }, lp(dp(220), dp(34)))
            }
            rows.addView(row, lp(-1, dp(48)))
        }
        scroll.addView(rows)
        addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        val totalDuration = previewMediaUris.indices.sumOf { clipDurationMs(it) }.coerceAtLeast(1L)
        val scrubber = SeekBar(this@EditorActivity).apply {
            max = totalDuration.coerceAtMost(Int.MAX_VALUE.toLong()).toInt().coerceAtLeast(1)
            progress = playhead.coerceIn(0L, max.toLong()).toInt()
            contentDescription = "Project timeline position. Drag to seek the video preview."
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (!fromUser) return
                    pendingTimelineSeekMs = progress.toLong()
                    playbackHandler.removeCallbacks(timelineSeekRunnable)
                    playbackHandler.postDelayed(timelineSeekRunnable, 90L)
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {
                    previewPlaying = false
                    playbackHandler.removeCallbacks(playbackTicker)
                    playbackHandler.removeCallbacks(timelineSeekRunnable)
                    pauseVideoPreview()
                    overlayVideoView?.pause()
                    previewOverlapVideoView?.pause()
                    audioPlayer?.pause()
                    voicePlayer?.pause()
                    playButton?.text = "▶"
                    playButton?.contentDescription = "Play preview"
                }
                override fun onStopTrackingTouch(seekBar: SeekBar?) {
                    playbackHandler.removeCallbacks(timelineSeekRunnable)
                    val target = seekBar?.progress?.toLong() ?: pendingTimelineSeekMs
                    pendingTimelineSeekMs = -1L
                    if (target >= 0L) seekToProjectTime(target)
                }
            })
        }
        timelineScrubber = scrubber
        addView(scrubber, lp(-1, dp(30)))
        val activeSplitCount = if (splitTargetAudio) {
            val rawAudio = if (audioTargetTrack == "SFX/Voiceover") voiceUri else audioUri
            rawAudio?.let { clipSplits["audio:" + it]?.size } ?: 0
        } else if (currentPreviewIndex in previewMediaUris.indices) clipSplits[clipStateKey(currentPreviewIndex)]?.size ?: splitMarkers.size else splitMarkers.size
        addView(label("Keyframes: ${frames.size}   Splits: $activeSplitCount   Playhead: ${clock(playhead)}", 11, Color.LTGRAY), lp(-1, dp(25)))
    }
    private fun toolbar() = HorizontalScrollView(this).apply {
        isHorizontalScrollBarEnabled = false
        clipToPadding = false
        clipChildren = false
        setPadding(dp(4), dp(3), dp(4), dp(3))
        addView(LinearLayout(this@EditorActivity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            clipChildren = false
            clipToPadding = false
            listOf("Edit","Transition","Audio","Text","Overlay","FX","Filter","Ratio").forEach { name ->
                val glyph = when (name) {
                    "Edit" -> "✎"
                    "Transition" -> "⇄"
                    "Audio" -> "♫"
                    "Text" -> "T"
                    "Overlay" -> "▧"
                    "FX" -> "✦"
                    "Filter" -> "◈"
                    else -> "▣"
                }
                val item = button("$glyph\n$name", "$name tool") {
                    when (name) {
                        "Split" -> { splitTargetAudio = false; openTool("Split") }
                        "Keyframe ◇" -> openSheet()
                        "Audio" -> { audioTargetTrack = "Music"; openTool("Audio") }
                        "Transition" -> openTool("Transition")
                        else -> openTool(name)
                    }
                }.apply {
                    textSize = 15f
                    setTextColor(Color.WHITE)
                    typeface = Typeface.DEFAULT_BOLD
                    gravity = Gravity.CENTER
                    maxLines = 2
                    minWidth = 0
                    minimumWidth = 0
                    minHeight = dp(84)
                    includeFontPadding = false
                    setPadding(dp(5), dp(4), dp(5), dp(4))
                }
                // Four equally sized tools fit on screen; remaining tools stay horizontally scrollable.
                addView(item, LinearLayout.LayoutParams(0, dp(92), 1f).apply {
                    marginStart = dp(2)
                    marginEnd = dp(2)
                })
            }
        })
    }


    private fun openTool(name: String) {
        sheetTrigger = currentFocus
        activeToolName = name
        sheetTriggerLabel = name
        val panel = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(8), dp(6), dp(8), dp(6)); setBackgroundColor(bg) }
        panel.addView(LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(button("Reset", "Reset " + name + " settings") { resetToolSettings(name); openTool(name) }, lp(dp(72), dp(48)))
            addView(label(name.uppercase(), 14, Color.WHITE).apply { gravity = Gravity.CENTER }, LinearLayout.LayoutParams(0, dp(48), 1f))
            addView(button("Done", "Close " + name + " controls") { closeSheet() }, lp(dp(72), dp(48)))
        }, lp(-1, dp(50)))
        when (name) {
            "Edit" -> {
                panel.addView(label("Choose one editing tool. Each tool opens its own controls.",11,Color.LTGRAY),lp(-1,dp(30)))
                val editTools = listOf(
                    "✂\nSplit" to "Split",
                    "⌫\nDelete & Gap" to "Delete & Gap",
                    "◇\nKeyframe" to "Keyframe",
                    "▤\nCopy & Duplicate" to "Duplicate Clip",
                    "✂\nTrim" to "Trim",
                    "▦\nCrop" to "Crop",
                    "↻\nRotate & Flip" to "Transform",
                    "▧\nFreeze & Reverse" to "Freeze & Reverse",
                    "◉\nVideo Stabilization" to "Video Stabilization",
                    "◈\nFilter" to "Clip Filter",
                    "☼\nAdjust" to "Adjust",
                    "◉\nSpeed" to "Speed",
                    "◇\nAnimation" to "Animation",
                    "✦\nAI Background Removal" to "Overlay",
                )
                editTools.chunked(3).forEach { group ->
                    val row = LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL; gravity=Gravity.CENTER_VERTICAL }
                    group.forEach { (caption, tool) ->
                        row.addView(button(caption, "$tool editing controls") {
                            if (tool == "Keyframe") openSheet() else { if (tool == "Split") splitTargetAudio = false; openTool(tool) }
                        }.apply {
                            textSize = 11f; maxLines = 2; minHeight = dp(54)
                        }, LinearLayout.LayoutParams(0,dp(58),1f).apply { setMargins(dp(3),dp(2),dp(3),dp(2)) })
                    }
                    repeat(3-group.size) { row.addView(View(this),LinearLayout.LayoutParams(0,dp(58),1f)) }
                    panel.addView(row,lp(-1,dp(62)))
                }
                panel.addView(label("AUDIO TOOLS",12,Color.WHITE),lp(-1,dp(30)))
                val importRow = LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL }
                importRow.addView(button("Import Music","Import background music to the Music track") {
                    audioTargetTrack="Music"; chooseFile("audio/*",REQUEST_AUDIO)
                },LinearLayout.LayoutParams(0,dp(48),1f).apply { setMargins(dp(2),0,dp(2),0) })
                importRow.addView(button("Import Sound Effects","Import an audio effect to the SFX / Voiceover track") {
                    audioTargetTrack="SFX/Voiceover"; chooseFile("audio/*",REQUEST_VOICE)
                },LinearLayout.LayoutParams(0,dp(48),1f).apply { setMargins(dp(2),0,dp(2),0) })
                importRow.addView(button("Import Voiceover","Import voiceover audio to the SFX / Voiceover track") {
                    audioTargetTrack="SFX/Voiceover"; chooseFile("audio/*",REQUEST_VOICE)
                },LinearLayout.LayoutParams(0,dp(48),1f).apply { setMargins(dp(2),0,dp(2),0) })
                panel.addView(importRow,lp(-1,dp(52)))
                val hasImportedAudio = !audioUri.isNullOrBlank() || !voiceUri.isNullOrBlank()
                if (hasImportedAudio) {
                    val audioTools = listOf(
                        "Studio Reverb", "Echo", "Stereo Width",
                        "Audio Presets (Voice Clarity, Podcast, Music, Cinematic, Warm Bass)",
                        "Silence Remover", "AI Noise Removal", "Noise Reduction", "Bass Boost",
                        "Equalizer (EQ)", "Audio Enhancer", "Audio Normalizer", "Auto Ducking",
                        "Audio Pitch", "Mute Audio", "Split Audio", "Audio Fade In / Fade Out",
                        "Audio Volume", "Extract Audio from Video", "Delete Audio"
                    )
                    audioTools.chunked(3).forEach { group ->
                        val row = LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL }
                        group.forEach { tool ->
                            row.addView(button(tool,"Open $tool controls") {
                                when (tool) {
                                    "Audio Volume", "Mute Audio" -> openTool("Audio Volume")
                                    "Audio Fade In / Fade Out" -> openTool("Audio Fade")
                                    "Audio Enhancer", "AI Noise Removal", "Noise Reduction", "Bass Boost" -> openTool("Audio Enhance")
                                    "Split Audio" -> {
                                        if (audioUri.isNullOrBlank() && !voiceUri.isNullOrBlank()) audioTargetTrack="SFX/Voiceover"
                                        else if (!audioUri.isNullOrBlank()) audioTargetTrack="Music"
                                        splitTargetAudio=true
                                        openTool("Split")
                                    }
                                    "Delete Audio" -> openTool("Audio")
                                    "Extract Audio from Video" -> {
                                        val video=previewMediaUris.getOrNull(currentPreviewIndex)
                                        if(video!=null && hasAudioTrack(video)) extractSelectedAudio()
                                        else announce("Selected video has no original audio track.")
                                    }
                                    else -> openTool("Audio")
                                }
                            }.apply { textSize=10f; maxLines=2 },LinearLayout.LayoutParams(0,dp(52),1f).apply { setMargins(dp(2),dp(2),dp(2),dp(2)) })
                        }
                        repeat(3-group.size) { row.addView(View(this),LinearLayout.LayoutParams(0,dp(52),1f)) }
                        panel.addView(row,lp(-1,dp(56)))
                    }
                }
                val selectedVideo=previewMediaUris.getOrNull(currentPreviewIndex)
                addOriginalVideoAudioTools(panel, selectedVideo)
                if (selectedVideo != null && (resolvedMediaMimeType(selectedVideo) ?: "").startsWith("video/")) {
                    val extractAudioButton = button("Extract Audio", "Extract the complete original audio into a separate timeline layer") {
                        if (hasAudioTrack(selectedVideo)) extractSelectedAudio() else announce("Selected video has no audio track.")
                    }.apply { isEnabled = hasAudioTrack(selectedVideo); alpha = if (hasAudioTrack(selectedVideo)) 1f else 0.45f }
                    panel.addView(extractAudioButton, lp(-1, dp(48)))
                }
            }
            "Delete & Gap" -> {
                panel.addView(label("Delete the selected clip. At least one source clip must remain in the project.",11,Color.LTGRAY),lp(-1,dp(38)))
                panel.addView(button("Delete Selected Clip","Delete the selected timeline clip") {
                    deleteSelectedClip()
                    if (previewMediaUris.isNotEmpty()) openTool("Delete & Gap")
                },lp(-1,dp(46)))
                panel.addView(button("Open Split Controls","Open split markers for the selected clip") { openTool("Split") },lp(-1,dp(46)))
            }
            "Freeze & Reverse" -> {
                panel.addView(button("Freeze Current Frame","Create a still image from the current video frame") { freezeCurrentFrame() },lp(-1,dp(46)))
                panel.addView(toggleControl("Reverse Clip","edit.reverse_clip"),lp(-1,dp(48)))
                panel.addView(label("Reverse is controlled by the existing export setting. Freeze inserts a still clip after the selected clip.",11,Color.LTGRAY))
            }
            "Video Stabilization" -> {
                panel.addView(label("Video stabilization is not implemented in this project yet. No placeholder control will change the video.",12,Color.LTGRAY),lp(-1,dp(54)))
            }
            "Trim" -> {
                val selectedUri = previewMediaUris.getOrNull(currentPreviewIndex)?.toString()
                val duration = (selectedUri?.let { mediaDurationMs(Uri.parse(it)) } ?: firstVideoDurationMs().toLong()).coerceIn(1L, Int.MAX_VALUE.toLong()).toInt()
                val savedTrim = if (currentPreviewIndex in previewMediaUris.indices) clipTrims[clipStateKey(currentPreviewIndex)] else null
                if (savedTrim != null) { trimStartMs = savedTrim.startMs; trimEndMs = savedTrim.endMs }
                else {
                    val uri = selectedUri?.let { Uri.parse(it) }
                    val isImage = uri != null && (resolvedMediaMimeType(uri) ?: "").startsWith("image/")
                    if (isImage) { trimStartMs = 0; trimEndMs = duration }
                    else {
                        val firstVideoIndex = firstVideoClipIndex()
                        if (currentPreviewIndex == firstVideoIndex) {
                            trimStartMs = trimStartMs.coerceIn(0, duration)
                            trimEndMs = trimEndMs.takeIf { it > 0 }?.coerceIn(trimStartMs + 1, duration) ?: duration
                            if (currentPreviewIndex in previewMediaUris.indices) clipTrims[clipStateKey(currentPreviewIndex)] = ClipTrim(trimStartMs, trimEndMs)
                        } else { trimStartMs = 0; trimEndMs = duration }
                    }
                }
                panel.addView(label("Editing clip ${currentPreviewIndex + 1} of ${previewMediaUris.size}",12,Color.LTGRAY))
                panel.addView(numericStepper("Trim Start","edit.trim_start",trimStartMs,0,(duration-100).coerceAtLeast(0)," ms",listOf(100,500,1000)))
                panel.addView(numericStepper("Trim End","edit.trim_end",trimEndMs,(trimStartMs+100).coerceAtMost(duration),duration," ms",listOf(100,500,1000)))
                panel.addView(button("Reset Trim", "Reset selected clip trim points") {
                    saveSnapshot(); trimStartMs = 0; trimEndMs = duration
                    if (currentPreviewIndex in previewMediaUris.indices) clipTrims[clipStateKey(currentPreviewIndex)] = ClipTrim(0, duration)
                    currentPreviewSourceStartMs = 0L; currentPreviewSourceEndMs = duration.toLong()
                    seekVideoPreview(0); saveDraft(); openTool("Trim")
                }, lp(-1,dp(42)))
                panel.addView(label("Trim is saved separately for each selected clip and applied during export.",11,Color.LTGRAY))
            }
            "Transition", "Auto Transitions" -> { addAutoTransitionControls(panel) }
            "Auto Motion" -> { addAutoMotionControls(panel) }
            "Animation" -> { }
            "Transform" -> { }
            "Reverse" -> { }
            "Move Clip" -> { }
            "Replace Clip" -> { }
            "Duplicate Clip" -> { }
            "Freeze Frame" -> { }
            "Extract Audio" -> { }
            "Delete Clip" -> { }
            "Crop" -> { }
            "Center Reframe" -> { }
            "Keyframe" -> { }
            "Split" -> {
                if (splitTargetAudio) {
                    val rawAudio=if(audioTargetTrack=="SFX/Voiceover")voiceUri else audioUri
                    val audioStart=if(audioTargetTrack=="SFX/Voiceover")voiceStartMs else audioStartMs
                    val audioKey=rawAudio?.let{"audio:"+it}
                    val audioSplits=audioKey?.let{clipSplits.getOrPut(it){mutableListOf()}}?:mutableListOf()
                    val localPosition=(playhead-audioStart).coerceAtLeast(0L)
                    val audioDuration=rawAudio?.let{mediaDurationMs(Uri.parse(it)).toLong()}?:0L
                    panel.addView(label((if(audioTargetTrack=="SFX/Voiceover")"SFX / Voiceover" else "Music")+" · Playhead: "+clock(playhead),12,Color.WHITE))
                    if(rawAudio.isNullOrBlank()) panel.addView(label("Import an audio clip first.",12,Color.LTGRAY))
                    else {
                        panel.addView(button("Split Audio Here","Split audio at playhead"){
                            if(localPosition<100L||localPosition>=audioDuration-100L)announce("Move the playhead inside the audio clip before splitting.")
                            else{saveSnapshot();if(audioSplits.none{kotlin.math.abs(it-localPosition)<80L})audioSplits.add(localPosition);audioSplits.sort();saveDraft();announce("Audio split added at "+clock(localPosition));openTool("Split")}
                        },lp(-1,dp(44)))
                        panel.addView(button("Remove Nearest Audio Split","Merge audio segments around nearest split"){
                            val nearest=audioSplits.minByOrNull{kotlin.math.abs(it-localPosition)}
                            if(nearest==null)announce("No audio split exists.")else{saveSnapshot();audioSplits.remove(nearest);saveDraft();openTool("Split");announce("Audio split removed.")}
                        },lp(-1,dp(44)))
                        panel.addView(label("Audio segments: "+(audioSplits.size+1)+" · "+audioSplits.sorted().joinToString{clock(it)},11,Color.LTGRAY))
                    }
                } else {
                    val selectedUri=previewMediaUris.getOrNull(currentPreviewIndex)
                    val raw=selectedUri?.toString()
                    val isVideo=selectedUri!=null&&(resolvedMediaMimeType(selectedUri)?:"").startsWith("video/")
                    val duration=selectedUri?.let{mediaDurationMs(it).toLong()}?:0L
                    val trim=if(selectedUri!=null)clipTrimFor(currentPreviewIndex,duration)else ClipTrim(0,0)
                    val localPosition=if(selectedUri!=null)currentPreviewSourceStartMs+((playhead-currentClipTimelineStartMs).coerceAtLeast(0L)*playbackSpeed.coerceIn(0.2f,8f)).toLong()else 0L
                    val points=if(selectedUri!=null)clipSplits[clipStateKey(currentPreviewIndex)].orEmpty().filter{p->p>trim.startMs&&p<trim.endMs}.distinct().sorted()else emptyList()
                    panel.addView(label("Selected clip "+(currentPreviewIndex+1)+" · Source position: "+clock(localPosition)+" · Range: "+clock(trim.startMs.toLong())+"–"+clock(trim.endMs.toLong()),12,Color.WHITE))
                    if(!isVideo||raw==null)panel.addView(label("Select a video clip to use split controls. Images can still be trimmed or duplicated.",12,Color.LTGRAY))
                    else{
                        panel.addView(button("Split at Playhead","Cut selected clip at playhead"){addVideoSplitAt(currentPreviewIndex,localPosition)},lp(-1,dp(44)))
                        panel.addView(button("Precise Split","Enter exact source time in seconds"){
                            showSplitNumberDialog("Precise Split · seconds","Example: 12.5",""+(localPosition/1000.0),false){v->
                                val ms=runCatching{(v.toDouble()*1000.0).toLong()}.getOrNull()
                                if(ms==null)announce("Enter a valid time in seconds.")else addVideoSplitAt(currentPreviewIndex,ms)
                            }
                        },lp(-1,dp(44)))
                        panel.addView(button("Split into Multiple Parts","Divide selected clip into equal parts"){
                            showSplitNumberDialog("Number of parts","Enter 2 to 50","4",true){v->
                                val count=v.toIntOrNull()
                                if(count==null||count !in 2..50)announce("Enter a number from 2 to 50.")
                                else{
                                    val span=(trim.endMs-trim.startMs).toLong()
                                    val added=(1 until count).map{trim.startMs+(span*it/count)}
                                    saveSnapshot();val list=clipSplits.getOrPut(clipStateKey(currentPreviewIndex)){mutableListOf()};list.removeAll{it>trim.startMs&&it<trim.endMs};list.addAll(added.filter{it>trim.startMs&&it<trim.endMs})
                                    val unique=list.distinct().sorted();list.clear();list.addAll(unique);saveDraft()
                                    announce("Clip divided into "+(unique.size+1)+" segments.");openTool("Split")
                                }
                            }
                        },lp(-1,dp(44)))
                        panel.addView(button("Split All Video Clips","Split every video at the same relative position"){splitVideoClipBatch(previewMediaUris.indices.filter{(resolvedMediaMimeType(previewMediaUris[it])?:"").startsWith("video/")},currentPreviewIndex)},lp(-1,dp(44)))
                        panel.addView(button("Batch Split · Choose Clips","Choose video clips to split"){showBatchSplitDialog(currentPreviewIndex)},lp(-1,dp(44)))
                        panel.addView(button("Split and Delete Left Part","Keep only the portion right of playhead"){trimSelectedSide(currentPreviewIndex,localPosition,true)},lp(-1,dp(44)))
                        panel.addView(button("Split and Delete Right Part","Keep only the portion left of playhead"){trimSelectedSide(currentPreviewIndex,localPosition,false)},lp(-1,dp(44)))
                        panel.addView(button("Close Gaps","Remove empty timeline gaps"){
                            announce("Clips are already arranged consecutively. The export sequence contains no empty gaps.")
                        },lp(-1,dp(44)))
                        panel.addView(button("Remove Nearest Split","Merge segments around nearest split"){
                            val nearest=points.minByOrNull{kotlin.math.abs(it-localPosition)}
                            if(nearest==null)announce("No split points exist on this clip.")else{saveSnapshot();clipSplits[clipStateKey(currentPreviewIndex)]?.remove(nearest);saveDraft();openTool("Split");announce("Nearest split removed.")}
                        },lp(-1,dp(44)))
                        panel.addView(label("Segments: "+(points.size+1)+" · Split points: "+points.joinToString{clock(it)},11,Color.LTGRAY))
                        panel.addView(label("Cuts are non-destructive. The source file stays unchanged and split points are used during export.",11,Color.LTGRAY))
                    }
                }
            }
            "Pro" -> {
                panel.addView(label("PROJECT WORKFLOW UTILITIES",11,Color.LTGRAY),lp(-1,dp(28)))
                panel.addView(button("Save Named Snapshot","Create a named project restore point") {
                    val field=EditText(this).apply { hint="Snapshot name";setTextColor(Color.WHITE);setHintTextColor(Color.GRAY) }
                    AlertDialog.Builder(this).setTitle("Save Project Snapshot").setView(field)
                        .setNegativeButton("Cancel",null).setPositiveButton("Save") { _,_ ->
                            val name=field.text.toString().trim()
                            if(name.isNotBlank()) { createHistorySnapshot(name);openTool("Pro") }
                            else announce("Enter a snapshot name.")
                        }.show()
                },lp(-1,dp(48)))
                panel.addView(toggleControl("Magnetic Snap","pro.magnetic_snap"),lp(-1,dp(48)))
                panel.addView(button("Run Project Health Check","Check media access, free storage and video encoder readiness") {
                    val report=runProjectHealthCheck()
                    AlertDialog.Builder(this).setTitle("Project Health Check").setMessage(report)
                        .setPositiveButton("OK",null).show()
                },lp(-1,dp(48)))
                val history=toolSettings.optJSONArray("pro.history") ?: JSONArray()
                panel.addView(label("Saved restore points: ${history.length()}",12,Color.WHITE),lp(-1,dp(28)))
                for(i in history.length()-1 downTo 0) {
                    val item=history.optJSONObject(i) ?: continue
                    val row=LinearLayout(this).apply { gravity=Gravity.CENTER_VERTICAL }
                    row.addView(label(item.optString("name","Snapshot"),11,Color.WHITE),LinearLayout.LayoutParams(0,dp(48),1f))
                    val index=i
                    row.addView(button("Restore","Restore snapshot ${item.optString("name","")}") {
                        restoreHistorySnapshot(index)
                    },lp(dp(96),dp(48)))
                    panel.addView(row,lp(-1,dp(50)))
                }
            }
            "Audio" -> {
                val isVoice = audioTargetTrack == "SFX/Voiceover"
                val selectedUri = if (isVoice) voiceUri else audioUri
                panel.addView(button("Import Music","Import background music to the Music track") {
                    audioTargetTrack="Music"; chooseFile("audio/*",REQUEST_AUDIO)
                },lp(-1,dp(44)))
                panel.addView(button("Import Sound Effects","Import an audio effect to the SFX / Voiceover track") {
                    audioTargetTrack="SFX/Voiceover"; chooseFile("audio/*",REQUEST_VOICE)
                },lp(-1,dp(44)))
                panel.addView(button("Import Voiceover","Import voiceover audio to the SFX / Voiceover track") {
                    audioTargetTrack="SFX/Voiceover"; chooseFile("audio/*",REQUEST_VOICE)
                },lp(-1,dp(44)))
                panel.addView(button(if (isVoice) "Switch to Music Track" else "Switch to SFX / Voiceover Track",
                    "Switch audio track controls") {
                    audioTargetTrack = if (isVoice) "Music" else "SFX/Voiceover"
                    openTool("Audio")
                },lp(-1,dp(44)))
                panel.addView(label((if (isVoice) "SFX/Voiceover: " else "Music: ") + (selectedUri?.substringAfterLast('/') ?: "Not selected"),11,Color.LTGRAY))
                if (!selectedUri.isNullOrBlank()) {
                    panel.addView(button("Delete Audio","Delete the selected music or voiceover audio track") {
                        saveSnapshot()
                        clipSplits.remove("audio:" + selectedUri)
                        if (isVoice) {
                            voiceUri=null;voiceStartMs=0L;voicePlayer?.release();voicePlayer=null
                        } else {
                            audioUri=null;audioStartMs=0L;audioPlayer?.release();audioPlayer=null
                        }
                        saveDraft();openTool("Audio")
                    },lp(-1,dp(42)))
                    panel.addView(button("Normalize Selected Audio", "Analyze and normalize the selected audio track without changing speed or pitch") {
                        normalizeAudioTracks(listOf(selectedUri), "Selected audio")
                    }, lp(-1, dp(46)))
                    if (!audioUri.isNullOrBlank() || !voiceUri.isNullOrBlank()) {
                        panel.addView(button("Normalize All Audio Clips", "Normalize every imported music and voiceover clip independently") {
                            normalizeAudioTracks(listOfNotNull(audioUri, voiceUri).distinct(), "All audio clips")
                        }, lp(-1, dp(46)))
                    }
                    addSilenceRemoverControls(panel, selectedUri, if (isVoice) "Voiceover" else "Music")
                    panel.addView(button("Create Denoised Copy for Preview", "Remove background noise from the selected audio and preview the processed copy") {
                        denoiseImportedAudioForPreview(selectedUri, isVoice)
                    }, lp(-1, dp(46)))
                }
                val originalForSelected = selectedUri?.let { toolSettings.optString("audio.original_uri." + it.hashCode(), "") }.orEmpty()
                if (originalForSelected.isNotBlank()) {
                    panel.addView(button("Restore Original Audio", "Restore the untouched source audio file") {
                        saveSnapshot()
                        if (isVoice) { voiceUri = originalForSelected; prepareAudioTrack(Uri.parse(originalForSelected), true) }
                        else { audioUri = originalForSelected; prepareAudioTrack(Uri.parse(originalForSelected), false) }
                        saveDraft()
                        openTool("Audio")
                        announce("Original audio restored.")
                    }, lp(-1, dp(44)))
                }
                if (!selectedUri.isNullOrBlank()) {
                    panel.addView(label("PRO AUDIO TONE & DYNAMICS",11,Color.LTGRAY),lp(-1,dp(28)))
                    listOf("Flat","Voice Clarity","Podcast","Music","Cinematic","Warm Bass").forEach { preset ->
                        panel.addView(button(if(toolSettings.optString("audio.eq_preset","Flat")==preset) "✓ $preset" else preset,"Apply $preset audio profile") { applyAudioPreset(preset) },lp(-1,dp(42)))
                    }
                    panel.addView(numericStepper("Bass","audio.eq_bass",0,-12,12," dB",listOf(1,2,3)))
                    panel.addView(numericStepper("Midrange","audio.eq_mid",0,-12,12," dB",listOf(1,2,3)))
                    panel.addView(numericStepper("Treble","audio.eq_treble",0,-12,12," dB",listOf(1,2,3)))
                    panel.addView(numericStepper("Bass Boost","audio.bass_boost",0,0,100,"%",listOf(1,5,10)))
                    panel.addView(toggleControl("Audio Enhancer","audio.enhancer"),lp(-1,dp(48)))
                    panel.addView(label(if (toolSettings.optBoolean("audio.enhancer", false)) "Audio Enhancer · Applied 100%" else "Audio Enhancer · Not applied 0%",11,Color.LTGRAY))
                    panel.addView(label("Realtime enhancement applies immediately. The final rendered audio enhancement is included in the Export progress percentage.",11,Color.LTGRAY))
                    panel.addView(label("Enhancer uses gentle dynamics control and a soft peak stage.",11,Color.LTGRAY))
                    panel.addView(toggleControl("Studio Reverb","audio.reverb"),lp(-1,dp(48)))
                    panel.addView(numericStepper("Echo Amount","audio.echo",0,0,100,"%",listOf(1,5,10)))
                    panel.addView(numericStepper("Stereo Width","audio.stereo_width",100,0,200,"%",listOf(5,10,20)))
                    panel.addView(label("Reverb and stereo widening also use supported device effects in preview. Echo, room processing and all spatial settings are rendered into the export.",11,Color.LTGRAY))
                    panel.addView(toggleControl("Noise Suppression for New Voice Recordings","audio.noise_reduction"),lp(-1,dp(48)))
                    panel.addView(label("Uses Android microphone noise suppression when the device supports it.",11,Color.LTGRAY))
                    panel.addView(toggleControl("AI Noise Removal for Imported Audio","audio.noise_removal"),lp(-1,dp(48)))
                    panel.addView(label("RNNoise neural denoising is applied during export. Create Denoised Copy to process a selected track for live preview. The original source file remains unchanged.",11,Color.LTGRAY))
                    panel.addView(label("Adaptive loudness target: -18 dBFS RMS, peak ceiling: -1 dBFS. Source audio is not re-encoded; speed and pitch remain unchanged.",11,Color.LTGRAY))
                    panel.addView(label("Music and SFX/voiceover are separate timeline tracks. Both are mixed into the exported video.",11,Color.LTGRAY))
    
                }
            }
            "Text" -> {
                val input=EditText(this).apply { setText(textOverlay);hint="Enter title or caption";setTextColor(Color.WHITE);setHintTextColor(Color.GRAY);minLines=2;contentDescription="Text overlay content" }
                panel.addView(input,lp(-1,dp(82)))
                panel.addView(button("Apply Text","Apply caption to preview") { saveSnapshot();textOverlay=input.text.toString();saveDraft();updatePreviewOverlays();announce("Text overlay updated") },lp(-1,dp(42)))
                panel.addView(button("Clear Text","Remove text overlay") { saveSnapshot();textOverlay="";saveDraft();updatePreviewOverlays();openTool("Text") },lp(-1,dp(42)))
            }
            "Overlay" -> {
                panel.addView(button("Choose Photo / Video Overlay","Choose media for PiP overlay track") { chooseFile("*/*",REQUEST_OVERLAY) },lp(-1,dp(48)))
                panel.addView(label("Image: " + (overlayUri?.substringAfterLast('/') ?: "Not selected"),11,Color.LTGRAY))
                panel.addView(button("Remove Overlay","Remove overlay image") { saveSnapshot();overlayUri=null;saveDraft();updatePreviewOverlays();openTool("Overlay") },lp(-1,dp(42)))
            }
            "Adjust" -> {
            }
            "Speed" -> {
            }
        }
        addProControls(name, panel)
        sheet=LinearLayout(this).apply {
            orientation=LinearLayout.VERTICAL
            setBackgroundColor(bg)
            importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_YES
            val controls=ScrollView(this@EditorActivity).apply {
                isFillViewport=false
                isFocusable=false
                addView(panel)
            }
            addView(controls,LinearLayout.LayoutParams(-1,0,1f))
            if (name == "Audio") {
                val selectedVoice = audioTargetTrack == "SFX/Voiceover"
                val selectedAudioUri = if (selectedVoice) voiceUri else audioUri
                val selectedVideo = previewMediaUris.getOrNull(currentPreviewIndex)
                addOriginalVideoAudioTools(this, selectedVideo)
                if (selectedVideo != null && (resolvedMediaMimeType(selectedVideo) ?: "").startsWith("video/")) {
                    addView(button("Extract Audio from Video", "Extract full original video audio into a separate timeline layer") {
                        if (hasAudioTrack(selectedVideo)) extractSelectedAudio() else announce("Selected video has no audio track.")
                    }, lp(-1, dp(46))).apply { isEnabled = hasAudioTrack(selectedVideo); alpha = if (hasAudioTrack(selectedVideo)) 1f else 0.45f }
                }
                if (!selectedAudioUri.isNullOrBlank()) {
                    addView(label(if (selectedAudioUri.isNullOrBlank()) "ORIGINAL CLIP AUDIO QUICK TOOLS" else "AUDIO QUICK TOOLS",10,Color.LTGRAY),lp(-1,dp(22)))
                    val quickTools=HorizontalScrollView(this@EditorActivity).apply {
                        isHorizontalScrollBarEnabled=false
                        addView(LinearLayout(this@EditorActivity).apply {
                            orientation=LinearLayout.HORIZONTAL
                            listOf("Volume","Fade In","Fade Out","Normalize","Enhance Volume","Noise Reduction","Silence Remover","Sound Effects","Split").forEach { tool ->
                                addView(button(tool,"Open $tool audio control") {
                                    if (!selectedAudioUri.isNullOrBlank()) audioTargetTrack = if (selectedVoice) "SFX/Voiceover" else "Music"
                                    when(tool){
                                        "Volume" -> openTool(if (selectedAudioUri.isNullOrBlank()) "Clip Audio" else "Audio Volume")
                                        "Fade In","Fade Out" -> openTool(if (selectedAudioUri.isNullOrBlank()) "Clip Audio" else "Audio Fade")
                                        "Normalize" -> normalizeAudioTracks(listOf(selectedAudioUri ?: selectedVideo.toString()),if (selectedAudioUri.isNullOrBlank()) "Selected video audio" else "Selected audio")
                                        "Enhance Volume","Noise Reduction","Silence Remover" -> openTool(if (selectedAudioUri.isNullOrBlank()) "Clip Audio" else "Audio")
                                        "Sound Effects" -> openTool("Audio")
                                        "Split" -> { splitTargetAudio = !selectedAudioUri.isNullOrBlank(); openTool("Split") }
                                    }
                                },LinearLayout.LayoutParams(dp(112),dp(44)).apply { setMargins(dp(3),0,dp(3),0) })
                            }
                        })
                    }
                    addView(quickTools,lp(-1,dp(48)))
                }
            }
        }
        refreshEditorSheet()
        sheet?.sendAccessibilityEvent(android.view.accessibility.AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED)
        panel.getChildAt(0)?.requestFocus()
    }

    private fun settingKey(tool:String,name:String)=tool.lowercase().replace(" ","_")+"."+name.lowercase().replace(" ","_").replace("/","_")
    private fun putSetting(key:String,value:Any){
        saveSnapshot()
        toolSettings.put(key,value)
        when(key){
            "ratio.aspect_ratio" -> aspectRatio = value as? String ?: aspectRatio
            "ratio.canvas_background" -> applyCanvasBackground()
            "speed.speed" -> {
                val previousSpeed = playbackSpeed
                playbackSpeed = ((value as? Int ?: 100) / 100f).coerceIn(0.2f, 8f)
                refreshTimelineAfterPlaybackSpeedChange(previousSpeed)
            }
            "speed.speed_preset" -> {
                val previousSpeed = playbackSpeed
                playbackSpeed = ((value as? String)?.removeSuffix("x")?.toFloatOrNull() ?: playbackSpeed).coerceIn(0.2f, 8f)
                refreshTimelineAfterPlaybackSpeedChange(previousSpeed)
            }
            "filter.filter" -> filterPreset = if ((value as? String) == "None") "Original" else value as? String ?: filterPreset
            "fx.video_fx" -> fxPreset = value as? String ?: fxPreset
            "overlay.opacity" -> opacity = (value as? Int ?: opacity).coerceIn(0,100)
            "text.text_size" -> textSizeSp = (value as? Int ?: textSizeSp).coerceIn(8,120)
            "text.direction","text.font","text.alignment","text.outline","text.shadow","text.glow","text.background_opacity","text.corner_radius" -> Unit
            "audio.volume" -> { if(audioTargetTrack=="SFX/Voiceover") voiceVolume=(value as? Int ?: 100).coerceIn(0,200)/100f else audioVolume=(value as? Int ?: 100).coerceIn(0,200)/100f;applyTrackVolumes();audioPlayer?.let{applyRealtimeAudioEffects(it,false)};voicePlayer?.let{applyRealtimeAudioEffects(it,true)} }
            "audio.clip_volume" -> { applyTrackVolumes(); applyCurrentClipAudioEffects() }
            "audio.fade_in","audio.fade_out" -> applyAudioEnvelope()
            "audio.mute" -> { audioMuted = value as? Boolean ?: audioMuted;applyTrackVolumes() }
            "audio.auto_ducking" -> applyTrackVolumes()
            "audio.eq_bass","audio.eq_mid","audio.eq_treble","audio.bass_boost","audio.enhancer","audio.noise_reduction","audio.noise_removal","audio.reverb","audio.echo","audio.stereo_width" -> { applyTrackVolumes();audioPlayer?.let{applyRealtimeAudioEffects(it,false)};voicePlayer?.let{applyRealtimeAudioEffects(it,true)};applyClipAudioEffects(videoPlayer) }
            "audio.pitch" -> {val factor=Math.pow(2.0,(value as? Int ?: 0)/12.0).toFloat();runCatching{audioPlayer?.playbackParams=PlaybackParams().setPitch(factor)};runCatching{voicePlayer?.playbackParams=PlaybackParams().setPitch(factor)}}
            "adjust.brightness" -> brightness = value as? Int ?: brightness
            "adjust.contrast" -> contrast = value as? Int ?: contrast
            "adjust.saturation" -> saturation = value as? Int ?: saturation
            "adjust.exposure" -> brightness = ((value as? Int ?: 0)+toolSettings.optInt("adjust.brightness",0)).coerceIn(-100,100)
            "adjust.vignette" -> { if((value as? Int ?: 0)>0)fxPreset="Vignette" else if(fxPreset=="Vignette")fxPreset="None" }
            "adjust.fade" -> { if((value as? Int ?: 0)>0)fxPreset="Fade" else if(fxPreset=="Fade")fxPreset="None" }
            "edit.transform" -> applyClipTransform(value as? String ?: "None")
            "edit.trim_start" -> {
                val duration = previewMediaUris.getOrNull(currentPreviewIndex)?.let { mediaDurationMs(it) }
                    ?.coerceIn(1L, Int.MAX_VALUE.toLong())?.toInt() ?: (trimEndMs.coerceAtLeast(1))
                trimEndMs = trimEndMs.coerceIn(1, duration)
                trimStartMs = (value as? Int ?: trimStartMs).coerceIn(0, (trimEndMs - 1).coerceAtLeast(0))
                if (currentPreviewIndex in previewMediaUris.indices) {
                    clipTrims[clipStateKey(currentPreviewIndex)] = ClipTrim(trimStartMs, trimEndMs)
                    refreshTimelineAfterTrimChange()
                }
            }
            "edit.trim_end" -> {
                val duration = previewMediaUris.getOrNull(currentPreviewIndex)?.let { mediaDurationMs(it) }
                    ?.coerceIn(1L, Int.MAX_VALUE.toLong())?.toInt() ?: (trimStartMs + 1)
                trimStartMs = trimStartMs.coerceIn(0, (duration - 1).coerceAtLeast(0))
                trimEndMs = (value as? Int ?: trimEndMs).coerceIn(trimStartMs + 1, duration)
                if (currentPreviewIndex in previewMediaUris.indices) {
                    clipTrims[clipStateKey(currentPreviewIndex)] = ClipTrim(trimStartMs, trimEndMs)
                    refreshTimelineAfterTrimChange()
                }
            }
            "edit.crop" -> { imagePreviewView?.scaleType=when(value as? String){"Fill"->ImageView.ScaleType.CENTER_CROP;"Center"->ImageView.ScaleType.CENTER;else->ImageView.ScaleType.FIT_CENTER} }
            else -> if (key.startsWith("video.audio.")) applyClipAudioEffects(videoPlayer)
        }
        saveDraft()
        updatePreviewOverlays()
    }
    private fun previewTransition(name:String, durationOverrideMs:Long?=null){
        val effectiveName = AutoTransitionSuggestion.normalize(name)
        val view=canvasContainer?:return
        val duration=(durationOverrideMs ?: toolSettings.optInt("fx.transition_duration",5)*100L).coerceIn(100L,3000L)
        view.animate().cancel();view.alpha=1f;view.translationX=0f;view.scaleX=1f;view.scaleY=1f
        when(effectiveName){
            "Fade"->{view.alpha=0f;view.animate().alpha(1f).setDuration(duration).start()}
            "Slide"->{view.translationX=dp(80).toFloat();view.animate().translationX(0f).setDuration(duration).start()}
            "Zoom"->{view.scaleX=.7f;view.scaleY=.7f;view.animate().scaleX(1f).scaleY(1f).setDuration(duration).start()}
            "Flash"->{flashOverlay?.alpha=1f;flashOverlay?.animate()?.alpha(0f)?.setDuration(duration)?.start()}
        }
    }
    private fun videoAudioKey(tool: String, rawUri: String) = "video.audio." + tool + "." + rawUri.hashCode()

    private fun addOriginalVideoAudioTools(parent: LinearLayout, selectedVideo: Uri?) {
        val isVideo = selectedVideo != null && (resolvedMediaMimeType(selectedVideo) ?: "").startsWith("video/")
        val hasAudio = isVideo && hasAudioTrack(selectedVideo!!)
        parent.addView(label("ORIGINAL VIDEO AUDIO TOOLS",10,Color.LTGRAY),lp(-1,dp(24)))
        val row = LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL }
        listOf("Audio Volume","Enhance Audio","Audio Normalizer","Remove Noise","Silence Remover").forEach { action ->
            val control = button(action, "$action for the selected video's built-in audio") {
                val uri = selectedVideo ?: return@button
                if (!hasAudio) return@button
                when(action) {
                    "Audio Volume","Enhance Audio","Remove Noise","Silence Remover" -> openTool("Clip Audio")
                    "Audio Normalizer" -> normalizeAudioTracks(listOf(uri.toString()),"Selected video audio")
                }
            }.apply { isEnabled=hasAudio; alpha=if(hasAudio)1f else 0.45f; textSize=11f }
            row.addView(control,LinearLayout.LayoutParams(dp(128),dp(46)).apply { setMargins(dp(3),0,dp(3),0) })
        }
        parent.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled=false; addView(row) },lp(-1,dp(50)))
        if (!hasAudio) parent.addView(label("Disabled: select a video containing its own audio track.",10,Color.LTGRAY),lp(-1,dp(24)))
    }

    private fun silenceEnabledKey(rawUri: String) = "audio.silence_remover.enabled." + rawUri.hashCode()
    private fun silenceKeepKey(rawUri: String) = "audio.silence_remover.keep_ms." + rawUri.hashCode()
    private fun silenceRemovalEnabled(rawUri: String) = toolSettings.optBoolean(silenceEnabledKey(rawUri), false)
    private fun silenceKeepDurationMs(rawUri: String) = toolSettings.optInt(silenceKeepKey(rawUri), 500).coerceIn(100, 3000)

    private fun addDisabledSilenceRemover(panel: LinearLayout, reason: String) {
        panel.addView(button("Silence Remover · " + reason, "Silence Remover unavailable until audio is imported") { }.apply { isEnabled = false; alpha = 0.45f }, lp(-1, dp(46)))
    }

    private fun addSilenceRemoverControls(panel: LinearLayout, rawUri: String, trackLabel: String) {
        val enabled = silenceRemovalEnabled(rawUri)
        panel.addView(label("SILENCE REMOVER · $trackLabel", 11, Color.LTGRAY), lp(-1, dp(26)))
        panel.addView(button(if (enabled) "Disable Silence Remover" else "Apply Silence Remover",
            if (enabled) "Disable silence removal for $trackLabel" else "Remove long silent gaps from $trackLabel when exporting") {
            saveSnapshot()
            toolSettings.put(silenceEnabledKey(rawUri), !silenceRemovalEnabled(rawUri))
            saveDraft()
            announce(if (silenceRemovalEnabled(rawUri)) "Silence Remover enabled for $trackLabel." else "Silence Remover disabled.")
            openTool(activeToolName)
        }, lp(-1, dp(46)))
        panel.addView(numericStepper("Silence to keep", silenceKeepKey(rawUri), 500, 100, 3000, " ms", listOf(50, 100, 250)))
        panel.addView(label("Silence longer than the selected duration is shortened. The first selected duration remains; the extra silent part is removed during export. Quiet level: -40 dBFS.", 10, Color.LTGRAY))
    }

    private fun audioNormalizationGain(rawUri: String?): Float {
        if (rawUri.isNullOrBlank()) return 1f
        return toolSettings.optDouble("audio.normalizer.gain." + rawUri.hashCode(), 1.0).toFloat().coerceIn(0.25f, 3f)
    }

    private fun normalizeAudioTracks(rawUris: List<String>, label: String) {
        if (!hasMemoryHeadroom("Audio normalization")) return
        if (!HeavyProcessingPolicy.mayStartAnotherOperation(
                audioNormalizationInProgress, activeDenoiseTransformer != null, activeTransformer != null,
                activeAutoMotion, activeAutoTransitions, backgroundRemovalInProgress, autoReframeThread != null || autoKeyframeThread != null
            )) {
            announce("Another media processing operation is already running.")
            return
        }
        val unique = rawUris.distinct()
        if (unique.isEmpty()) { announce("No audio clips are available to normalize."); return }
        pausePreviewForHeavyProcessing()
        audioNormalizationInProgress = true
        normalizationDialog = ProgressDialog(this).apply {
            setTitle("Audio Normalization")
            setMessage("Analyzing audio · 0%")
            setProgressStyle(ProgressDialog.STYLE_HORIZONTAL)
            max = 100
            progress = 0
            setCancelable(false)
            show()
        }
        Thread {
            val results = mutableListOf<Pair<String, Float>>()
            var failure: String? = null
            for ((index, raw) in unique.withIndex()) {
                try {
                    val analysis = AudioNormalizer.analyze(this, Uri.parse(raw)) { local ->
                        val overall = (((index + local / 100f) / unique.size) * 100f).toInt().coerceIn(0, 100)
                        runOnUiThread {
                            normalizationDialog?.let { dialog ->
                                if (dialog.isShowing) {
                                    dialog.progress = overall
                                    dialog.setMessage("Analyzing audio · " + overall + "%")
                                }
                            }
                        }
                    }
                    results.add(raw to analysis.gain)
                } catch (error: Exception) {
                    failure = error.message ?: "Audio analysis failed."
                    break
                }
            }
            runOnUiThread {
                audioNormalizationInProgress = false
                normalizationDialog?.dismiss()
                normalizationDialog = null
                if (failure != null || results.size != unique.size) {
                    announce("Normalization could not finish: " + (failure ?: "audio analysis failed."))
                    return@runOnUiThread
                }
                saveSnapshot()
                results.forEach { (raw, gain) -> toolSettings.put("audio.normalizer.gain." + raw.hashCode(), gain.toDouble()) }
                saveDraft()
                applyTrackVolumes()
                applyClipAudioEffects(videoPlayer)
                audioPlayer?.let{applyRealtimeAudioEffects(it,false)}
                voicePlayer?.let{applyRealtimeAudioEffects(it,true)}
                announce("$label normalized successfully. Playback speed and pitch were not changed.")
                if (activeToolName == "Audio") openTool("Audio")
            }
        }.apply { name = "VCS-AudioNormalizer"; isDaemon = true }.start()
    }

    private fun denoiseImportedAudioForPreview(rawUri: String, isVoice: Boolean) {
        if (!hasMemoryHeadroom("Audio noise removal")) return
        if (!HeavyProcessingPolicy.mayStartAnotherOperation(
                activeDenoiseTransformer != null, activeTransformer != null, activeAutoMotion, activeAutoTransitions,
                audioNormalizationInProgress, backgroundRemovalInProgress, autoReframeThread != null || autoKeyframeThread != null
            )) {
            announce("Another media processing operation is already running.")
            return
        }
        if (toolSettings.optBoolean("audio.denoised." + rawUri.hashCode(), false)) {
            announce("This audio copy has already been denoised.")
            return
        }
        val output = File(filesDir, "audio-denoised-${rawUri.hashCode()}.m4a")
        if (output.exists() && output.length() > 1024L) {
            attachDenoisedAudioCopy(rawUri, output, isVoice)
            return
        }
        output.delete()
        pausePreviewForHeavyProcessing()
        val cancellationGuard = ExportCancellationGuard()
        activeDenoiseCancellationGuard = cancellationGuard
        activeDenoiseOutput = output
        saveSnapshot()
        denoiseDialog = ProgressDialog(this).apply {
            setTitle("AI Noise Removal")
            setMessage("Processing audio · 0%")
            setProgressStyle(ProgressDialog.STYLE_HORIZONTAL)
            max = 100
            progress = 0
            setCancelable(true)
            setOnCancelListener {
                cancellationGuard.cancel()
                denoiseProgressHandler.removeCallbacks(denoiseProgressTask)
                activeDenoiseTransformer?.cancel()
                activeDenoiseTransformer = null
                activeDenoiseCancellationGuard = null
                activeDenoiseOutput = null
                output.delete()
                announce("Audio noise removal cancelled.")
            }
            show()
        }
        val processors = listOf(
            SonicAudioProcessor().apply { setOutputSampleRateHz(48_000) },
            RnnoiseAudioProcessor()
        )
        val item = EditedMediaItem.Builder(MediaItem.fromUri(Uri.parse(rawUri)))
            .setRemoveVideo(true)
            .setEffects(Effects(processors, emptyList()))
            .build()
        val composition = Composition.Builder(EditedMediaItemSequence.Builder(item).build()).build()
        val listener = object : Transformer.Listener {
            override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                if (!cancellationGuard.mayPublish()) {
                    output.delete()
                    activeDenoiseTransformer = null
                    activeDenoiseCancellationGuard = null
                    activeDenoiseOutput = null
                    return
                }
                denoiseProgressHandler.removeCallbacks(denoiseProgressTask)
                denoiseDialog?.progress = 100
                denoiseDialog?.setMessage("AI Noise Removal · 100%")
                activeDenoiseTransformer = null
                activeDenoiseCancellationGuard = null
                activeDenoiseOutput = null
                denoiseDialog?.dismiss()
                denoiseDialog = null
                if (output.exists() && output.length() > 1024L) attachDenoisedAudioCopy(rawUri, output, isVoice)
                else announce("Noise removal did not produce a usable audio file.")
            }
            override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                activeDenoiseTransformer = null
                activeDenoiseCancellationGuard = null
                activeDenoiseOutput = null
                denoiseDialog?.dismiss()
                denoiseDialog = null
                output.delete()
                announce("AI noise removal failed: " + (exportException.message ?: "unsupported audio format"))
            }
        }
        runCatching {
            activeDenoiseTransformer = Transformer.Builder(applicationContext)
                .setAudioMimeType(MimeTypes.AUDIO_AAC)
                .addListener(listener)
                .build()
            activeDenoiseTransformer?.start(composition, output.absolutePath)
            denoiseProgressHandler.removeCallbacks(denoiseProgressTask)
            denoiseProgressHandler.post(denoiseProgressTask)
            announce("AI noise removal started.")
        }.onFailure {
            denoiseProgressHandler.removeCallbacks(denoiseProgressTask)
            activeDenoiseTransformer = null
            activeDenoiseCancellationGuard = null
            activeDenoiseOutput = null
            denoiseDialog?.dismiss()
            denoiseDialog = null
            output.delete()
            announce("Could not start noise removal: " + (it.message ?: "unknown error"))
        }
    }

    private fun attachDenoisedAudioCopy(rawUri: String, output: File, isVoice: Boolean) {
        val processedUri = Uri.fromFile(output).toString()
        toolSettings.put("audio.original_uri." + processedUri.hashCode(), rawUri)
        toolSettings.put("audio.denoised." + processedUri.hashCode(), true)
        if (isVoice) {
            voiceUri = processedUri
            prepareAudioTrack(Uri.parse(processedUri), true)
        } else {
            audioUri = processedUri
            prepareAudioTrack(Uri.parse(processedUri), false)
        }
        saveDraft()
        applyTrackVolumes()
        announce("Denoised audio copy is ready and loaded into preview. Original file remains unchanged.")
        if (activeToolName == "Audio") openTool("Audio")
    }

    private fun applyAudioPreset(preset:String) {
        val values = when(preset) {
            "Voice Clarity" -> listOf(-2,4,3)
            "Podcast" -> listOf(-3,4,2)
            "Music" -> listOf(3,0,3)
            "Cinematic" -> listOf(3,1,3)
            "Warm Bass" -> listOf(5,1,-1)
            else -> listOf(0,0,0)
        }
        saveSnapshot()
        toolSettings.put("audio.eq_preset",preset)
        toolSettings.put("audio.eq_bass",values[0]);toolSettings.put("audio.eq_mid",values[1]);toolSettings.put("audio.eq_treble",values[2])
        if(preset=="Warm Bass"||preset=="Music")toolSettings.put("audio.bass_boost",35) else if(preset=="Flat")toolSettings.put("audio.bass_boost",0)
        applyTrackVolumes();audioPlayer?.let{applyRealtimeAudioEffects(it,false)};voicePlayer?.let{applyRealtimeAudioEffects(it,true)};saveDraft();announce("$preset audio profile applied.");openTool("Audio")
    }

    private fun releaseAudioEffects(isVoice:Boolean) {
        val effects=if(isVoice)voiceAudioEffects else musicAudioEffects
        effects.forEach { runCatching { it.release() } };effects.clear()
    }

    private fun applyRealtimeAudioEffects(player:MediaPlayer,isVoice:Boolean) {
        releaseAudioEffects(isVoice)
        val effects=if(isVoice)voiceAudioEffects else musicAudioEffects
        val session=runCatching{player.audioSessionId}.getOrDefault(0)
        if(session<=0)return
        runCatching {
            val eq=Equalizer(0,session)
            val range=eq.bandLevelRange
            for(band in 0 until eq.numberOfBands.toInt()) {
                val hz=eq.getCenterFreq(band.toShort())/1000
                val db=when { hz<300 -> toolSettings.optInt("audio.eq_bass",0); hz<3500 -> toolSettings.optInt("audio.eq_mid",0); else -> toolSettings.optInt("audio.eq_treble",0) }
                eq.setBandLevel(band.toShort(),(db*100).coerceIn(range[0].toInt(),range[1].toInt()).toShort())
            }
            eq.enabled=true;effects.add(eq)
        }
        runCatching { val bass=BassBoost(0,session);bass.setStrength((toolSettings.optInt("audio.bass_boost",0)*10).coerceIn(0,1000).toShort());bass.enabled=true;effects.add(bass) }
        val selectedAudioUri = if(isVoice) voiceUri else audioUri
        val requestedGain = (if(isVoice) voiceVolume else audioVolume) * audioNormalizationGain(selectedAudioUri)
        val boostDb = ((requestedGain-1f).coerceAtLeast(0f)*1800f).toInt() + if(toolSettings.optBoolean("audio.enhancer",false)) 1200 else 0
        if(boostDb>0) runCatching { val loud=LoudnessEnhancer(session);loud.setTargetGain(boostDb.coerceIn(0,3000));loud.enabled=true;effects.add(loud) }
        if(toolSettings.optBoolean("audio.reverb",false)) runCatching { val reverb=PresetReverb(0,session);reverb.preset=PresetReverb.PRESET_LARGEHALL;reverb.enabled=true;effects.add(reverb) }
        val width=toolSettings.optInt("audio.stereo_width",100)
        if(width>100) runCatching { val virtualizer=Virtualizer(0,session);virtualizer.setStrength(((width-100)*10).coerceIn(0,1000).toShort());virtualizer.enabled=true;effects.add(virtualizer) }
    }

    private fun applyAudioEnvelope(){
        val fadeIn=(toolSettings.optInt("audio.fade_in",0)*1000L).coerceAtLeast(0)
        val fadeOut=(toolSettings.optInt("audio.fade_out",0)*1000L).coerceAtLeast(0)
        val projectDuration=previewMediaUris.indices.sumOf { clipDurationMs(it) }.coerceAtLeast(1L)
        fun fadeFactor(startMs:Long,durationMs:Long):Float {
            val elapsed=playhead-startMs
            if(elapsed<0L || elapsed>=durationMs)return 0f
            var factor=1f
            if(fadeIn>0L && elapsed<fadeIn)factor=(elapsed.toFloat()/fadeIn).coerceIn(0f,1f)
            if(fadeOut>0L && elapsed>durationMs-fadeOut)factor=minOf(factor,((durationMs-elapsed).toFloat()/fadeOut).coerceIn(0f,1f))
            return factor
        }
        val duck=toolSettings.optBoolean("audio.auto_ducking",false)&&voiceUri!=null
        val musicDuration=(projectDuration-audioStartMs).coerceAtLeast(1L)
        val musicFade=fadeFactor(audioStartMs,musicDuration)
        val musicGain=if(audioMuted)0f else (audioVolume*audioNormalizationGain(audioUri)*musicFade*(if(duck)0.28f else 1f)).coerceIn(0f,1f)
        audioPlayer?.setVolume(musicGain,musicGain)
        val voiceDuration=voiceUri?.let { minOf(mediaDurationMs(Uri.parse(it)).toLong(),(projectDuration-voiceStartMs).coerceAtLeast(1L)) } ?: 1L
        val voiceFade=fadeFactor(voiceStartMs,voiceDuration)
        val voiceGain=if(audioMuted)0f else (voiceVolume*audioNormalizationGain(voiceUri)*voiceFade).coerceIn(0f,1f)
        voicePlayer?.setVolume(voiceGain,voiceGain)
        val selected=previewMediaUris.getOrNull(currentPreviewIndex)
        val player=videoPlayer
        val exo = exoPlayer
        if (exo != null && exo.currentMediaItem != null && selected != null && (resolvedMediaMimeType(selected) ?: "").startsWith("video/")) {
            val continuous = splitPreviewAudioPlayer?.takeIf { SplitPreviewAudioPolicy.canReuseSourcePlayer(splitPreviewAudioUri, splitPreviewAudioClipIndex, selected.toString(), currentPreviewIndex) }
            val sourcePos = currentVideoPositionMs() ?: currentPreviewSourceStartMs
            val trim = clipTrimFor(currentPreviewIndex)
            val fade = SplitPreviewAudioPolicy.clipFadeFactor(sourcePos, trim.startMs.toLong(), trim.endMs.toLong(), fadeIn, fadeOut)
            val gain = if (audioMuted || continuous != null) 0f else (toolSettings.optInt("audio.clip_volume", 100) / 100f * audioNormalizationGain(selected.toString()) * fade).coerceIn(0f, 1f)
            exo.volume = gain
        }
        if(selected!=null && player!=null && (resolvedMediaMimeType(selected)?: "").startsWith("video/") && hasAudioTrack(selected)){
            val continuousPlayer = splitPreviewAudioPlayer?.takeIf {
                SplitPreviewAudioPolicy.canReuseSourcePlayer(
                    splitPreviewAudioUri, splitPreviewAudioClipIndex, selected.toString(), currentPreviewIndex
                )
            }
            val position = if (continuousPlayer != null) {
                runCatching { continuousPlayer.currentPosition.toLong() }.getOrDefault(splitPreviewAudioSourceStartMs)
            } else {
                runCatching { player.currentPosition.toLong() }.getOrDefault(currentPreviewSourceStartMs)
            }
            if (continuousPlayer != null) {
                val trim = clipTrimFor(currentPreviewIndex)
                splitPreviewAudioSourceStartMs = trim.startMs.toLong()
                splitPreviewAudioSourceEndMs = trim.endMs.toLong()
            }
            val sourceStart = if (continuousPlayer != null) splitPreviewAudioSourceStartMs else currentPreviewSourceStartMs
            val sourceEnd = if (continuousPlayer != null) splitPreviewAudioSourceEndMs else currentPreviewSourceEndMs
            val clipFade = SplitPreviewAudioPolicy.clipFadeFactor(
                position, sourceStart, sourceEnd, fadeIn, fadeOut
            )
            val clipGain=if(audioMuted)0f else (toolSettings.optInt("audio.clip_volume",100)/100f*audioNormalizationGain(selected.toString())*clipFade).coerceIn(0f,1f)
            if (continuousPlayer != null) {
                runCatching { player.setVolume(0f, 0f) }
                runCatching { continuousPlayer.setVolume(clipGain, clipGain) }
            } else {
                runCatching { player.setVolume(clipGain, clipGain) }
            }
        }
    }
    private fun releaseClipAudioEffects(){
        clipAudioEffects.forEach { runCatching { it.release() } }
        clipAudioEffects.clear()
    }

    private fun releaseSplitPreviewAudio() {
        releaseClipAudioEffects()
        splitPreviewAudioPlayer?.let { player ->
            runCatching { player.setOnPreparedListener(null) }
            runCatching { player.setOnErrorListener(null) }
            runCatching { if (player.isPlaying) player.stop() }
            runCatching { player.reset() }
            runCatching { player.release() }
        }
        splitPreviewAudioPlayer = null
        splitPreviewAudioUri = null
        splitPreviewAudioClipIndex = -1
        splitPreviewAudioPrepared = false
        splitPreviewAudioPendingSeekMs = 0L
        splitPreviewAudioSourceStartMs = 0L
        splitPreviewAudioSourceEndMs = 0L
    }

    private fun hasSplitEmbeddedAudio(uri: Uri, clipIndex: Int = currentPreviewIndex): Boolean =
        SplitPreviewAudioPolicy.useContinuousSourceAudio(
            hasAudioTrack(uri), clipIndex.takeIf { it in previewMediaUris.indices }?.let { clipSplits[clipStateKey(it)].orEmpty().size } ?: 0
        )

    private fun ensureSplitPreviewAudio(uri: Uri, startAtMs: Long) {
        if (!hasSplitEmbeddedAudio(uri)) {
            if (splitPreviewAudioPlayer != null) releaseSplitPreviewAudio()
            return
        }
        if (SplitPreviewAudioPolicy.canReuseSourcePlayer(
                splitPreviewAudioUri, splitPreviewAudioClipIndex, uri.toString(), currentPreviewIndex
            ) && splitPreviewAudioPlayer != null) {
            val trim = clipTrimFor(currentPreviewIndex)
            splitPreviewAudioSourceStartMs = trim.startMs.toLong()
            splitPreviewAudioSourceEndMs = trim.endMs.toLong()
            if (!previewPlaying) {
                runCatching { splitPreviewAudioPlayer?.pause() }
                splitPreviewAudioPendingSeekMs = startAtMs.coerceAtLeast(0L)
                if (splitPreviewAudioPrepared) {
                    runCatching { splitPreviewAudioPlayer?.seekTo(splitPreviewAudioPendingSeekMs.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()) }
                }
            }
            return
        }
        releaseSplitPreviewAudio()
        val player = MediaPlayer()
        splitPreviewAudioPlayer = player
        splitPreviewAudioUri = uri.toString()
        splitPreviewAudioClipIndex = currentPreviewIndex
        splitPreviewAudioPendingSeekMs = startAtMs.coerceAtLeast(0L)
        val sourceTrim = clipTrimFor(currentPreviewIndex)
        splitPreviewAudioSourceStartMs = sourceTrim.startMs.toLong()
        splitPreviewAudioSourceEndMs = sourceTrim.endMs.toLong()
        runCatching {
            player.setAudioAttributes(
                android.media.AudioAttributes.Builder()
                    .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                    .setContentType(android.media.AudioAttributes.CONTENT_TYPE_MOVIE)
                    .build()
            )
            player.setOnPreparedListener { prepared ->
                if (splitPreviewAudioPlayer !== prepared) return@setOnPreparedListener
                splitPreviewAudioPrepared = true
                val liveVideoPosition = if (isVideoPreviewPlaying()) {
                    currentVideoPositionMs()
                } else null
                val seek = (liveVideoPosition ?: splitPreviewAudioPendingSeekMs)
                    .coerceIn(0L, (prepared.duration - 1).coerceAtLeast(0).toLong())
                runCatching { prepared.seekTo(seek.toInt()) }
                applyPreviewPlaybackSpeed(prepared, seek)
                applyClipAudioEffects(prepared)
                val gain = if (audioMuted) 0f else (toolSettings.optInt("audio.clip_volume", 100) / 100f * audioNormalizationGain(uri.toString())).coerceIn(0f, 1f)
                runCatching { prepared.setVolume(gain, gain) }
                if (previewPlaying && isVideoPreviewPlaying()) runCatching { prepared.start() }
            }
            player.setOnErrorListener { failed, _, _ ->
                if (splitPreviewAudioPlayer === failed) {
                    val failedUri = splitPreviewAudioUri
                    releaseSplitPreviewAudio()
                    if (!audioMuted && previewMediaUris.getOrNull(currentPreviewIndex)?.toString() == failedUri) {
                        runCatching { videoPlayer?.setVolume(1f, 1f) }
                        runCatching { previewOverlapPlayer?.setVolume(0f, 0f) }
                    }
                    announce("Continuous split-video audio preview could not be started.")
                }
                true
            }
            player.setDataSource(this, uri)
            player.prepareAsync()
        }.onFailure {
            releaseSplitPreviewAudio()
            announce("Continuous split-video audio preview could not be started.")
        }
    }

    private fun syncSplitPreviewAudioToVideo(sourcePositionMs: Long) {
        val player = splitPreviewAudioPlayer ?: return
        if (!SplitPreviewAudioPolicy.canReuseSourcePlayer(
                splitPreviewAudioUri, splitPreviewAudioClipIndex,
                previewMediaUris.getOrNull(currentPreviewIndex)?.toString().orEmpty(), currentPreviewIndex
            )
        ) return
        if (!splitPreviewAudioPrepared) return
        runCatching {
            applyPreviewPlaybackSpeed(player, sourcePositionMs)
            if (previewPlaying && isVideoPreviewPlaying() && !player.isPlaying) player.start()
            val drift = player.currentPosition.toLong() - sourcePositionMs
            if (SplitPreviewAudioPolicy.needsResync(drift)) {
                player.seekTo(sourcePositionMs.coerceIn(0L, (player.duration - 1).coerceAtLeast(0).toLong()).toInt())
            }
            val gain = if (audioMuted) 0f else (toolSettings.optInt("audio.clip_volume", 100) / 100f * audioNormalizationGain(splitPreviewAudioUri)).coerceIn(0f, 1f)
            player.setVolume(gain, gain)
        }
    }
    private fun applyClipAudioEffects(player: MediaPlayer?) = applyClipAudioEffects(runCatching { player?.audioSessionId ?: 0 }.getOrDefault(0))

    private fun applyClipAudioEffects(session: Int){
        releaseClipAudioEffects()
        if(session<=0)return
        val selected=previewMediaUris.getOrNull(currentPreviewIndex) ?: return
        if(!(resolvedMediaMimeType(selected)?: "").startsWith("video/") || !hasAudioTrack(selected))return
        runCatching{
            val eq=Equalizer(0,session)
            val range=eq.bandLevelRange
            for(band in 0 until eq.numberOfBands.toInt()){
                val hz=eq.getCenterFreq(band.toShort())/1000
                val db=when{hz<300->toolSettings.optInt("audio.eq_bass",0);hz<3500->toolSettings.optInt("audio.eq_mid",0);else->toolSettings.optInt("audio.eq_treble",0)}
                eq.setBandLevel(band.toShort(),(db*100).coerceIn(range[0].toInt(),range[1].toInt()).toShort())
            }
            eq.enabled=true;clipAudioEffects.add(eq)
        }
        runCatching{val bass=BassBoost(0,session);bass.setStrength((toolSettings.optInt("audio.bass_boost",0)*10).coerceIn(0,1000).toShort());bass.enabled=true;clipAudioEffects.add(bass)}
        val requestedGain=toolSettings.optInt("audio.clip_volume",100)/100f*audioNormalizationGain(selected.toString())
        val boostDb=((requestedGain-1f).coerceAtLeast(0f)*1800f).toInt()+if(toolSettings.optBoolean(videoAudioKey("enhance",selected.toString()),false))1200 else 0
        if(boostDb>0)runCatching{val enhancer=LoudnessEnhancer(session);enhancer.setTargetGain(boostDb.coerceIn(0,3000));enhancer.enabled=true;clipAudioEffects.add(enhancer)}
        if(toolSettings.optBoolean("audio.reverb",false))runCatching{val reverb=PresetReverb(0,session);reverb.preset=PresetReverb.PRESET_LARGEHALL;reverb.enabled=true;clipAudioEffects.add(reverb)}
        val width=toolSettings.optInt("audio.stereo_width",100)
        if(width>100)runCatching{val virtualizer=Virtualizer(0,session);virtualizer.setStrength(((width-100)*10).coerceIn(0,1000).toShort());virtualizer.enabled=true;clipAudioEffects.add(virtualizer)}
    }
    private fun syncAudioPlayer(player: MediaPlayer?, startOffsetMs: Long, isVoice: Boolean) {
        if (player == null) return
        runCatching {
            val duration = player.duration.coerceAtLeast(0).toLong()
            val position = IndependentAudioTimelinePolicy.positionAt(
                playhead.coerceAtLeast(0L),
                startOffsetMs.coerceAtLeast(0L),
                duration,
                player.isLooping
            )
            val shouldPlay = AudioPlaybackSyncPolicy.shouldPlay(
                position.active,
                previewPlaying,
                previewPlayerLifecycle.isPlaybackAllowed()
            )
            if (!shouldPlay) {
                if (player.isPlaying) player.pause()
                if (!position.active && duration > 0L) {
                    val endPosition = position.sourcePositionMs.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
                    if (kotlin.math.abs(player.currentPosition - endPosition) > 180) player.seekTo(endPosition)
                }
                return
            }
            val targetPosition = position.sourcePositionMs.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
            if (!player.isPlaying) {
                player.seekTo(targetPosition)
                player.start()
            } else if (AudioPlaybackSyncPolicy.needsResync(player.currentPosition.toLong(), targetPosition.toLong())) {
                player.seekTo(targetPosition)
            }
        }
    }

    private fun applyTrackVolumes(){
        val captions=toolSettings.optJSONArray("text.captions")
        val duckEnabled=toolSettings.optBoolean("audio.auto_ducking",false)&&voiceUri!=null
        val duck=duckEnabled && if(captions!=null&&captions.length()>0) (0 until captions.length()).any { index -> captions.optJSONObject(index)?.let { playhead>=it.optLong("startMs")&&playhead<=it.optLong("endMs") } == true } else true
        val music=(if(audioMuted)0f else audioVolume*audioNormalizationGain(audioUri)*(if(duck)0.28f else 1f)).coerceIn(0f,2f)
        val voice=if(audioMuted)0f else (voiceVolume*audioNormalizationGain(voiceUri)).coerceIn(0f,2f)
        audioPlayer?.setVolume(music.coerceIn(0f,1f),music.coerceIn(0f,1f));voicePlayer?.setVolume(voice.coerceIn(0f,1f),voice.coerceIn(0f,1f))
        syncAudioPlayer(audioPlayer, audioStartMs, false)
        syncAudioPlayer(voicePlayer, voiceStartMs, true)
        applyAudioEnvelope()
    }
    private fun applyClipTransform(value:String){
        when(value){"Rotate 90°"->rotation=(rotation+90)%360;"Rotate 180°"->rotation=(rotation+180)%360;"Rotate 270°"->rotation=(rotation+270)%360;"None"->{rotation=0}}
        applyTransform()
    }
    private fun animateCaption(view:TextView){
        val duration=toolSettings.optInt("text.animation_duration",500).toLong().coerceIn(100L,5000L)
        when(toolSettings.optString("text.animation_in","None")){
            "Fade"->{view.alpha=0f;view.animate().alpha(1f).setDuration(duration).start()}
            "Slide"->{view.translationY=dp(48).toFloat();view.animate().translationY(0f).setDuration(duration).start()}
            "Pop"->{view.scaleX=.65f;view.scaleY=.65f;view.animate().scaleX(1f).scaleY(1f).setDuration(duration).start()}
            "Typewriter"->{view.alpha=.2f;view.animate().alpha(1f).setDuration(duration).start()}
        }
        if(toolSettings.optString("text.animation_loop","None")=="Pulse")view.animate().alpha(.72f).setDuration(duration).withEndAction{view.animate().alpha(1f).setDuration(duration).start()}
    }
    private fun applyOverlayMask(source:Bitmap):Bitmap{
        val mode=toolSettings.optString("overlay.mask","None");if(mode=="None"||mode=="Rectangle")return source
        val result=source.copy(Bitmap.Config.ARGB_8888,true);val w=result.width;val h=result.height;val pixels=IntArray(w*h);result.getPixels(pixels,0,w,0,0,w,h);val feather=toolSettings.optInt("overlay.mask_feather",0).coerceAtLeast(0).toFloat()
        for(y in 0 until h)for(x in 0 until w){val i=y*w+x;val c=pixels[i];val old=Color.alpha(c);val factor=when(mode){"Circle"->{val radius=minOf(w,h)/2f;val distance=kotlin.math.sqrt((x-w/2f)*(x-w/2f)+(y-h/2f)*(y-h/2f));if(feather<=0f)if(distance<=radius)1f else 0f else ((radius-distance)/feather).coerceIn(0f,1f)};"Linear"->{val edge=minOf(x.toFloat(),(w-1-x).toFloat());if(feather<=0f)1f else (edge/feather).coerceIn(0f,1f)};else->1f};pixels[i]=Color.argb((old*factor).toInt(),Color.red(c),Color.green(c),Color.blue(c))}
        result.setPixels(pixels,0,w,0,0,w,h);return result
    }
    private fun applyGreenScreenKey(source:Bitmap):Bitmap{
        val result=source.copy(Bitmap.Config.ARGB_8888,true);val pixels=IntArray(result.width*result.height);result.getPixels(pixels,0,result.width,0,0,result.width,result.height)
        for(i in pixels.indices){val c=pixels[i];val r=Color.red(c);val g=Color.green(c);val b=Color.blue(c);if(g>90&&g>r*1.22&&g>b*1.16)pixels[i]=Color.TRANSPARENT}
        result.setPixels(pixels,0,result.width,0,0,result.width,result.height);return result
    }
    private fun mediaAspectRatio(uri: Uri, fallback: Float): Float {
        val key = uri.toString()
        mediaAspectRatioCache.get(key)?.let { return it }
        val ratio = runCatching {
            if ((resolvedMediaMimeType(uri) ?: "").startsWith("video/")) {
                MediaMetadataRetriever().let { retriever ->
                    try {
                        retriever.setDataSource(this, uri)
                        val width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toFloatOrNull() ?: 0f
                        val height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toFloatOrNull() ?: 0f
                        if (width > 0f && height > 0f) width / height else fallback
                    } finally {
                        retriever.release()
                    }
                }
            } else {
                val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
                if (options.outWidth > 0 && options.outHeight > 0) options.outWidth.toFloat() / options.outHeight.toFloat() else fallback
            }
        }.getOrDefault(fallback)
        if (ratio.isFinite() && ratio > 0f) mediaAspectRatioCache.put(key, ratio)
        return ratio
    }

    private fun buildCanvasBarsOverlay(uri: Uri, outputRatio: Float, outputWidth: Int, outputHeight: Int): BitmapOverlay? {
        val backgroundName = toolSettings.optString("ratio.canvas_background", "Black")
        if (backgroundName.startsWith("Blur ") || backgroundName == "Smart Extend") return null
        val sourceRatio = mediaAspectRatio(uri, outputRatio)
        val bitmap = Bitmap.createBitmap(outputWidth, outputHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val fill = when (backgroundName) {
            "White" -> Color.WHITE
            "Navy" -> 0xff0b1b35.toInt()
            "Purple" -> 0xff4c1d95.toInt()
            "Gray" -> 0xff52525b.toInt()
            "Green" -> 0xff14532d.toInt()
            else -> Color.BLACK
        }
        canvas.drawColor(fill)
        if (backgroundName == "Gradient 1" || backgroundName == "Gradient 2") {
            val colors = if (backgroundName == "Gradient 1") intArrayOf(0xff172554.toInt(), 0xff0f766e.toInt()) else intArrayOf(0xff3b0764.toInt(), 0xffbe185d.toInt())
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = android.graphics.LinearGradient(0f, 0f, outputWidth.toFloat(), outputHeight.toFloat(), colors, null, Shader.TileMode.CLAMP) }
            canvas.drawRect(0f, 0f, outputWidth.toFloat(), outputHeight.toFloat(), paint)
        }
        if (backgroundName == "Custom Image") {
            val raw = toolSettings.optString("ratio.custom_background", "")
            val custom = raw.takeIf { it.isNotBlank() }?.let { value ->
                runCatching { decodeBitmapBounded(Uri.parse(value), 2048) }.getOrNull()
            }
            if (custom != null) {
                val scale = maxOf(outputWidth.toFloat() / custom.width, outputHeight.toFloat() / custom.height)
                val drawW = custom.width * scale
                val drawH = custom.height * scale
                val dst = android.graphics.RectF((outputWidth - drawW) / 2f, (outputHeight - drawH) / 2f, (outputWidth + drawW) / 2f, (outputHeight + drawH) / 2f)
                canvas.drawBitmap(custom, null, dst, Paint(Paint.FILTER_BITMAP_FLAG))
                custom.recycle()
            }
        }
        val left: Float
        val top: Float
        val right: Float
        val bottom: Float
        if (sourceRatio > outputRatio) {
            val shownHeight = outputWidth / sourceRatio
            left = 0f; right = outputWidth.toFloat()
            top = (outputHeight - shownHeight) / 2f; bottom = top + shownHeight
        } else {
            val shownWidth = outputHeight * sourceRatio
            top = 0f; bottom = outputHeight.toFloat()
            left = (outputWidth - shownWidth) / 2f; right = left + shownWidth
        }
        val clear = Paint().apply { xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.CLEAR) }
        canvas.drawRect(left, top, right, bottom, clear)
        val settings = StaticOverlaySettings.Builder().setScale(1f, 1f).setOverlayFrameAnchor(0.5f, 0.5f).build()
        return BitmapOverlay.createStaticBitmapOverlay(bitmap, settings)
    }

    private fun applyCanvasBackground(){
        val v=toolSettings.optString("ratio.canvas_background","Black")
        val target=canvasContainer?:return
        when(v){
            "White"->target.setBackgroundColor(Color.WHITE)
            "Gradient 1"->target.background=GradientDrawable(GradientDrawable.Orientation.TL_BR,intArrayOf(0xff172554.toInt(),0xff0f766e.toInt()))
            "Gradient 2"->target.background=GradientDrawable(GradientDrawable.Orientation.TL_BR,intArrayOf(0xff3b0764.toInt(),0xffbe185d.toInt()))
            "Navy"->target.setBackgroundColor(0xff0b1b35.toInt())
            "Purple"->target.setBackgroundColor(0xff4c1d95.toInt())
            "Gray"->target.setBackgroundColor(0xff52525b.toInt())
            "Green"->target.setBackgroundColor(0xff14532d.toInt())
            "Custom Image"->{val raw=toolSettings.optString("ratio.custom_background","");if(raw.isNotBlank()){val bitmap=runCatching{decodeBitmapBounded(Uri.parse(raw),1280)}.getOrNull();if(bitmap!=null)target.background=android.graphics.drawable.BitmapDrawable(resources,bitmap)}}
            else->target.setBackgroundColor(Color.BLACK)
        }
    }
    private fun numericStepper(title:String,key:String,initial:Int,min:Int,max:Int,unit:String,pills:List<Int>):View{
        val box=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(0,dp(4),0,dp(4))}
        fun display(v:Int)=if(key=="speed.speed")String.format(java.util.Locale.US,"%.1fx",v/100f) else v.toString()+unit
        fun parse(raw:String):Int?=raw.toFloatOrNull()?.let{if(key=="speed.speed")(it*100f).toInt() else it.toInt()}
        box.addView(label(title,12,Color.WHITE),lp(-1,dp(24)));var stepSize=pills.first()
        lateinit var readout:Button
        readout=button(display(toolSettings.optInt(key,initial)),title+" "+display(toolSettings.optInt(key,initial))+"; tap to enter exact value"){
            val field=EditText(this).apply{inputType=InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_SIGNED or InputType.TYPE_NUMBER_FLAG_DECIMAL;setText(if(key=="speed.speed")String.format(java.util.Locale.US,"%.1f",toolSettings.optInt(key,initial)/100f) else toolSettings.optInt(key,initial).toString());selectAll()}
            AlertDialog.Builder(this).setTitle("Set "+title).setView(field).setNegativeButton("Cancel",null).setPositiveButton("Apply"){_,_->parse(field.text.toString())?.let{v->val n=v.coerceIn(min,max);putSetting(key,n);readout.text=display(n);readout.contentDescription=title+" "+display(n);announce(title+" "+display(n))}}.show()
        }
        fun update(delta:Int){val n=(toolSettings.optInt(key,initial)+delta).coerceIn(min,max);putSetting(key,n);readout.text=display(n);readout.contentDescription=title+" "+display(n);announce(title+" "+display(n))}
        val row=buildStepperRow(title,readout,stepSize.toString()+unit,{update(-stepSize)},{update(stepSize)})
        box.addView(row,lp(-1,dp(54)));val steps=LinearLayout(this).apply{gravity=Gravity.CENTER_VERTICAL};steps.addView(label("Step",10,Color.LTGRAY),lp(dp(42),dp(48)))
        pills.forEach{amount->steps.addView(button(if(amount==stepSize)"✓ "+amount else amount.toString(),"Set step "+amount){stepSize=amount;updateStepperRowDescriptions(row,title,stepSize.toString()+unit);for(i in 1 until steps.childCount)(steps.getChildAt(i) as Button).text=if(pills[i-1]==stepSize)"✓ "+stepSize else pills[i-1].toString();announce(title+" step "+amount)},LinearLayout.LayoutParams(0,dp(48),1f))}
        box.addView(steps,lp(-1,dp(50)));return box
    }
    private fun choiceControl(title:String,key:String,options:List<String>):View{
        val group=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL};group.addView(label(title,12,Color.WHITE),lp(-1,dp(24)));val row=LinearLayout(this).apply{gravity=Gravity.CENTER_VERTICAL}
        options.forEach{v->row.addView(button(if(toolSettings.optString(key,options.first())==v)"✓ "+v else v,"Choose "+title+" "+v){putSetting(key,v);if(key=="fx.transition")previewTransition(v);announce(title+" "+v+" selected");openTool(activeToolName)},LinearLayout.LayoutParams(dp(112),dp(48)))}
        group.addView(HorizontalScrollView(this).apply{isHorizontalScrollBarEnabled=false;addView(row)},lp(-1,dp(52)));return group
    }
    private fun toggleControl(title:String,key:String):View{val on=toolSettings.optBoolean(key,false);return button((if(on)"ON " else "OFF ")+title,"Toggle "+title){putSetting(key,!toolSettings.optBoolean(key,false));openTool(activeToolName);announce(title+" toggled")}.apply{minHeight=dp(48)}}
    private fun segmentTransitionKey(mediaIndex: Int, boundaryMs: Long) =
        TransitionBoundarySettings.splitKey(mediaIndex, boundaryMs)

    private fun transitionBoundaryDurationMs(boundaryKey: String, transition: JSONObject?): Long {
        val durationKey = TransitionBoundarySettings.durationSettingKey(boundaryKey)
        val override = if (toolSettings.has(durationKey)) toolSettings.optLong(durationKey) else null
        val stored = if (transition?.has("durationMs") == true) transition.optLong("durationMs") else null
        return TransitionBoundarySettings.resolveDurationMs(
            override,
            stored,
            toolSettings.optLong("edit.auto_transition_duration", 250L)
        )
    }

    private fun addAutoTransitionControls(panel: LinearLayout) {
        panel.addView(button("▶  AUTO TRANSITION", "Automatically analyze and apply suitable transitions at every clip and split boundary") {
            if (autoTransitionCategory == "all") {
                AlertDialog.Builder(this)
                    .setTitle("Auto Transition")
                    .setMessage("Apply suitable transitions from all categories to every eligible clip and split boundary?")
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton("OK") { _, _ -> analyzeAndApplyAutoTransitions(false, "all") }
                    .show()
            } else {
                analyzeAndApplyAutoTransitions(false, autoTransitionCategory)
            }
        }, lp(-1, dp(54)))
        panel.addView(label("Choose a category, or leave All selected to use suitable transitions from every category.", 11, Color.LTGRAY), lp(-1, dp(42)))
        val categoryScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        val categoryRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        (listOf(TransitionCatalog.Category("all", "All")) + TransitionCatalog.categories).forEach { category ->
            categoryRow.addView(button(
                if (autoTransitionCategory == category.id) "✓ ${category.title}" else category.title,
                "Select ${category.title} for automatic transitions"
            ) {
                autoTransitionCategory = category.id
                openTool("Transition")
            }, LinearLayout.LayoutParams(-2, dp(44)).apply { setMargins(dp(3), 0, dp(3), 0) })
        }
        categoryScroll.addView(categoryRow)
        panel.addView(categoryScroll, lp(-1, dp(50)))
        panel.addView(button("Regenerate Auto Transitions", "Reanalyze boundaries while preserving manual choices") {
            analyzeAndApplyAutoTransitions(true, autoTransitionCategory)
        }, lp(-1, dp(46)))
        panel.addView(numericStepper("Default Auto Transition Duration", "edit.auto_transition_duration", 250, 50, 3000, "ms", listOf(100, 200, 250, 500)))
        val transitions = toolSettings.optJSONObject("edit.auto_transitions") ?: JSONObject()
        var boundaryCount = 0
        previewMediaUris.forEachIndexed { mediaIndex, _ ->
            if (mediaIndex < previewMediaUris.lastIndex) {
                val key = TransitionBoundarySettings.clipKey(mediaIndex)
                val current = AutoTransitionSuggestion.normalize(transitions.optJSONObject(key)?.optString("name", "Fade"))
                panel.addView(label("Clip ${mediaIndex + 1} → Clip ${mediaIndex + 2} · $current", 12, Color.WHITE), lp(-1, dp(28)))
                val choices = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
                listOf("Fade", "Slide", "Zoom", "Flash").forEach { choice ->
                    choices.addView(button(if (current == choice) "✓ $choice" else choice, "Set transition between clip ${mediaIndex + 1} and ${mediaIndex + 2} to $choice") {
                        setAutoTransitionForBoundary(key, "Clip ${mediaIndex + 1} to ${mediaIndex + 2}", choice)
                    }, LinearLayout.LayoutParams(dp(104), dp(44)).apply { setMargins(dp(2), 0, dp(2), 0) })
                }
                panel.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(choices) }, lp(-1, dp(48)))
                panel.addView(button("Browse 400 transitions", "Search and choose a transition from five categories") {
                    showTransitionCatalogPicker(key, "Clip ${mediaIndex + 1} to ${mediaIndex + 2}", current)
                }, lp(-1, dp(44)))
                panel.addView(numericStepper("Clip boundary duration", TransitionBoundarySettings.durationSettingKey(key), transitionBoundaryDurationMs(key, transitions.optJSONObject(key)).toInt(), 50, 3000, "ms", listOf(50, 100, 200, 250, 500)), lp(-1, dp(112)))
                boundaryCount++
            }
        }
        previewMediaUris.forEachIndexed { mediaIndex, uri ->
            val raw = uri.toString()
            val isVideo = (resolvedMediaMimeType(uri) ?: "").startsWith("video/")
            if (isVideo) {
                val duration = mediaDurationMs(uri).toLong().coerceAtLeast(1L)
                val trim = clipTrimFor(mediaIndex, duration)
                clipSplits[clipStateKey(mediaIndex)].orEmpty().filter { it > trim.startMs && it < trim.endMs }.distinct().sorted().forEach { splitMs ->
                    val key = segmentTransitionKey(mediaIndex, splitMs)
                    val current = AutoTransitionSuggestion.normalize(transitions.optJSONObject(key)?.optString("name", "Fade"))
                    panel.addView(label("Clip ${mediaIndex + 1} split at ${clock(splitMs)} · $current", 12, Color.WHITE), lp(-1, dp(28)))
                    val choices = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
                    listOf("Fade", "Slide", "Zoom", "Flash").forEach { choice ->
                        choices.addView(button(if (current == choice) "✓ $choice" else choice, "Set transition at clip ${mediaIndex + 1} split ${clock(splitMs)} to $choice") {
                            setAutoTransitionForBoundary(key, "Clip ${mediaIndex + 1} split at ${clock(splitMs)}", choice)
                        }, LinearLayout.LayoutParams(dp(104), dp(44)).apply { setMargins(dp(2), 0, dp(2), 0) })
                    }
                    panel.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(choices) }, lp(-1, dp(48)))
                    panel.addView(button("Browse 400 transitions", "Search and choose a transition from five categories") {
                        showTransitionCatalogPicker(key, "Clip ${mediaIndex + 1} split at ${clock(splitMs)}", current)
                    }, lp(-1, dp(44)))
                    panel.addView(numericStepper("Split boundary duration", TransitionBoundarySettings.durationSettingKey(key), transitionBoundaryDurationMs(key, transitions.optJSONObject(key)).toInt(), 50, 3000, "ms", listOf(50, 100, 200, 250, 500)), lp(-1, dp(112)))
                    boundaryCount++
                }
            }
        }
        if (boundaryCount == 0) panel.addView(label("Add at least one clip boundary or split point to set transitions.", 12, Color.LTGRAY))
        panel.addView(label("Manual changes affect only the selected boundary. All other automatic and manual transitions remain unchanged.", 11, Color.LTGRAY))
    }

    private fun showTransitionCatalogPicker(boundaryKey: String, description: String, currentName: String) {
        var selectedCategory = "all"
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(8))
        }
        val search = EditText(this).apply {
            hint = "Search 400 transitions"
            setSingleLine(true)
            inputType = InputType.TYPE_CLASS_TEXT
            contentDescription = "Search transition catalog"
        }
        content.addView(search, lp(-1, dp(48)))
        val categoryScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        val categoryRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        categoryScroll.addView(categoryRow)
        content.addView(categoryScroll, lp(-1, dp(48)))
        val results = android.widget.GridLayout(this).apply { columnCount = 3; useDefaultMargins = false }
        val resultsScroll = ScrollView(this).apply { addView(results) }
        content.addView(resultsScroll, LinearLayout.LayoutParams(-1, dp(360)))
        lateinit var dialog: AlertDialog
        lateinit var renderResults: () -> Unit
        var visibleResultLimit = 60
        fun renderCategories() {
            categoryRow.removeAllViews()
            val options = listOf(TransitionCatalog.Category("all", "All")) + TransitionCatalog.categories
            options.forEach { category ->
                categoryRow.addView(button(
                    if (selectedCategory == category.id) "✓ ${category.title}" else category.title,
                    "Filter transitions by ${category.title}"
                ) {
                    selectedCategory = category.id
                    renderCategories()
                    renderResults()
                }.apply {
                    setTextColor(Color.WHITE)
                    isSelected = selectedCategory == category.id
                    background = GradientDrawable().apply {
                        cornerRadius = dp(10).toFloat()
                        setColor(if (isSelected) 0xff176b48.toInt() else 0xff202020.toInt())
                        setStroke(dp(1), if (isSelected) 0xff55d69a.toInt() else 0xff484848.toInt())
                    }
                }, LinearLayout.LayoutParams(-2, dp(42)).apply { setMargins(dp(2), 0, dp(2), 0) })
            }
        }
        renderResults = {
            results.removeAllViews()
            val matches = TransitionCatalog.search(search.text?.toString().orEmpty(), selectedCategory)
            matches.take(visibleResultLimit).forEach { definition ->
                results.addView(button(
                    (if (definition.name == currentName) "✓ " else "") + "◧ ⇢ ◨\n" + definition.name,
                    "Use ${definition.name} at $description"
                ) {
                    dialog.dismiss()
                    setAutoTransitionForBoundary(boundaryKey, description, definition.name)
                }.apply {
                    gravity = Gravity.CENTER
                    textSize = 11f
                    maxLines = 3
                    setTextColor(Color.WHITE)
                    background = GradientDrawable().apply {
                        cornerRadius = dp(12).toFloat()
                        setColor(if (definition.name == currentName) 0xff343b3d.toInt() else 0xff252525.toInt())
                        setStroke(dp(if (definition.name == currentName) 2 else 1), if (definition.name == currentName) 0xff20c5d5.toInt() else 0xff484848.toInt())
                    }
                }, android.widget.GridLayout.LayoutParams().apply {
                    width = 0
                    height = dp(104)
                    columnSpec = android.widget.GridLayout.spec(android.widget.GridLayout.UNDEFINED, 1f)
                    setMargins(dp(3), dp(4), dp(3), dp(4))
                })
            }
            val status = if (matches.size > visibleResultLimit) "Showing $visibleResultLimit of ${matches.size} matches." else "${matches.size} transitions found."
            results.addView(label(status, 11, Color.LTGRAY), android.widget.GridLayout.LayoutParams().apply {
                width = -1
                height = dp(32)
                columnSpec = android.widget.GridLayout.spec(0, 3)
            })
            if (matches.size > visibleResultLimit) {
                results.addView(button("Load more transitions", "Show more matching transitions") {
                    visibleResultLimit = (visibleResultLimit + 60).coerceAtMost(matches.size)
                    renderResults()
                }, android.widget.GridLayout.LayoutParams().apply {
                    width = -1
                    height = dp(48)
                    columnSpec = android.widget.GridLayout.spec(0, 3)
                    setMargins(dp(3), dp(6), dp(3), dp(6))
                })
            }
        }
        search.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                visibleResultLimit = 60
                renderResults()
            }
            override fun afterTextChanged(s: android.text.Editable?) = Unit
        })
        renderCategories()
        renderResults()
        dialog = AlertDialog.Builder(this)
            .setTitle("Transition Library · 400")
            .setView(content)
            .setNegativeButton("Close", null)
            .create()
        dialog.show()
    }

    private fun setAutoTransitionForBoundary(boundaryKey: String, description: String, name: String) {
        val transitions = toolSettings.optJSONObject("edit.auto_transitions") ?: JSONObject()
        saveSnapshot()
        val existing = transitions.optJSONObject(boundaryKey) ?: JSONObject()
        val normalizedName = AutoTransitionSuggestion.normalize(name)
        val definition = TransitionCatalog.find(normalizedName)
        existing.put("name", normalizedName)
        definition?.let { existing.put("transitionId", it.id).put("categoryId", it.categoryId) }
        existing.put("durationMs", transitionBoundaryDurationMs(boundaryKey, existing).toInt())
        existing.put("source", "manual")
        transitions.put(boundaryKey, existing)
        toolSettings.put("edit.auto_transitions", transitions)
        saveDraft()
        announce("Transition at $description set to $normalizedName. Other transitions were kept.")
        openTool("Auto Transitions")
    }

    private fun transitionFrame(uri: Uri, atEnd: Boolean, atTimeMs: Long? = null, clipIndex: Int? = null): Bitmap? {
        val raw = uri.toString()
        val maxEdge = ProjectScalePolicy.transitionFrameMaxEdge(previewMediaUris.size)
        val type = resolvedMediaMimeType(uri) ?: ""
        if (type.startsWith("image/")) {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            val sample = BitmapDecodeSizing.inSampleSize(bounds.outWidth, bounds.outHeight, maxEdge)
            val options = BitmapFactory.Options().apply { inSampleSize = sample }
            return contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
        }
        if (!type.startsWith("video/")) return null
        val duration = mediaDurationMs(uri).toLong().coerceAtLeast(1L)
        val trim = (clipIndex ?: previewMediaUris.indexOf(uri)).takeIf { it in previewMediaUris.indices }?.let { clipTrims[clipStateKey(it)] }
        val startMs = (trim?.startMs?.toLong() ?: 0L).coerceAtLeast(0L)
        val endMs = (trim?.endMs?.toLong()?.takeIf { it > startMs } ?: duration).coerceAtMost(duration)
        val frameMs = atTimeMs?.coerceIn(startMs, (endMs - 1L).coerceAtLeast(startMs)) ?: if (atEnd) (endMs - 120L).coerceAtLeast(startMs) else (startMs + 120L).coerceAtMost(endMs - 1L)
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(this, uri)
            val sourceWidth = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                ?.toIntOrNull()?.takeIf { it > 0 } ?: 512
            val sourceHeight = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                ?.toIntOrNull()?.takeIf { it > 0 } ?: 512
            val rotation = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)
                ?.toIntOrNull() ?: 0
            val width = if (rotation == 90 || rotation == 270) sourceHeight else sourceWidth
            val height = if (rotation == 90 || rotation == 270) sourceWidth else sourceHeight
            val scale = minOf(1f, maxEdge.toFloat() / maxOf(width, height).toFloat())
            retriever.getScaledFrameAtTime(
                frameMs * 1000L,
                MediaMetadataRetriever.OPTION_CLOSEST,
                (width * scale).toInt().coerceAtLeast(1),
                (height * scale).toInt().coerceAtLeast(1)
            )
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun transitionFrameDifference(left: Bitmap?, right: Bitmap?, recycleFrames: Boolean = true): AutoTransitionSuggestion.VisualMetrics? {
        if (left == null || right == null) {
            if (recycleFrames) { left?.recycle(); right?.recycle() }
            return null
        }
        val rowChanges = FloatArray(8)
        val columnChanges = FloatArray(8)
        var luminanceDifference = 0f
        var colorDifference = 0f
        var centerChange = 0f
        var edgeChange = 0f
        var centerCount = 0
        var edgeCount = 0
        var count = 0
        for (row in 0 until 8) for (column in 0 until 8) {
            val x1 = (column * left.width / 8).coerceIn(0, left.width - 1)
            val y1 = (row * left.height / 8).coerceIn(0, left.height - 1)
            val x2 = (column * right.width / 8).coerceIn(0, right.width - 1)
            val y2 = (row * right.height / 8).coerceIn(0, right.height - 1)
            val a = left.getPixel(x1, y1)
            val b = right.getPixel(x2, y2)
            val la = (0.2126f * Color.red(a) + 0.7152f * Color.green(a) + 0.0722f * Color.blue(a)) / 255f
            val lb = (0.2126f * Color.red(b) + 0.7152f * Color.green(b) + 0.0722f * Color.blue(b)) / 255f
            val delta = kotlin.math.abs(la - lb)
            luminanceDifference += delta
            colorDifference += (kotlin.math.abs(Color.red(a) - Color.red(b)) + kotlin.math.abs(Color.green(a) - Color.green(b)) + kotlin.math.abs(Color.blue(a) - Color.blue(b))) / 765f
            rowChanges[row] += delta
            columnChanges[column] += delta
            if (row in 2..5 && column in 2..5) { centerChange += delta; centerCount++ }
            else { edgeChange += delta; edgeCount++ }
            count++
        }
        if (recycleFrames) { left.recycle(); right.recycle() }
        return AutoTransitionSuggestion.VisualMetrics(
            luminanceDifference = luminanceDifference / count,
            colorDifference = colorDifference / count,
            horizontalChange = columnChanges.maxOrNull()?.div(8f) ?: 0f,
            verticalChange = rowChanges.maxOrNull()?.div(8f) ?: 0f,
            centerChange = centerChange / centerCount.coerceAtLeast(1),
            edgeChange = edgeChange / edgeCount.coerceAtLeast(1)
        )
    }

    private fun analyzeAndApplyAutoTransitions(regenerate: Boolean, categoryId: String = "all") {
        if (!hasMemoryHeadroom("Auto Transitions")) return
        if (!HeavyProcessingPolicy.mayStartAnotherOperation(
                activeAutoTransitions, activeAutoMotion, activeTransformer != null, activeDenoiseTransformer != null,
                audioNormalizationInProgress, backgroundRemovalInProgress, autoReframeThread != null || autoKeyframeThread != null
            )) { announce("Another media processing operation is already running."); return }
        val mediaSnapshot = previewMediaUris.toList()
        if (mediaSnapshot.isEmpty()) {
            announce("Import at least one clip before applying transitions.")
            return
        }
        pausePreviewForHeavyProcessing()
        data class BoundaryTask(
            val key: String,
            val description: String,
            val leftUri: Uri,
            val rightUri: Uri,
            val leftIndex: Int,
            val rightIndex: Int,
            val leftTimeMs: Long?,
            val rightTimeMs: Long?,
            val leftAtEnd: Boolean,
            val rightAtEnd: Boolean
        )
        val tasks = ArrayList<BoundaryTask>()
        mediaSnapshot.forEachIndexed { index, uri ->
            if (index < mediaSnapshot.lastIndex) {
                tasks.add(BoundaryTask(index.toString(), "Clip ${index + 1} to ${index + 2}", uri, mediaSnapshot[index + 1], index, index + 1, null, null, true, false))
            }
            val raw = uri.toString()
            if ((resolvedMediaMimeType(uri) ?: "").startsWith("video/")) {
                val duration = mediaDurationMs(uri).toLong().coerceAtLeast(1L)
                val trim = clipTrimFor(index, duration)
                clipSplits[clipStateKey(index)].orEmpty().filter { it > trim.startMs && it < trim.endMs }.distinct().sorted().forEach { splitMs ->
                    val key = segmentTransitionKey(index, splitMs)
                    val splitTimeMs = splitMs.toLong()
                    tasks.add(BoundaryTask(key, "Clip ${index + 1} split at ${clock(splitMs)}", uri, uri, index, index,
                        (splitTimeMs - 120L).coerceAtLeast(trim.startMs.toLong()), (splitTimeMs + 120L).coerceAtMost(trim.endMs.toLong() - 1L), false, false))
                }
            }
        }
        if (tasks.isEmpty()) {
            announce("Add another clip or split a video clip before applying transitions.")
            return
        }
        activeAutoTransitions = true
        val asyncToken = editorAsyncGuard.begin()
        announce(if (regenerate) "Regenerating transitions at every clip and split boundary." else "Analyzing every clip and split boundary.")
        val previous = runCatching { JSONObject(toolSettings.optJSONObject("edit.auto_transitions")?.toString() ?: "{}") }.getOrDefault(JSONObject())
        val durationMs = toolSettings.optInt("edit.auto_transition_duration", 250).coerceIn(50, 3000)
        val boundaryDurationOverrides = tasks.associate { task ->
            val settingKey = TransitionBoundarySettings.durationSettingKey(task.key)
            task.key to if (toolSettings.has(settingKey)) toolSettings.optLong(settingKey) else null
        }
        val progress = ProgressDialog(this).apply {
            setTitle("Auto Transitions")
            setMessage("Analyzing boundaries · 0%")
            setProgressStyle(ProgressDialog.STYLE_HORIZONTAL)
            max = 100
            this.progress = 0
            setCancelable(false)
            show()
        }
        autoTransitionsDialog = progress
        Thread {
            try {
                val generated = JSONObject()
                val iterator = previous.keys()
                while (iterator.hasNext()) {
                    val key = iterator.next()
                    val entry = previous.optJSONObject(key)
                    if (TransitionBoundarySettings.isManualOverride(entry?.optString("source"))) generated.put(key, JSONObject(entry.toString()))
                }
                val progressBatchSize = ProjectScalePolicy.analysisBatchSize(tasks.size)
                tasks.forEachIndexed { taskIndex, task ->
                    if (!editorAsyncGuard.isCurrent(asyncToken)) return@Thread
                    if (TransitionBoundarySettings.shouldRegenerateBoundary(generated.optJSONObject(task.key)?.optString("source"))) {
                        val left = runCatching { transitionFrame(task.leftUri, task.leftAtEnd, task.leftTimeMs, task.leftIndex) }.getOrNull()
                        val right = try {
                            transitionFrame(task.rightUri, task.rightAtEnd, task.rightTimeMs, task.rightIndex)
                        } catch (error: Exception) {
                            left?.recycle()
                            null
                        }
                        val metric = transitionFrameDifference(left, right)
                        val suggestion = metric?.let { AutoTransitionSuggestion.suggest(it, categoryId) } ?: TransitionCatalog.recommend(null, categoryId).name
                        val result = JSONObject()
                            .put("name", suggestion)
                            // Duration is reconciled on the UI thread at commit time so changes
                            // made while analysis is running are not overwritten by this snapshot.
                            .put("durationMs", durationMs)
                            .put("source", "auto")
                            .put("categoryId", categoryId)
                            .put("analysisAvailable", metric != null)
                        metric?.let {
                            result.put("luminanceDifference", it.luminanceDifference.toDouble())
                            result.put("colorDifference", it.colorDifference.toDouble())
                            result.put("horizontalChange", it.horizontalChange.toDouble())
                            result.put("verticalChange", it.verticalChange.toDouble())
                            result.put("centerChange", it.centerChange.toDouble())
                            result.put("edgeChange", it.edgeChange.toDouble())
                        }
                        generated.put(task.key, result)
                    }
                    if ((taskIndex + 1) % progressBatchSize == 0 || taskIndex == tasks.lastIndex) {
                        val overall = (((taskIndex + 1f) / tasks.size) * 100f).toInt().coerceIn(0, 100)
                        runOnUiThread {
                            if (!editorAsyncGuard.isCurrent(asyncToken) || isFinishing || isDestroyed) return@runOnUiThread
                            if (progress.isShowing) {
                                progress.progress = overall
                                progress.setMessage("Analyzing boundaries · $overall%")
                            }
                        }
                    }
                }
                runOnUiThread {
                    if (!editorAsyncGuard.isCurrent(asyncToken) || isFinishing || isDestroyed) return@runOnUiThread
                    activeAutoTransitions = false
                    if (progress.isShowing) progress.dismiss()
                    autoTransitionsDialog = null
                    if (mediaSnapshot != previewMediaUris) {
                        announce("Media order changed during analysis. Existing transition settings were kept; run analysis again.")
                        return@runOnUiThread
                    }
                    // Merge the latest manual choices, not only the choices present when
                    // analysis began. This prevents a late manual edit from being lost.
                    val latestTransitions = runCatching {
                        JSONObject(toolSettings.optJSONObject("edit.auto_transitions")?.toString() ?: "{}")
                    }.getOrDefault(JSONObject())
                    val latestIterator = latestTransitions.keys()
                    while (latestIterator.hasNext()) {
                        val key = latestIterator.next()
                        val entry = latestTransitions.optJSONObject(key)
                        if (TransitionBoundarySettings.isManualOverride(entry?.optString("source"))) {
                            generated.put(key, JSONObject(entry.toString()))
                        }
                    }
                    val latestDefaultDuration = toolSettings.optLong("edit.auto_transition_duration", durationMs.toLong())
                    tasks.forEach { task ->
                        val settingKey = TransitionBoundarySettings.durationSettingKey(task.key)
                        val latestOverride = if (toolSettings.has(settingKey)) {
                            toolSettings.optLong(settingKey)
                        } else {
                            boundaryDurationOverrides[task.key]
                        }
                        generated.optJSONObject(task.key)?.put(
                            "durationMs",
                            TransitionBoundarySettings.regeneratedDurationMs(latestOverride, latestDefaultDuration).toInt()
                        )
                    }
                    saveSnapshot()
                    toolSettings.put("edit.auto_transitions", generated)
                    saveDraft()
                    announce("Auto Transitions complete. ${tasks.size} clip and split boundaries processed. Manual choices and duration settings were preserved.")
                    openTool("Transition")
                }
            } catch (error: Exception) {
                runOnUiThread {
                    if (!editorAsyncGuard.isCurrent(asyncToken) || isFinishing || isDestroyed) return@runOnUiThread
                    activeAutoTransitions = false
                    if (progress.isShowing) progress.dismiss()
                    autoTransitionsDialog = null
                    if (!isFinishing && !isDestroyed) announce("Auto Transitions failed: " + (error.message ?: "boundary comparison error"))
                }
            }
        }.start()
    }

    private fun addPresetGallery(
        panel: LinearLayout,
        entries: List<Pair<String, String>>,
        selectedName: String,
        searchHint: String,
        onSelect: (String) -> Unit
    ) {
        val search = EditText(this).apply {
            hint = searchHint
            setSingleLine(true)
            textSize = 14f
            setTextColor(Color.WHITE)
            setHintTextColor(Color.LTGRAY)
            setPadding(dp(14), 0, dp(14), 0)
            background = GradientDrawable().apply {
                cornerRadius = dp(12).toFloat()
                setColor(0xff343434.toInt())
            }
            contentDescription = searchHint
        }
        panel.addView(search, lp(-1, dp(54)))
        val grid = android.widget.GridLayout(this).apply {
            columnCount = 3
            useDefaultMargins = false
            alignmentMode = android.widget.GridLayout.ALIGN_MARGINS
        }
        val scroll = ScrollView(this).apply { isFillViewport = false; addView(grid) }
        panel.addView(scroll, lp(-1, dp(300)))
        fun render(query: String) {
            grid.removeAllViews()
            val filtered = entries.filter { it.first.contains(query, true) || it.second.contains(query, true) }
            filtered.forEach { (name, category) ->
                val chosen = name == selectedName
                val tile = button((if (chosen) "✓ " else "") + "✧\n" + name,
                    "Select $name, category $category") { onSelect(name) }.apply {
                    textSize = 12f
                    maxLines = 3
                    gravity = Gravity.CENTER
                    setPadding(dp(4), dp(5), dp(4), dp(5))
                    background = GradientDrawable().apply {
                        cornerRadius = dp(12).toFloat()
                        setColor(if (chosen) 0xff343b3d.toInt() else 0xff252525.toInt())
                        setStroke(dp(if (chosen) 2 else 1), if (chosen) 0xff20c5d5.toInt() else 0xff484848.toInt())
                    }
                }
                grid.addView(tile, android.widget.GridLayout.LayoutParams().apply {
                    width = 0
                    height = dp(104)
                    columnSpec = android.widget.GridLayout.spec(android.widget.GridLayout.UNDEFINED, 1f)
                    setMargins(dp(3), dp(4), dp(3), dp(4))
                })
            }
            if (filtered.isEmpty()) grid.addView(label("No matching items", 12, Color.LTGRAY))
        }
        render("")
        search.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { render(s?.toString().orEmpty()) }
            override fun afterTextChanged(s: android.text.Editable?) = Unit
        })
    }

    private fun addVideoEffectsControls(panel: LinearLayout) {
        val categoryId = toolSettings.optString("fx.effect_category", "cinematic")
        val selectedCategory = VcsEffectCatalog.categories.firstOrNull { it.id == categoryId }
            ?: VcsEffectCatalog.categories.first()
        panel.addView(label("EFFECT CATEGORIES · REAL-TIME EXPORT RENDERERS", 11, Color.LTGRAY))
        categoryButtons(panel, VcsEffectCatalog.categories.map { it.title }, selectedCategory.title) { title ->
            val category = VcsEffectCatalog.categories.firstOrNull { it.title == title } ?: return@categoryButtons
            toolSettings.put("fx.effect_category", category.id)
            toolSettings.put("fx.effect_page", 0)
            saveDraft()
            openTool("FX")
        }
        val allPresets = VcsEffectCatalog.presetsForCategory(selectedCategory.id)
        val page = toolSettings.optInt("fx.effect_page", 0).coerceIn(0, 9)
        val visiblePresets = allPresets.drop(page * 15).take(15)
        panel.addView(label("${selectedCategory.title.uppercase()} · ${allPresets.size} EFFECTS · PAGE ${page + 1}/10", 11, Color.WHITE))
        val pageControls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        pageControls.addView(button("Previous effects", "Show previous effects page") {
            toolSettings.put("fx.effect_page", (page - 1).coerceAtLeast(0))
            saveDraft()
            openTool("FX")
        }.apply { isEnabled = page > 0; alpha = if (page > 0) 1f else 0.35f },
            LinearLayout.LayoutParams(0, dp(44), 1f))
        pageControls.addView(button("Next effects", "Show next effects page") {
            toolSettings.put("fx.effect_page", (page + 1).coerceAtMost(9))
            saveDraft()
            openTool("FX")
        }.apply { isEnabled = page < 9; alpha = if (page < 9) 1f else 0.35f },
            LinearLayout.LayoutParams(0, dp(44), 1f))
        panel.addView(pageControls, lp(-1, dp(48)))
        addPresetGallery(
            panel,
            visiblePresets.map { it.name to selectedCategory.title },
            previewEffectId?.let { VcsEffectCatalog.find(it)?.name } ?: VcsEffectCatalog.find(toolSettings.optString("fx.effect_id", ""))?.name.orEmpty(),
            "Search video effects"
        ) { name ->
            val preset = visiblePresets.firstOrNull { it.name == name } ?: return@addPresetGallery
            previewEffectId = preset.id
            toolSettings.put("fx.effect_category", selectedCategory.id)
            updatePreviewOverlays()
            announce("Previewing ${preset.name}. Project settings are unchanged.")
            openTool("FX")
        }
        panel.addView(button("Preview Selected Effect", "Preview selected effect without applying it") {
            val id = previewEffectId ?: toolSettings.optString("fx.effect_id", "")
            if (VcsEffectCatalog.find(id) == null) {
                announce("Select an effect first.")
            } else {
                previewEffectId = id
                updatePreviewOverlays()
                announce("Effect preview active. Project is unchanged.")
            }
        }, lp(-1, dp(44)))
        panel.addView(button("Apply Selected Effect", "Save the previewed effect to the project and export") {
            val id = previewEffectId
            if (id.isNullOrBlank() || VcsEffectCatalog.find(id) == null) {
                announce("Preview an effect before applying it.")
            } else {
                saveSnapshot()
                toolSettings.put("fx.effect_id", id)
                toolSettings.put("fx.effect_category", selectedCategory.id)
                previewEffectId = null
                saveDraft()
                updatePreviewOverlays()
                announce("Effect applied to the project and export.")
                openTool("FX")
            }
        }, lp(-1, dp(44)))
        val selectedMediaRaw = previewMediaUris.getOrNull(currentPreviewIndex)?.toString()
        panel.addView(button("Apply to Selected Clip", "Apply the previewed effect only to the current clip") {
            val id = previewEffectId
            if (selectedMediaRaw.isNullOrBlank() || id.isNullOrBlank() || VcsEffectCatalog.find(id) == null) {
                announce("Select a clip and preview an effect first.")
            } else {
                saveSnapshot()
                toolSettings.put("fx.effect.clip." + selectedMediaRaw.hashCode(), id)
                previewEffectId = null
                saveDraft()
                updatePreviewOverlays()
                announce("Effect applied to the selected clip.")
                openTool("FX")
            }
        }, lp(-1, dp(44)))
        panel.addView(button("Clear Selected Clip Effect", "Remove catalog effect from the current clip only") {
            if (selectedMediaRaw.isNullOrBlank()) announce("Select a clip first.") else {
                saveSnapshot()
                toolSettings.remove("fx.effect.clip." + selectedMediaRaw.hashCode())
                previewEffectId = null
                saveDraft()
                updatePreviewOverlays()
                announce("Selected clip effect cleared.")
                openTool("FX")
            }
        }, lp(-1, dp(44)))
        val pageRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        pageRow.addView(button("Previous", "Previous effects page") {
            toolSettings.put("fx.effect_page", (page - 1).coerceAtLeast(0))
            saveDraft()
            openTool("FX")
        }, LinearLayout.LayoutParams(0, dp(42), 1f))
        pageRow.addView(button("Next", "Next effects page") {
            toolSettings.put("fx.effect_page", (page + 1).coerceAtMost(9))
            saveDraft()
            openTool("FX")
        }, LinearLayout.LayoutParams(0, dp(42), 1f))
        panel.addView(pageRow, lp(-1, dp(44)))
        panel.addView(button("Reset Applied Effect", "Remove the selected catalog effect") {
            saveSnapshot()
            toolSettings.remove("fx.effect_id")
            previewEffectId = null
            saveDraft()
            updatePreviewOverlays()
            announce("Catalog effect removed from project and export.")
            openTool("FX")
        }, lp(-1, dp(44)))
        panel.addView(button("Cancel Effect Preview", "Discard the temporary effect preview") {
            previewEffectId = null
            updatePreviewOverlays()
            announce("Effect preview cancelled.")
            openTool("FX")
        }, lp(-1, dp(42)))
        panel.addView(label(if (Build.VERSION.SDK_INT >= 31) "Preview uses Android GPU render effects. Export uses Media3 render effects." else "Live effect preview requires Android 12 or newer. Export rendering remains available.", 11, Color.LTGRAY))
    }

    private fun addAutoMotionControls(panel: LinearLayout) {
        panel.addView(label("Smart mode analyzes one representative frame from each imported clip and chooses from all six categories. You can also lock one category manually.", 12, Color.LTGRAY), lp(-1, dp(66)))
        val categoryId = toolSettings.optString("edit.auto_motion_category", "auto")
        val smartMode = categoryId == "auto"
        panel.addView(button(if (smartMode) "✓ Smart · All Categories" else "Smart · All Categories", "Automatically choose the most suitable category for each imported clip") {
            putSetting("edit.auto_motion_category", "auto")
            announce("Smart mode will choose from all categories based on image content.")
            fxMode = "Auto Motion"; openTool("FX")
        }, lp(-1, dp(48)))
        AutoMotionProfile.categories.forEach { item ->
            panel.addView(button(if (item.id == categoryId) "✓  " + item.title else item.title, "Lock Auto Motion to " + item.title + " category") {
                putSetting("edit.auto_motion_category", item.id)
                announce(item.title + " selected. Press Start Auto Motion to process the project.")
                fxMode = "Auto Motion"; openTool("FX")
            }, lp(-1, dp(46)))
        }
        val categoryLabel = if (smartMode) "SMART · ALL SIX CATEGORIES" else AutoMotionProfile.categories.firstOrNull { it.id == categoryId }?.title?.uppercase() ?: "DOCUMENTARY"
        panel.addView(label("SELECTED MODE: $categoryLabel · 150 MOTION PRESETS PER CATEGORY", 11, Color.WHITE), lp(-1, dp(48)))
        panel.addView(button("START AUTO MOTION", "Detect scene changes, analyze each scene, and apply a separate category-matched motion profile") {
            analyzeAndApplyAutoMotion(false)
        }, lp(-1, dp(54)))
        val motionMap = toolSettings.optJSONObject("edit.auto_motion_segments") ?: JSONObject()
        panel.addView(label("Applied clip motions: " + motionMap.length(), 12, Color.LTGRAY))
        panel.addView(label("TARGET: EVERY VIDEO SCENE · Separate visual analysis and motion profile per scene; each image is treated as one scene.", 11, Color.LTGRAY))
        panel.addView(button("Regenerate Auto Motion", "Redetect scenes, reanalyze each scene, and regenerate its motion profile") {
            analyzeAndApplyAutoMotion(true)
        }, lp(-1, dp(46)))
        panel.addView(button("Clear Auto Motion", "Remove automatically generated motion without changing transitions") {
            saveSnapshot()
            toolSettings.remove("edit.auto_motion_segments")
            saveDraft()
            announce("Auto Motion cleared. Clip transitions were kept.")
            fxMode = "Auto Motion"; openTool("FX")
        }, lp(-1, dp(44)))
    }

    private fun autoMotionImageLabels(
        labeler: ImageLabeler,
        uri: Uri,
        isVideo: Boolean,
        timestampMs: Long
    ): List<AutoMotionVisualClassifier.Label> {
        val bitmap = if (isVideo) {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(this, uri)
                val sourceWidth = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                    ?.toIntOrNull()?.takeIf { it > 0 } ?: 640
                val sourceHeight = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                    ?.toIntOrNull()?.takeIf { it > 0 } ?: 640
                val rotation = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)
                    ?.toIntOrNull() ?: 0
                val width = if (rotation == 90 || rotation == 270) sourceHeight else sourceWidth
                val height = if (rotation == 90 || rotation == 270) sourceWidth else sourceHeight
                val scale = minOf(1f, 640f / maxOf(width, height).toFloat())
                val targetWidth = (width * scale).toInt().coerceAtLeast(1)
                val targetHeight = (height * scale).toInt().coerceAtLeast(1)
                retriever.getScaledFrameAtTime(
                    timestampMs.coerceAtLeast(0L) * 1000L,
                    MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                    targetWidth,
                    targetHeight
                )
            } finally {
                retriever.release()
            }
        } else {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) null else {
                var sample = 1
                while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 640) sample *= 2
                val options = BitmapFactory.Options().apply { inSampleSize = sample }
                contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
            }
        } ?: return emptyList()
        val analysisBitmap = if (maxOf(bitmap.width, bitmap.height) > 640) {
            val scale = 640f / maxOf(bitmap.width, bitmap.height)
            val scaled = Bitmap.createScaledBitmap(
                bitmap,
                (bitmap.width * scale).toInt().coerceAtLeast(1),
                (bitmap.height * scale).toInt().coerceAtLeast(1),
                true
            )
            if (scaled !== bitmap) bitmap.recycle()
            scaled
        } else bitmap
        return try {
            val labels = Tasks.await(labeler.process(InputImage.fromBitmap(analysisBitmap, 0)))
            labels.map { AutoMotionVisualClassifier.Label(it.text, it.confidence) }
        } finally {
            analysisBitmap.recycle()
        }
    }

    /**
     * Samples a video sequentially at a bounded resolution and returns confirmed scene cuts.
     * The retriever and every temporary bitmap are released even when analysis is cancelled.
     */
    private fun autoMotionSceneBoundaries(
        uri: Uri,
        startMs: Long,
        endMs: Long,
        asyncToken: Long
    ): Pair<List<Long>, Int> {
        val timestamps = AutoMotionSceneDetector.sampleTimestamps(startMs, endMs)
        if (timestamps.size < 2) return emptyList<Long>() to timestamps.size
        val retriever = MediaMetadataRetriever()
        val samples = ArrayList<AutoMotionSceneDetector.FrameSample>(timestamps.size)
        try {
            retriever.setDataSource(this, uri)
            val sourceWidth = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                ?.toIntOrNull()?.takeIf { it > 0 } ?: 640
            val sourceHeight = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                ?.toIntOrNull()?.takeIf { it > 0 } ?: 640
            val rotation = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)
                ?.toIntOrNull() ?: 0
            val width = if (rotation == 90 || rotation == 270) sourceHeight else sourceWidth
            val height = if (rotation == 90 || rotation == 270) sourceWidth else sourceHeight
            val scale = minOf(1f, 160f / maxOf(width, height).toFloat())
            val targetWidth = (width * scale).toInt().coerceAtLeast(1)
            val targetHeight = (height * scale).toInt().coerceAtLeast(1)
            for (timestampMs in timestamps) {
                if (!editorAsyncGuard.isCurrent(asyncToken) || Thread.currentThread().isInterrupted) {
                    throw InterruptedException("Auto Motion scene sampling cancelled")
                }
                val frame = retriever.getScaledFrameAtTime(
                    timestampMs.coerceAtLeast(0L) * 1_000L,
                    MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                    targetWidth,
                    targetHeight
                ) ?: continue
                try {
                    val signatureBitmap = Bitmap.createScaledBitmap(frame, 24, 14, true)
                    try {
                        val pixels = IntArray(24 * 14)
                        signatureBitmap.getPixels(pixels, 0, 24, 0, 0, 24, 14)
                        samples.add(AutoMotionSceneDetector.FrameSample(timestampMs, pixels))
                    } finally {
                        if (signatureBitmap !== frame) signatureBitmap.recycle()
                    }
                } finally {
                    frame.recycle()
                }
            }
        } finally {
            retriever.release()
        }
        return AutoMotionSceneDetector.detectBoundaries(samples) to samples.size
    }

    private fun analyzeAndApplyAutoMotion(regenerate: Boolean) {
        if (!hasMemoryHeadroom("Auto Motion")) return
        if (!HeavyProcessingPolicy.mayStartAnotherOperation(
                activeAutoMotion, activeAutoTransitions, activeTransformer != null, activeDenoiseTransformer != null,
                audioNormalizationInProgress, backgroundRemovalInProgress, autoReframeThread != null || autoKeyframeThread != null
            )) {
            announce("Another media processing operation is already running.")
            return
        }
        if (previewMediaUris.isEmpty()) {
            announce("Import video or images before applying Auto Motion.")
            return
        }
        pausePreviewForHeavyProcessing()
        val mediaSnapshot = previewMediaUris.toList()
        val intensity = toolSettings.optInt("edit.auto_motion_intensity", 55).coerceIn(10, 100) / 100f
        val categoryId = toolSettings.optString("edit.auto_motion_category", "auto")
        if (activeAutoMotion) { announce("Auto Motion is already running."); return }
        activeAutoMotion = true
        val asyncToken = editorAsyncGuard.begin()
        val progress = ProgressDialog(this).apply {
            setTitle("Auto Motion · " + categoryId)
            setMessage("Analyzing imported clips · 0%")
            setProgressStyle(ProgressDialog.STYLE_HORIZONTAL)
            max = 100
            this.progress = 0
            setCancelable(false)
            show()
        }
        autoMotionDialog = progress
        val existingMotionMap = JSONObject(toolSettings.optJSONObject("edit.auto_motion_segments")?.toString() ?: "{}")
        Thread {
            val visualLabeler = if (categoryId == "auto") {
                runCatching { ImageLabeling.getClient(ImageLabelerOptions.DEFAULT_OPTIONS) }
                    .getOrElse {
                        runOnUiThread {
                            if (!editorAsyncGuard.isCurrent(asyncToken) || isFinishing || isDestroyed) return@runOnUiThread
                            activeAutoMotion = false
                            if (progress.isShowing) progress.dismiss()
                            autoMotionDialog = null
                            announce("On-device image labeling could not start. Smart mode was not applied.")
                        }
                        return@Thread
                    }
            } else null
            val generated = JSONObject()
            // Manual profiles survive both Apply and Regenerate. Only old auto-generated
            // profiles are replaced by the newly analyzed scene map.
            existingMotionMap.keys().forEach { key ->
                val existing = existingMotionMap.optJSONObject(key) ?: return@forEach
                if (existing.optString("source") != "auto") {
                    generated.put(key, JSONObject(existing.toString()))
                }
            }
            val categoryCounts = mutableMapOf<String, Int>()
            var processedClips = 0
            var processedScenes = 0
            try {
                mediaSnapshot.forEachIndexed { mediaIndex, uri ->
                    if (!editorAsyncGuard.isCurrent(asyncToken)) return@Thread
                    val raw = uri.toString()
                    val isVideo = (resolvedMediaMimeType(uri) ?: "").startsWith("video/")
                    val duration = mediaDurationMs(uri).toLong().let { if (isVideo) it.coerceAtLeast(1L) else it.coerceAtLeast(1000L) }
                    val trim = clipTrims[clipStateKey(mediaIndex)]
                    val isFirstVideo = mediaIndex == mediaSnapshot.indexOfFirst { (resolvedMediaMimeType(it) ?: "").startsWith("video/") }
                    val startMs = (trim?.startMs?.toLong() ?: if (isFirstVideo) trimStartMs.toLong() else 0L).coerceAtLeast(0L)
                    val selectedEnd = trim?.endMs?.toLong()?.takeIf { it > startMs }
                        ?: if (isFirstVideo) trimEndMs.toLong().takeIf { it > startMs } ?: duration else duration
                    val endMs = selectedEnd.coerceAtMost(duration).coerceAtLeast(startMs + 1L)
                    val clipDuration = (endMs - startMs).coerceAtLeast(1L)
                    val sceneAnalysis = if (isVideo) runCatching {
                        autoMotionSceneBoundaries(uri, startMs, endMs, asyncToken)
                    }.getOrElse { throw IllegalStateException("Auto Motion could not detect scenes in clip ${mediaIndex + 1}.", it) }
                    else emptyList<Long>() to 1
                    if (!editorAsyncGuard.isCurrent(asyncToken)) throw InterruptedException("Auto Motion cancelled")
                    val scenes = AutoMotionProfile.sceneRanges(startMs, endMs, sceneAnalysis.first)
                    if (scenes.isEmpty()) throw IllegalStateException("Auto Motion found no valid scenes in clip ${mediaIndex + 1}.")
                    scenes.forEachIndexed { sceneIndex, scene ->
                        if (!editorAsyncGuard.isCurrent(asyncToken)) throw InterruptedException("Auto Motion cancelled")
                        val sceneMidpoint = scene.startMs + scene.durationMs / 2L
                        val labels = if (visualLabeler != null) runCatching {
                            autoMotionImageLabels(visualLabeler, uri, isVideo, sceneMidpoint)
                        }.getOrElse {
                            throw IllegalStateException(
                                "Smart Auto Motion could not analyze scene ${sceneIndex + 1} in clip ${mediaIndex + 1}.", it
                            )
                        } else emptyList()
                        val visualMatch = if (categoryId == "auto") AutoMotionVisualClassifier.recommend(labels)
                            else AutoMotionVisualClassifier.Match(categoryId, 0f, emptyList())
                        val selectedCategory = if (categoryId == "auto") visualMatch.categoryId else categoryId
                        categoryCounts[selectedCategory] = (categoryCounts[selectedCategory] ?: 0) + 1
                        val acceptedVisualLabels = labels.filter { it.confidence.isFinite() && it.confidence >= 0.25f }
                        val visualLuminanceSignal = if (categoryId == "auto") visualMatch.confidence else 0.20f
                        val visualColorSignal = if (categoryId == "auto" && acceptedVisualLabels.isNotEmpty()) {
                            acceptedVisualLabels.map { it.confidence.coerceIn(0f, 1f) }.average().toFloat()
                        } else 0.20f
                        val effect = AutoMotionProfile.recommendEffect(
                            selectedCategory, scene.durationMs, visualLuminanceSignal, visualColorSignal,
                            mediaIndex * 81 + sceneIndex + if (regenerate) 11 else 0
                        )
                        val sceneKey = segmentTransitionKey(mediaIndex, scene.startMs)
                        val manualOverride = existingMotionMap.optJSONObject(sceneKey)
                            ?.takeIf { it.optString("source") != "auto" }
                        if (manualOverride != null) {
                            generated.put(sceneKey, JSONObject(manualOverride.toString()))
                        } else {
                            generated.put(sceneKey, JSONObject()
                                .put("style", effect.id)
                                .put("effectName", effect.name)
                                .put("category", selectedCategory)
                                .put("visualConfidence", visualMatch.confidence.toDouble())
                                .put("visualEvidence", JSONArray(visualMatch.evidence))
                                .put("target", "Scene")
                                .put("clipIndex", mediaIndex)
                                .put("sceneIndex", sceneIndex)
                                .put("sceneStartMs", scene.startMs)
                                .put("sceneEndMs", scene.endMs)
                                .put("intensity", intensity)
                                .put("source", "auto")
                                .put("clipDurationMs", scene.durationMs)
                                .put("sceneBoundariesMs", JSONArray(sceneAnalysis.first))
                                .put("sceneSampleCount", sceneAnalysis.second))
                        }
                        processedScenes++
                    }
                    processedClips++
                    val overall = (((mediaIndex + 1f) / mediaSnapshot.size) * 95f).toInt().coerceIn(0, 95)
                    runOnUiThread {
                        if (!editorAsyncGuard.isCurrent(asyncToken) || isFinishing || isDestroyed) return@runOnUiThread
                        if (progress.isShowing) {
                            progress.progress = overall
                            progress.setMessage("Analyzing imported clips · $overall%")
                        }
                    }
                }
            } catch (error: Exception) {
                runOnUiThread {
                    if (!editorAsyncGuard.isCurrent(asyncToken) || isFinishing || isDestroyed) return@runOnUiThread
                    activeAutoMotion = false
                    if (progress.isShowing) progress.dismiss()
                    autoMotionDialog = null
                    announce("Auto Motion failed: " + (error.message ?: "clip analysis error"))
                }
                return@Thread
            } finally {
                runCatching { visualLabeler?.close() }
            }
            runOnUiThread {
                if (!editorAsyncGuard.isCurrent(asyncToken) || isFinishing || isDestroyed) return@runOnUiThread
                if (mediaSnapshot != previewMediaUris) {
                    activeAutoMotion = false
                    if (progress.isShowing) progress.dismiss()
                    autoMotionDialog = null
                    announce("Media order changed during Auto Motion. Existing motion settings were kept; run analysis again.")
                    return@runOnUiThread
                }
                progress.progress = 100
                progress.setMessage("Auto Motion complete · 100%")
                if (progress.isShowing) progress.dismiss()
                autoMotionDialog = null
                activeAutoMotion = false
                saveSnapshot()
                toolSettings.put("edit.auto_motion_segments", generated)
                saveDraft()
                // Apply the generated motion to the paused preview immediately, not
                // only on the next playback tick or after another manual seek.
                applyInterpolatedTransform()
                val summary = categoryCounts.entries.sortedByDescending { it.value }.joinToString { (name, count) -> "$name: $count" }
                announce((if (categoryId == "auto") "Smart Auto Motion" else categoryId) + " applied to " + processedScenes + " scenes across " + processedClips + " clips. " + summary)
                fxMode = "Auto Motion"; openTool("FX")
            }
        }.start()
    }

    private fun resetToolSettings(tool:String){
        saveSnapshot();val prefix=tool.lowercase().replace(" ","_")+".";toolSettings.keys().asSequence().filter{it.startsWith(prefix)}.toList().forEach{toolSettings.remove(it)}
        when(tool){
            "Edit"->{scale=100;xPos=0;yPos=0;rotation=0;opacity=100;trimStartMs=0;trimEndMs=0;if(currentPreviewIndex in previewMediaUris.indices)clipTrims.remove(clipStateKey(currentPreviewIndex));toolSettings.remove("edit.transform");toolSettings.remove("edit.center_reframe")}
            "Trim"->{val uri=previewMediaUris.getOrNull(currentPreviewIndex);if(uri!=null){val d=mediaDurationMs(uri).coerceAtMost(Int.MAX_VALUE.toLong()).toInt();trimStartMs=0;trimEndMs=d;clipTrims[clipStateKey(currentPreviewIndex)]=ClipTrim(0,d)}}
            "Animation"->{listOf("edit.animation_in","edit.animation_out","edit.animation_combo").forEach{toolSettings.remove(it)};previewAnimationName=null;animationPreviewAnimator?.cancel()}
            "Transform","Rotate & Flip"->toolSettings.remove("edit.transform")
            "Delete & Gap"->Unit
            "Freeze & Reverse"->{toolSettings.remove("edit.reverse_clip")}
            "Video Stabilization"->Unit
            "Reverse"->toolSettings.remove("edit.reverse_clip")
            "Crop"->toolSettings.remove("edit.crop")
            "Center Reframe"->toolSettings.put("edit.center_reframe",false)
            "Transition", "Auto Transitions"->{toolSettings.remove("edit.auto_transitions");toolSettings.remove("edit.auto_transition_duration")}
            "Auto Motion"->{toolSettings.remove("edit.auto_motion_segments");toolSettings.remove("edit.auto_motion_style");toolSettings.remove("edit.auto_motion_effect");toolSettings.remove("edit.auto_motion_category");toolSettings.remove("edit.auto_motion_target");toolSettings.remove("edit.auto_motion_intensity")}
            "Split"->{if(splitTargetAudio){val raw=if(audioTargetTrack=="SFX/Voiceover")voiceUri else audioUri;raw?.let{clipSplits.remove("audio:"+it)}}else{if(currentPreviewIndex in previewMediaUris.indices)clipSplits.remove(clipStateKey(currentPreviewIndex));splitMarkers.clear()}}
            "Audio"->{audioVolume=1f;voiceVolume=1f;audioMuted=false;applyTrackVolumes();audioPlayer?.let{applyRealtimeAudioEffects(it,false)};voicePlayer?.let{applyRealtimeAudioEffects(it,true)}}
            "Audio Volume"->{if(audioTargetTrack=="SFX/Voiceover")voiceVolume=1f else audioVolume=1f;audioMuted=false;applyTrackVolumes();audioPlayer?.let{applyRealtimeAudioEffects(it,false)};voicePlayer?.let{applyRealtimeAudioEffects(it,true)}}
            "Audio Fade"->{toolSettings.remove("audio.fade_in");toolSettings.remove("audio.fade_out");applyAudioEnvelope()}
            "Audio Enhance"->{listOf("audio.enhancer","audio.noise_reduction","audio.noise_removal","audio.bass_boost").forEach{toolSettings.remove(it)};audioPlayer?.let{applyRealtimeAudioEffects(it,false)};voicePlayer?.let{applyRealtimeAudioEffects(it,true)};applyClipAudioEffects(videoPlayer)}
            "Clip Audio"->{listOf("audio.clip_volume","audio.fade_in","audio.fade_out","audio.enhancer","audio.noise_reduction","audio.noise_removal","audio.bass_boost").forEach{toolSettings.remove(it)};previewMediaUris.getOrNull(currentPreviewIndex)?.let{toolSettings.remove("audio.normalizer.gain."+it.toString().hashCode())};applyAudioEnvelope();applyClipAudioEffects(videoPlayer)}
            "Text"->{textSizeSp=22;toolSettings.remove("text.captions");toolSettings.remove("text.srt")}
            "Overlay"->opacity=100
            "FX"->fxPreset="None"
            "Filter"->filterPreset="Original"
            "Clip Filter"->previewMediaUris.getOrNull(currentPreviewIndex)?.toString()?.let { toolSettings.remove("filter.clip." + it.hashCode()) }
            "Adjust"->{brightness=0;contrast=100;saturation=100}
            "Ratio"->aspectRatio="9:16"
            "Speed"->{playbackSpeed=1f;runCatching{videoPlayer?.playbackParams=PlaybackParams().setSpeed(1f)}}
        }
        saveDraft();updatePreviewOverlays();announce(tool+" settings reset")
    }

    private fun categoryButtons(panel: LinearLayout, categories: List<String>, selected: String, onSelect: (String) -> Unit) {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        categories.forEach { category ->
            row.addView(button(if (category == selected) "✓ " + category else category, "Filter category " + category) {
                onSelect(category)
            }, LinearLayout.LayoutParams(dp(104), dp(44)))
        }
        panel.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(row) }, lp(-1, dp(48)))
    }

    private fun addFilterPicker(panel: LinearLayout, clipOnly: Boolean) {
        val selectedUri = previewMediaUris.getOrNull(currentPreviewIndex)?.toString()
        val clipKey = selectedUri?.let { "filter.clip." + it.hashCode() }
        val scopeLabel = if (clipOnly) "Selected clip only" else "All clips in this project"
        panel.addView(label("50 categorized filters. Scope: $scopeLabel. Preview before applying.", 12, Color.LTGRAY))
        if (clipOnly && selectedUri == null) {
            panel.addView(label("Select a video or image clip first.", 12, Color.LTGRAY))
            return
        }
        val categories = listOf("All", "Cinematic", "Film", "Retro", "Monochrome", "Cool", "Warm", "Pastel", "Creative", "Nature", "Clean", "Portrait", "Lifestyle")
        val route = if (clipOnly) "Clip Filter" else "Filter"
        categoryButtons(panel, categories, toolSettings.optString("filter.category", "All")) { selected ->
            toolSettings.put("filter.category", selected); openTool(route)
        }
        val category = toolSettings.optString("filter.category", "All")
        val visibleFilters = VcsPresetCatalog.filters.filter { category == "All" || it.category == category }
        addPresetGallery(panel, visibleFilters.map { it.name to it.category }, pendingFilterName, "Search filters") { name ->
            pendingFilterName = name
            announce(name + " selected. Preview before applying.")
            openTool(route)
        }
        panel.addView(button("Apply Original / Clear Filter", "Remove the applied filter from $scopeLabel") {
            saveSnapshot()
            if (clipOnly && clipKey != null) toolSettings.remove(clipKey) else {
                filterPreset = "Original"
                toolSettings.put("filter.filter", "None")
            }
            previewFilterName = null
            saveDraft(); updatePreviewOverlays()
            announce(if (clipOnly) "Filter removed from selected clip." else "Filter removed from all clips.")
            openTool(route)
        }, lp(-1, dp(48)))
        panel.addView(button("Preview Filter", "Preview " + pendingFilterName + " on $scopeLabel without applying") {
            previewFilterName = pendingFilterName
            updatePreviewOverlays()
            announce("Previewing " + pendingFilterName + " on $scopeLabel. Project is unchanged.")
        }, lp(-1, dp(48)))
        panel.addView(button("Apply Filter", "Apply " + pendingFilterName + " to $scopeLabel") {
            saveSnapshot()
            if (clipOnly && clipKey != null) {
                toolSettings.put(clipKey, pendingFilterName)
            } else {
                filterPreset = pendingFilterName
                toolSettings.put("filter.filter", pendingFilterName)
                toolSettings.put("filter.intensity", 100)
            }
            previewFilterName = null
            saveDraft(); updatePreviewOverlays()
            announce(pendingFilterName + if (clipOnly) " applied to selected clip." else " applied to all clips.")
            openTool(route)
        }, lp(-1, dp(48)))
        panel.addView(button("Cancel Preview", "Discard filter preview") {
            previewFilterName = null; updatePreviewOverlays(); announce("Filter preview cancelled.")
        }, lp(-1, dp(44)))
    }

    private fun addAnimationPicker(panel: LinearLayout) {
        panel.addView(button("Auto Motion", "Open Auto Motion from the Animation section") { fxMode = "Auto Motion"; openTool("FX") }, lp(-1, dp(44)))
        panel.addView(label("250 animations · 84 In, 83 Out, 83 Combo. Preview before applying.", 12, Color.LTGRAY))
        val kinds = listOf("In", "Out", "Combo")
        categoryButtons(panel, kinds, animationKind) { selected -> animationKind = selected; openTool("Animation") }
        val categories = listOf("All", "Documentary", "Islamic", "Nature")
        categoryButtons(panel, categories, animationCategory) { selected -> animationCategory = selected; openTool("Animation") }
        val visibleAnimations = VcsPresetCatalog.animations.filter { it.kind == animationKind && (animationCategory == "All" || it.category == animationCategory) }
        addPresetGallery(panel, visibleAnimations.map { it.name to it.category }, pendingAnimationName, "Search animations") { name ->
            pendingAnimationName = name
            announce(name + " selected. Preview before applying.")
            openTool("Animation")
        }
        panel.addView(button("Preview Animation", "Preview " + pendingAnimationName + " without applying") {
            previewAnimationName = pendingAnimationName
            previewAnimationPreset(pendingAnimationName)
            announce("Previewing " + pendingAnimationName + ". Project is unchanged.")
        }, lp(-1, dp(48)))
        panel.addView(button("Pause Animation Preview", "Pause the current animation preview") {
            animationPreviewAnimator?.pause()
            announce("Animation preview paused.")
        }, lp(-1, dp(44)))
        panel.addView(button("Replay Animation Preview", "Replay " + pendingAnimationName) {
            previewAnimationName = pendingAnimationName
            previewAnimationPreset(pendingAnimationName)
            announce("Replaying " + pendingAnimationName + " preview.")
        }, lp(-1, dp(44)))
        panel.addView(button("Apply Animation", "Apply " + pendingAnimationName + " to the selected clip") {
            val preset = VcsPresetCatalog.animations.firstOrNull { it.name == pendingAnimationName && it.kind == animationKind }
            if (preset != null) {
                saveSnapshot()
                toolSettings.put("edit.animation_" + animationKind.lowercase(), preset.name)
                previewAnimationName = null
                saveDraft(); updatePreviewOverlays()
                announce(preset.name + " applied.")
                openTool("Animation")
            }
        }, lp(-1, dp(48)))
        panel.addView(button("Cancel Preview", "Discard animation preview") {
            previewAnimationName = null
            animationPreviewAnimator?.cancel()
            animationPreviewAnimator = null
            canvasContainer?.apply { alpha=1f;scaleX=1f;scaleY=1f;translationX=0f;translationY=0f;rotation=0f }
            announce("Animation preview cancelled.")
        }, lp(-1, dp(44)))
    }

    private fun previewAnimationPreset(name: String) {
        val view = canvasContainer ?: return
        val preset = VcsPresetCatalog.animations.firstOrNull { it.name == name && it.kind == animationKind } ?: return
        val duration = toolSettings.optInt("edit.animation_duration", 500).toLong().coerceIn(100L, 5000L)
        animationPreviewAnimator?.cancel()
        view.alpha = 1f; view.scaleX = 1f; view.scaleY = 1f
        view.translationX = 0f; view.translationY = 0f; view.rotation = 0f
        val amount = preset.intensity
        val animators = when (preset.motion) {
            "Fade" -> listOf(android.animation.ObjectAnimator.ofFloat(view, View.ALPHA, 0.12f, 1f))
            "Slide" -> listOf(android.animation.ObjectAnimator.ofFloat(view, View.TRANSLATION_X, dp((90f * amount).toInt()).toFloat(), 0f))
            "Rise" -> listOf(android.animation.ObjectAnimator.ofFloat(view, View.TRANSLATION_Y, dp((70f * amount).toInt()).toFloat(), 0f))
            "Rotate" -> listOf(android.animation.ObjectAnimator.ofFloat(view, View.ROTATION, -18f * amount, 0f))
            "Ripple" -> listOf(
                android.animation.ObjectAnimator.ofFloat(view, View.SCALE_X, .72f, 1f),
                android.animation.ObjectAnimator.ofFloat(view, View.SCALE_Y, .72f, 1f)
            )
            "Glow" -> listOf(android.animation.ObjectAnimator.ofFloat(view, View.ALPHA, .55f, 1f))
            else -> listOf(
                android.animation.ObjectAnimator.ofFloat(view, View.SCALE_X, .68f, 1f),
                android.animation.ObjectAnimator.ofFloat(view, View.SCALE_Y, .68f, 1f)
            )
        }
        animationPreviewAnimator = android.animation.AnimatorSet().apply {
            playTogether(animators)
            this.duration = duration
            start()
        }
    }

    private fun addSoundEffectPicker(panel: LinearLayout) {
        panel.addView(label("50 generated sound effects · preview first, then apply to SFX track.", 12, Color.LTGRAY))
        val categories = listOf("All", "Motion", "UI", "Impact", "Nature", "Ambient")
        categoryButtons(panel, categories, soundCategory) { selected -> soundCategory = selected; openTool("Audio") }
        VcsPresetCatalog.sounds.filter { soundCategory == "All" || it.category == soundCategory }.forEach { preset ->
            panel.addView(button(if (pendingSoundName == preset.name) "• " + preset.name + " · " + preset.category else preset.name + " · " + preset.category,
                "Select sound effect " + preset.name + ", " + preset.category) {
                pendingSoundName = preset.name
                announce(preset.name + " selected. Preview before applying.")
                openTool("Audio")
            }, lp(-1, dp(46)))
        }
        panel.addView(button("Preview Sound", "Play preview of " + pendingSoundName + " without adding it") {
            generateSfx(pendingSoundName, false)
        }, lp(-1, dp(48)))
        panel.addView(button("Pause Sound Preview", "Pause the current sound preview") {
            runCatching { sfxPreviewPlayer?.pause() }
            announce("Sound preview paused.")
        }, lp(-1, dp(44)))
        panel.addView(button("Replay Sound Preview", "Replay " + pendingSoundName) {
            generateSfx(pendingSoundName, false)
        }, lp(-1, dp(44)))
        panel.addView(button("Apply Sound Effect", "Add " + pendingSoundName + " to SFX timeline") {
            generateSfx(pendingSoundName, true)
        }, lp(-1, dp(48)))
        panel.addView(button("Stop Preview", "Stop sound preview") { stopSfxPreview() }, lp(-1, dp(44)))
    }

    private fun hasMemoryHeadroom(operation: String): Boolean {
        val memory = android.app.ActivityManager.MemoryInfo()
        getSystemService(android.app.ActivityManager::class.java).getMemoryInfo(memory)
        if (MemoryPressurePolicy.mayStartHeavyProcessing(memory.lowMemory, memory.availMem)) return true
        announce(operation + " paused because available device memory is low. Close unused apps and try again.")
        return false
    }

    private fun pausePreviewForHeavyProcessing() {
        previewPlaying = false
        playbackHandler.removeCallbacks(playbackTicker)
        pauseVideoPreview()
        runCatching { overlayVideoView?.pause() }
        runCatching { previewOverlapVideoView?.pause() }
        runCatching { audioPlayer?.pause() }
        runCatching { voicePlayer?.pause() }
        runCatching { splitPreviewAudioPlayer?.pause() }
        playButton?.text = "▶"
        playButton?.contentDescription = "Play preview"
    }

    private fun releaseOwnedMediaPlayer(player: MediaPlayer?) {
        player ?: return
        runCatching { player.setOnPreparedListener(null) }
        runCatching { player.setOnCompletionListener(null) }
        runCatching { player.setOnErrorListener(null) }
        runCatching { player.setOnBufferingUpdateListener(null) }
        runCatching { if (player.isPlaying) player.stop() }
        runCatching { player.reset() }
        runCatching { player.release() }
    }

    private fun ensureExoPreviewPlayer(): ExoPlayer {
        return exoPlayer ?: ExoPlayer.Builder(
            this,
            DefaultRenderersFactory(this).setEnableDecoderFallback(PreviewDecoderPolicy.decoderFallbackEnabled())
        ).build().also { exoPlayer = it }
    }

    private fun releaseExoPreviewPlayer() {
        val player = exoPlayer
        val listener = exoPreviewListener
        if (player != null && listener != null) runCatching { player.removeListener(listener) }
        exoPreviewListener = null
        exoPlayerView?.let { view ->
            runCatching { (view.parent as? ViewGroup)?.removeView(view) }
        }
        exoPlayerView = null
        if (player != null) {
            runCatching { player.stop() }
            runCatching { player.clearMediaItems() }
            runCatching { player.release() }
        }
        exoPlayer = null
    }

    private fun currentVideoPositionMs(): Long? {
        val player = exoPlayer
        if (player != null && player.currentMediaItem != null) return player.currentPosition.coerceAtLeast(0L)
        return videoView?.let { runCatching { it.currentPosition.toLong().coerceAtLeast(0L) }.getOrNull() }
    }

    private fun isVideoPreviewPlaying(): Boolean = exoPlayer?.isPlaying == true || videoView?.isPlaying == true

    private fun pauseVideoPreview() {
        runCatching { exoPlayer?.pause() }
        runCatching { videoView?.pause() }
    }

    private fun pausePreviewPlayersForLifecycle() {
        stopSfxPreview()
        previewPlaying = false
        playbackHandler.removeCallbacks(playbackTicker)
        pauseVideoPreview()
        runCatching { overlayVideoView?.pause() }
        runCatching { previewOverlapVideoView?.pause() }
        runCatching { audioPlayer?.pause() }
        runCatching { voicePlayer?.pause() }
        runCatching { splitPreviewAudioPlayer?.pause() }
        playButton?.text = "▶"
        playButton?.contentDescription = "Play preview"
    }

    private fun releasePreviewPlayersForLifecycle() {
        stopSfxPreview()
        releaseClipAudioEffects()
        releaseSplitPreviewAudio()
        releaseExoPreviewPlayer()
        releaseOwnedMediaPlayer(videoPlayer)
        videoPlayer = null
        releasePreviewOverlapResources()
        releaseVideoView(overlayVideoView)
        overlayVideoView = null
        releaseVideoView(videoView)
        videoView = null
        releaseAudioEffects(false)
        releaseAudioEffects(true)
        releaseOwnedMediaPlayer(audioPlayer)
        audioPlayer = null
        releaseOwnedMediaPlayer(voicePlayer)
        voicePlayer = null
    }

    private fun startVideoPreview() {
        val player = exoPlayer
        if (player != null && player.currentMediaItem != null) player.play()
    }

    private fun seekVideoPreview(positionMs: Long) {
        val bounded = positionMs.coerceAtLeast(0L)
        val player = exoPlayer
        if (player != null && player.currentMediaItem != null) player.seekTo(bounded)
    }

    private fun applyExoPreviewSpeed(sourcePositionMs: Long) {
        val player = exoPlayer ?: return
        val speed = previewPlaybackSpeedAt(sourcePositionMs).coerceIn(0.2f, 8f)
        if (kotlin.math.abs(player.playbackParameters.speed - speed) > 0.001f) {
            player.playbackParameters = PlaybackParameters(speed)
        }
    }

    private fun applyCurrentClipAudioEffects() {
        val player = exoPlayer
        if (player != null && player.playbackState == Player.STATE_READY) {
            applyClipAudioEffects(player.audioSessionId)
        } else {
            applyClipAudioEffects(videoPlayer)
        }
    }

    /**
     * Releases the incoming transition surface through its owning VideoView.
     * VideoView owns the MediaPlayer delivered to its prepared callback, so do
     * not release that same player separately. Invalidating the load token first
     * prevents late prepared/error callbacks from reviving a discarded overlap.
     */
    private fun releasePreviewOverlapResources() {
        previewOverlapLoadGuard.begin()
        val incoming = previewOverlapVideoView
        previewOverlapVideoView = null
        previewOverlapPlayer = null
        runCatching { incoming?.setOnPreparedListener(null) }
        runCatching { incoming?.setOnCompletionListener(null) }
        runCatching { incoming?.setOnErrorListener(null) }
        runCatching { incoming?.stopPlayback() }
        runCatching { (incoming?.parent as? ViewGroup)?.removeView(incoming) }
        previewOverlapImageView?.let { image ->
            runCatching { image.setImageDrawable(null) }
            runCatching { (image.parent as? ViewGroup)?.removeView(image) }
        }
        previewOverlapImageView = null
        previewOverlapNextIndex = -1
        previewOverlapIsSplit = false
        previewOverlapSplitSourceMs = 0L
        previewOverlapDurationMs = 0L
        transitionFlashOverlay?.alpha = 0f
    }

    private fun releaseVideoView(view: VideoView?) {
        view ?: return
        runCatching { view.setOnPreparedListener(null) }
        runCatching { view.setOnCompletionListener(null) }
        runCatching { view.setOnErrorListener(null) }
        runCatching { view.stopPlayback() }
        runCatching { (view.parent as? ViewGroup)?.removeView(view) }
    }

    private fun stopSfxPreview() {
        releaseOwnedMediaPlayer(sfxPreviewPlayer)
        sfxPreviewPlayer = null
    }

    private fun addProControls(name:String,panel:LinearLayout){
        fun num(t:String,d:Int,lo:Int,hi:Int,u:String,steps:List<Int>){panel.addView(numericStepper(t,settingKey(name,t),d,lo,hi,u,steps))}
        fun pick(t:String,vararg values:String){panel.addView(choiceControl(t,settingKey(name,t),values.toList()))}
        fun toggle(t:String){panel.addView(toggleControl(t,settingKey(name,t)))}
        when(name){
            "Animation" -> { addAnimationPicker(panel); num("Animation Duration",500,0,5000,"ms",listOf(100,250,500)) }
            "Transform" -> { panel.addView(choiceControl("Transform","edit.transform",listOf("None","Rotate 90°","Rotate 180°","Rotate 270°","Flip H","Flip V","Mirror"))) }
            "Reverse" -> { panel.addView(toggleControl("Reverse Clip","edit.reverse_clip")) }
            "Move Clip" -> {
                panel.addView(button("Move Clip Left","Move clip earlier"){movePreviewClip(currentPreviewIndex,-1)},lp(-1,dp(48)))
                panel.addView(button("Move Clip Right","Move clip later"){movePreviewClip(currentPreviewIndex,1)},lp(-1,dp(48)))
            }
            "Replace Clip" -> { panel.addView(button("Replace Clip","Replace selected timeline clip"){chooseFile("*/*",REQUEST_REPLACE)},lp(-1,dp(48))) }
            "Duplicate Clip" -> { panel.addView(button("Duplicate Clip","Duplicate selected clip"){if(previewMediaUris.isNotEmpty()){saveSnapshot();val sourceKey=clipStateKey(currentPreviewIndex);val newId=ClipInstanceIdentity.newId();val newKey=ClipInstanceIdentity.key(newId);clipTrims[sourceKey]?.let{clipTrims[newKey]=it};clipSplits[sourceKey]?.let{clipSplits[newKey]=it.toMutableList()};val a=previewMediaUris.toMutableList();a.add(currentPreviewIndex+1,a[currentPreviewIndex]);previewMediaUris=a;previewClipIds.add(currentPreviewIndex+1,newId);savedMediaOrder=a.map{it.toString()};currentPreviewIndex++;saveDraft();render();announce("Clip duplicated.")}},lp(-1,dp(48))) }
            "Freeze Frame" -> { panel.addView(button("Freeze Frame","Create a still image from current video frame"){freezeCurrentFrame()},lp(-1,dp(48))) }
            "Extract Audio" -> { panel.addView(button("Extract Audio","Extract selected video audio to SFX track"){extractSelectedAudio()},lp(-1,dp(48))) }
            "Delete Clip" -> { panel.addView(button("Delete Clip","Delete selected timeline clip"){deleteSelectedClip()},lp(-1,dp(48))) }
            "Crop" -> { panel.addView(choiceControl("Crop","edit.crop",listOf("Fit","Fill","Center"))) }
            "Center Reframe" -> {
                panel.addView(button(if(toolSettings.optBoolean("edit.center_reframe",false))"ON Center Reframe" else "OFF Center Reframe","Toggle centered crop for the selected aspect ratio"){saveSnapshot();val enabled=!toolSettings.optBoolean("edit.center_reframe",false);toolSettings.put("edit.center_reframe",enabled);saveDraft();updatePreviewOverlays();announce(if(enabled)"Center reframe enabled" else "Center reframe disabled");openTool("Center Reframe")},lp(-1,dp(48)))
            }
            "Clip Duration" -> {
                val uri = previewMediaUris.getOrNull(currentPreviewIndex)
                if (uri == null) {
                    panel.addView(label("Select a timeline clip first.",12,Color.LTGRAY))
                } else {
                    val isImage = (resolvedMediaMimeType(uri) ?: "").startsWith("image/")
                    val currentDuration = if (isImage) mediaDurationMs(uri) else clipDurationMs(currentPreviewIndex)
                    panel.addView(label("Selected clip ${currentPreviewIndex + 1} · Current duration: " + clock(currentDuration),12,Color.LTGRAY))
                    panel.addView(button("− 1 Second","Decrease selected clip duration by one second"){changeSelectedClipDuration(-1000L)},lp(-1,dp(48)))
                    panel.addView(button("+ 1 Second","Increase selected clip duration by one second"){changeSelectedClipDuration(1000L)},lp(-1,dp(48)))
                    panel.addView(button("Reset Duration","Reset image to 3 seconds or video to its source duration"){resetSelectedClipDuration()},lp(-1,dp(44)))
                    panel.addView(label(if(isImage)"Images start at 3 seconds. Adjustments are saved per image." else "Video duration changes trim the selected video. Source video remains unchanged.",11,Color.LTGRAY))
                }
            }
            "Audio"->{
                if (audioTargetTrack == "Music" && audioUri.isNullOrBlank() && !voiceUri.isNullOrBlank()) audioTargetTrack = "SFX/Voiceover"
                val isVoice = audioTargetTrack == "SFX/Voiceover"
                val selectedUri = if (isVoice) voiceUri else audioUri
                val hasAudio = !audioUri.isNullOrBlank() || !voiceUri.isNullOrBlank()
                if(hasAudio){
                    num("Volume",100,0,200,"%",listOf(1,5,10))
                    num("Fade In",0,0,30,"s",listOf(1,5,10))
                    num("Fade Out",0,0,30,"s",listOf(1,5,10))
                    num("Pitch",0,-12,12,"st",listOf(1,2,4))
                    toggle("Mute")
                    toggle("Auto Ducking")
                    toggle("Noise Reduction")
                }
                panel.addView(button(if(isVoiceRecording) "Stop and Save Voiceover" else "Record Voiceover","Record voiceover with countdown and microphone level meter"){if(isVoiceRecording)stopVoiceRecording() else requestVoiceRecording()},lp(-1,dp(48)))
                if(isVoiceRecording){
                    panel.addView(ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal).also{recordingMeter=it;it.max=32767;it.progress=0},lp(-1,dp(18)))
                    panel.addView(label("Recording voiceover…",11,Color.LTGRAY))
                }
                addSoundEffectPicker(panel)

            }
            "Text"->{num("Text Size",22,8,120,"sp",listOf(1,5,10));num("Letter Spacing",0,-20,100,"",listOf(1,5,10));num("Line Spacing",100,50,300,"%",listOf(1,5,10));num("Outline",0,0,20,"px",listOf(1,2,5));num("Shadow",0,0,30,"px",listOf(1,2,5));num("Glow",0,0,30,"px",listOf(1,2,5));num("Background Opacity",0,0,100,"%",listOf(1,5,10));num("Corner Radius",0,0,60,"dp",listOf(1,5,10));pick("Font","Noto Sans","Noto Nastaliq Urdu","System");pick("Text Color","White","Yellow","Cyan","Green","Red");pick("Direction","RTL","LTR");pick("Alignment","Start","Center","End");pick("Animation In","None","Fade","Slide","Typewriter","Pop");pick("Animation Out","None","Fade","Slide","Pop");pick("Animation Loop","None","Fade","Pulse");num("Animation Duration",500,100,5000,"ms",listOf(100,250,500));panel.addView(button("Auto Captions (Urdu)","Recognize Urdu speech and add editable captions"){startAutoCaptions()},lp(-1,dp(48)));panel.addView(button("Edit Caption Text","Edit current caption text"){editCaptionText()},lp(-1,dp(48)));panel.addView(button("Export Captions as SRT","Show SRT captions"){saveCaptionsAsSrt()},lp(-1,dp(48)))}
            "Overlay"->{num("Opacity",100,0,100,"%",listOf(1,5,10));num("Mask Feather",0,0,100,"px",listOf(1,5,10));pick("Blend Mode","Normal","Screen","Overlay","Multiply");pick("Mask","None","Circle","Rectangle","Linear");toggle("Remove Background");toggle("Chroma Key");pick("Sticker","None","Star","Heart","Fire","Sparkle")}
            "FX"->{
                val modeRow = LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL; gravity=Gravity.CENTER_VERTICAL }
                modeRow.addView(button(if (fxMode == "Auto Motion") "✓ Auto Motion" else "Auto Motion", "Open Auto Motion controls") { fxMode = "Auto Motion"; openTool("FX") }, LinearLayout.LayoutParams(0, dp(48), 1f).apply { setMargins(dp(2), 0, dp(3), 0) })
                modeRow.addView(button(if (fxMode == "Effects") "✓ Effects" else "Effects", "Open video effects controls") { fxMode = "Effects"; openTool("FX") }, LinearLayout.LayoutParams(0, dp(48), 1f).apply { setMargins(dp(3), 0, dp(2), 0) })
                panel.addView(modeRow, lp(-1, dp(52)))
                if (fxMode == "Auto Motion") {
                    addAutoMotionControls(panel)
                } else {
                    addVideoEffectsControls(panel)
                    pick("Transition","None","Fade","Dissolve","Slide","Zoom","Flash")
                    num("Transition Duration",5,1,30,"×0.1s",listOf(1,2,5))
                }
            }
            "Filter"->{filterScope="all";addFilterPicker(panel,false)}
            "Clip Filter"->{filterScope="clip";addFilterPicker(panel,true)}
            "Adjust"->{panel.addView(button("Auto Enhance","Apply a conservative enhancement preset to export"){saveSnapshot();val enabled=!toolSettings.optBoolean("adjust.auto_enhance",false);toolSettings.put("adjust.auto_enhance",enabled);if(enabled){toolSettings.put("adjust.brightness",4);toolSettings.put("adjust.contrast",112);toolSettings.put("adjust.saturation",108);brightness=4;contrast=112;saturation=108}else{toolSettings.put("adjust.brightness",0);toolSettings.put("adjust.contrast",100);toolSettings.put("adjust.saturation",100);brightness=0;contrast=100;saturation=100};saveDraft();updatePreviewOverlays();announce(if(enabled)"Auto Enhance enabled for export" else "Auto Enhance disabled");openTool("Adjust")},lp(-1,dp(48)));listOf("Brightness","Contrast","Saturation","Exposure","Temperature","Tint","Highlights","Shadows","Sharpen","Vignette","Fade").forEach{num(it,if(it=="Contrast"||it=="Saturation")100 else 0,-100,200,"",listOf(1,5,10))}}
            "Ratio"->{panel.addView(button(if(toolSettings.optBoolean("ratio.auto_reframe_all",false)) "✓ Auto Reframe · Detect & Track" else "Auto Reframe · Detect & Track","Detect people in every clip and keep the subject centered while reframing to the selected aspect ratio") { runAutoReframe() },lp(-1,dp(48)));panel.addView(button("Reset Auto Reframe","Turn off subject tracking and restore normal framing") { saveSnapshot(); toolSettings.put("ratio.auto_reframe_all",false); previewMediaUris.forEach { toolSettings.remove(autoReframeTrackKey(it.toString())) }; applyTransform(); saveDraft(); announce("Auto Reframe disabled."); openTool("Ratio") },lp(-1,dp(42)));pick("Aspect Ratio","9:16","16:9","1:1","4:5","4:3","21:9");pick("Canvas Background","Smart Extend","Blur Low","Blur Medium","Blur High","Black","White","Navy","Purple","Gray","Green","Gradient 1","Gradient 2","Custom Image");panel.addView(label("Auto Reframe tracks detected people. If no person is detected, the full image is preserved without cropping.",11,Color.LTGRAY));panel.addView(button("Choose Background Image","Choose canvas image"){chooseFile("image/*",REQUEST_CANVAS)},lp(-1,dp(48)))}
            "Speed"->{pick("Speed Preset","0.25x","0.5x","1x","1.5x","2x","4x");num("Speed",100,20,800,"",listOf(10,50,100));pick("Speed Curve","None","Montage","Hero","Jump Cut")}
            "Audio Volume"->{panel.addView(numericStepper("Volume","audio.volume",100,0,200,"%",listOf(1,5,10)));panel.addView(toggleControl("Mute","audio.mute"),lp(-1,dp(46)))}
            "Audio Fade"->{
                panel.addView(numericStepper("Fade In","audio.fade_in",0,0,30,"s",listOf(1,5,10)))
                panel.addView(numericStepper("Fade Out","audio.fade_out",0,0,30,"s",listOf(1,5,10)))
                val selectedAudioUri = if (audioTargetTrack == "SFX/Voiceover") voiceUri else audioUri
                if (selectedAudioUri.isNullOrBlank()) {
                    addDisabledSilenceRemover(panel, "Import audio first")
                } else {
                    addSilenceRemoverControls(panel, selectedAudioUri, if (audioTargetTrack == "SFX/Voiceover") "Voiceover" else "Music")
                }
            }
            "Audio Enhance"->{panel.addView(toggleControl("Enhance Volume","audio.enhancer"),lp(-1,dp(46)));panel.addView(toggleControl("Noise Reduction","audio.noise_reduction"),lp(-1,dp(46)));panel.addView(toggleControl("AI Noise Removal","audio.noise_removal"),lp(-1,dp(46)));panel.addView(numericStepper("Bass Boost","audio.bass_boost",0,0,100,"%",listOf(1,5,10)))}
            "Clip Audio"->{
                val selectedVideo=previewMediaUris.getOrNull(currentPreviewIndex)
                if(selectedVideo==null || resolvedMediaMimeType(selectedVideo)?.startsWith("video/")!=true || !hasAudioTrack(selectedVideo)){
                    panel.addView(label("No original video audio track. Controls are disabled.",12,Color.LTGRAY))
                    listOf("Audio Volume","Enhance Audio","Audio Normalizer","Remove Noise","Silence Remover").forEach { title ->
                        panel.addView(button(title, "$title unavailable without original video audio") {}.apply { isEnabled=false; alpha=0.45f },lp(-1,dp(46)))
                    }
                }else{
                    val raw=selectedVideo.toString()
                    panel.addView(label("ORIGINAL VIDEO AUDIO · CLIP ${currentPreviewIndex+1}",11,Color.LTGRAY),lp(-1,dp(26)))
                    panel.addView(numericStepper("Audio Volume","audio.clip_volume",100,0,200,"%",listOf(1,5,10)))
                    panel.addView(toggleControl("Enhance Audio",videoAudioKey("enhance",raw)),lp(-1,dp(46)))
                    panel.addView(button("Audio Normalizer","Normalize only this video's original audio"){normalizeAudioTracks(listOf(raw),"Selected video audio")},lp(-1,dp(46)))
                    panel.addView(toggleControl("Remove Noise",videoAudioKey("remove_noise",raw)),lp(-1,dp(46)))
                    addSilenceRemoverControls(panel,raw,"Original video audio")
                    panel.addView(label("Applies only to this video's built-in audio, never Music, SFX or Voiceover.",10,Color.LTGRAY))
                }
            }
            "Pro"->{ }
        }
    }


    private fun changeSelectedClipDuration(deltaMs: Long) {
        val uri = previewMediaUris.getOrNull(currentPreviewIndex) ?: return
        val raw = uri.toString()
        val isImage = (resolvedMediaMimeType(uri) ?: "").startsWith("image/")
        saveSnapshot()
        if (isImage) {
            val key = "edit.clip_duration." + raw.hashCode()
            val current = toolSettings.optLong(key, imagePreviewDurationMs)
            toolSettings.put(key, (current + deltaMs).coerceIn(1000L, 60000L))
        } else {
            val sourceDuration = mediaDurationMs(uri).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
            val trim = clipTrimFor(currentPreviewIndex, sourceDuration.toLong())
            val nextEnd = (trim.endMs.toLong() + deltaMs).coerceIn((trim.startMs + 1000).toLong().coerceAtMost(sourceDuration.toLong()), sourceDuration.toLong())
            clipTrims[clipStateKey(currentPreviewIndex)] = ClipTrim(trim.startMs, nextEnd.toInt())
            trimStartMs = trim.startMs
            trimEndMs = nextEnd.toInt()
        }
        currentClipTimelineStartMs = (0 until currentPreviewIndex).sumOf { clipDurationMs(it) }
        playhead = currentClipTimelineStartMs
        saveDraft()
        render()
        announce("Clip duration updated to " + clock(clipDurationMs(currentPreviewIndex)))
    }

    private fun resetSelectedClipDuration() {
        val uri = previewMediaUris.getOrNull(currentPreviewIndex) ?: return
        saveSnapshot()
        val raw = uri.toString()
        if ((resolvedMediaMimeType(uri) ?: "").startsWith("image/")) {
            toolSettings.remove("edit.clip_duration." + raw.hashCode())
        } else {
            clipTrims.remove(clipStateKey(currentPreviewIndex))
            val sourceDuration = mediaDurationMs(uri).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
            val firstVideoIndex = firstVideoClipIndex()
            if (currentPreviewIndex == firstVideoIndex) {
                trimStartMs = 0
                trimEndMs = sourceDuration
            }
        }
        currentClipTimelineStartMs = (0 until currentPreviewIndex).sumOf { clipDurationMs(it) }
        playhead = currentClipTimelineStartMs
        saveDraft()
        openTool("Clip Duration")
        announce("Clip duration reset.")
    }

    private fun showSplitNumberDialog(title:String,hint:String,initial:String,integerOnly:Boolean,onValue:(String)->Unit){
        val field=EditText(this).apply{setSingleLine(true);setText(initial);this.hint=hint;inputType=if(integerOnly)android.text.InputType.TYPE_CLASS_NUMBER else android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL;setTextColor(Color.WHITE);setHintTextColor(Color.GRAY)}
        AlertDialog.Builder(this).setTitle(title).setView(field).setNegativeButton("Cancel",null).setPositiveButton("Continue"){_,_->onValue(field.text.toString().trim())}.show()
    }

    private fun addVideoSplitAt(index:Int,sourcePositionMs:Long){
        if(index !in previewMediaUris.indices){announce("Select a video clip first.");return}
        val uri=previewMediaUris[index]
        val duration=mediaDurationMs(uri).coerceAtLeast(1L)
        val range=clipTrimFor(index,duration)
        val point=sourcePositionMs.coerceIn(range.startMs.toLong(),range.endMs.toLong())
        if(point-range.startMs<100L||range.endMs-point<100L){announce("Move the split at least 0.1 seconds inside the clip.");return}
        val list=clipSplits[clipStateKey(index)]
        if(list?.any{kotlin.math.abs(it-point)<80L}==true){announce("A split already exists near this position.");return}
        saveSnapshot();val points=clipSplits.getOrPut(clipStateKey(index)){mutableListOf()};points.add(point);points.sort();saveDraft()
        announce("Clip "+(index+1)+" split at "+clock(point)+".");openTool("Split")
    }

    private fun splitVideoClipBatch(indices:List<Int>,referenceIndex:Int){
        if(indices.isEmpty()||referenceIndex !in previewMediaUris.indices){announce("No video clips are available.");return}
        val refDuration=mediaDurationMs(previewMediaUris[referenceIndex]).coerceAtLeast(1L)
        val refRange=clipTrimFor(referenceIndex,refDuration)
        val refPoint=currentPreviewSourceStartMs+((playhead-currentClipTimelineStartMs).coerceAtLeast(0L)*playbackSpeed.coerceIn(0.2f,8f)).toLong()
        val fraction=((refPoint-refRange.startMs).toDouble()/(refRange.endMs-refRange.startMs).coerceAtLeast(1)).coerceIn(0.001,0.999)
        val additions=indices.distinct().filter{it in previewMediaUris.indices}.mapNotNull{index->
            val uri=previewMediaUris[index];val range=clipTrimFor(index,mediaDurationMs(uri).coerceAtLeast(1L))
            val point=range.startMs+(fraction*(range.endMs-range.startMs)).toLong()
            if(point-range.startMs>=100L&&range.endMs-point>=100L)index to point else null
        }
        if(additions.isEmpty()){announce("Split position is too close to a clip edge.");return}
        saveSnapshot();additions.forEach{(index,point)->val list=clipSplits.getOrPut(clipStateKey(index)){mutableListOf()};if(list.none{kotlin.math.abs(it-point)<80L})list.add(point);list.sort()}
        saveDraft();announce("Split points added to "+additions.size+" video clips.");openTool("Split")
    }

    private fun showBatchSplitDialog(referenceIndex:Int){
        val indices=previewMediaUris.indices.filter{(resolvedMediaMimeType(previewMediaUris[it])?:"").startsWith("video/")}
        if(indices.isEmpty()){announce("No video clips are available.");return}
        val labels=indices.map{"Video clip "+(it+1)}.toTypedArray();val checked=BooleanArray(indices.size){true}
        AlertDialog.Builder(this).setTitle("Choose clips for batch split").setMultiChoiceItems(labels,checked){_,which,value->checked[which]=value}
            .setNegativeButton("Cancel",null).setPositiveButton("Split selected"){_,_->splitVideoClipBatch(indices.filterIndexed{i,_->checked[i]},referenceIndex)}.show()
    }

    private fun trimSelectedSide(index:Int,sourcePositionMs:Long,keepRight:Boolean){
        if(index !in previewMediaUris.indices)return
        val range=clipTrimFor(index,mediaDurationMs(previewMediaUris[index]).coerceAtLeast(1L))
        val point=sourcePositionMs.coerceIn(range.startMs.toLong(),range.endMs.toLong())
        if(point-range.startMs<100L||range.endMs-point<100L){announce("Playhead must leave at least 0.1 seconds on both sides.");return}
        saveSnapshot();val next=if(keepRight)ClipTrim(point.toInt(),range.endMs)else ClipTrim(range.startMs,point.toInt())
        clipTrims[clipStateKey(index)]=next;clipSplits[clipStateKey(index)]?.removeAll{it<=next.startMs||it>=next.endMs}
        if(index==firstVideoClipIndex()){trimStartMs=next.startMs;trimEndMs=next.endMs}
        currentClipTimelineStartMs=(0 until currentPreviewIndex).sumOf{clipDurationMs(it)};playhead=currentClipTimelineStartMs
        saveDraft();render();announce(if(keepRight)"Left portion deleted. Right portion kept."else"Right portion deleted. Left portion kept.")
    }

    private fun projectMediaFile(prefix:String,extension:String):File{val dir=File(filesDir,"project-media").apply{mkdirs()};return File(dir,"$prefix-${System.currentTimeMillis()}.$extension")}
    private fun deleteSelectedClip(){
        if(previewMediaUris.size<=1){announce("At least one source clip must remain.");return}
        saveSnapshot();val a=previewMediaUris.toMutableList();a.removeAt(currentPreviewIndex);previewMediaUris=a;if(currentPreviewIndex in previewClipIds.indices){val removedKey=ClipInstanceIdentity.key(previewClipIds.removeAt(currentPreviewIndex));clipTrims.remove(removedKey);clipSplits.remove(removedKey)};currentPreviewIndex=currentPreviewIndex.coerceAtMost(a.lastIndex);savedMediaOrder=a.map{it.toString()};saveDraft();render();announce("Clip deleted.")
    }
    private fun freezeCurrentFrame() {
        val uri = previewMediaUris.getOrNull(currentPreviewIndex) ?: return
        var outputFile: File? = null
        runCatching {
            val retriever = MediaMetadataRetriever()
            val bitmap = try {
                retriever.setDataSource(this, uri)
                val timeUs = (currentVideoPositionMs() ?: 0L).coerceAtLeast(0L) * 1_000L
                val width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull()?.coerceAtLeast(1) ?: 640
                val height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull()?.coerceAtLeast(1) ?: 640
                val scale = minOf(1f, 1280f / maxOf(width, height).toFloat())
                val targetWidth = (width * scale).toInt().coerceAtLeast(1)
                val targetHeight = (height * scale).toInt().coerceAtLeast(1)
                if (Build.VERSION.SDK_INT >= 27) {
                    retriever.getScaledFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, targetWidth, targetHeight)
                } else {
                    retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                }
            } finally {
                retriever.release()
            } ?: run {
                announce("Could not capture this frame.")
                return
            }
            val file = projectMediaFile("freeze-frame", "jpg")
            outputFile = file
            try {
                FileOutputStream(file).use { stream ->
                    if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 94, stream)) {
                        throw IllegalStateException("Could not write the captured frame.")
                    }
                }
            } finally {
                bitmap.recycle()
            }
            saveSnapshot()
            val frozen = FileProvider.getUriForFile(this, "${packageName}.fileprovider", file)
            val updated = previewMediaUris.toMutableList()
            updated.add(currentPreviewIndex + 1, frozen)
            previewMediaUris = updated
            previewClipIds.add(currentPreviewIndex + 1, ClipInstanceIdentity.newId())
            savedMediaOrder = updated.map { it.toString() }
            currentPreviewIndex++
            saveDraft()
            render()
            announce("Freeze frame inserted as a still clip.")
        }.onFailure {
            outputFile?.delete()
            announce("Freeze frame failed: " + (it.message ?: "unknown error"))
        }
    }
    private fun extractSelectedAudio(){
        val uri=previewMediaUris.getOrNull(currentPreviewIndex)?:return
        val file=projectMediaFile("extracted-audio","m4a")
        var extractor:MediaExtractor?=null;var muxer:MediaMuxer?=null
        runCatching{
            extractor=MediaExtractor().apply{setDataSource(this@EditorActivity,uri,null)}
            val ex=extractor?:throw IllegalStateException("Could not read selected clip")
            val index=(0 until ex.trackCount).firstOrNull{ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/")==true}?:throw IllegalStateException("Selected clip has no audio track")
            ex.selectTrack(index);muxer=MediaMuxer(file.absolutePath,MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val track=muxer!!.addTrack(ex.getTrackFormat(index));muxer!!.start()
            val buffer=ByteBuffer.allocate(1024*1024);val info=MediaCodec.BufferInfo()
            while(true){buffer.clear();val size=ex.readSampleData(buffer,0);if(size<0)break;val sampleFlags=ex.sampleFlags;if(sampleFlags and MediaExtractor.SAMPLE_FLAG_ENCRYPTED!=0)throw IllegalStateException("Encrypted audio samples cannot be extracted");info.offset=0;info.size=size;info.presentationTimeUs=ex.sampleTime;info.flags=0;if(sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC!=0)info.flags=info.flags or MediaCodec.BUFFER_FLAG_KEY_FRAME;if(sampleFlags and MediaExtractor.SAMPLE_FLAG_PARTIAL_FRAME!=0)info.flags=info.flags or MediaCodec.BUFFER_FLAG_PARTIAL_FRAME;muxer!!.writeSampleData(track,buffer,info);ex.advance()}
            muxer!!.stop()
             val extractedUri=FileProvider.getUriForFile(this,"${packageName}.fileprovider",file).toString()
             saveSnapshot()
             when {
                 voiceUri.isNullOrBlank() -> { audioTargetTrack="SFX/Voiceover";voiceStartMs=playhead;voiceUri=extractedUri;prepareAudioTrack(Uri.parse(extractedUri),true) }
                 audioUri.isNullOrBlank() -> { audioTargetTrack="Music";audioStartMs=playhead;audioUri=extractedUri;prepareAudioTrack(Uri.parse(extractedUri),false) }
                 else -> throw IllegalStateException("Both Music and SFX/Voiceover tracks already contain audio. Remove or move one track before extracting another layer.")
             }
             saveDraft()
             announce(if(audioTargetTrack=="Music") "Audio extracted to a separate Music timeline layer." else "Audio extracted to a separate SFX/Voiceover timeline layer.")
        }.onFailure{announce("Audio extraction failed: "+(it.message?:"unknown error"))}
        runCatching{muxer?.release()};runCatching{extractor?.release()}
    }
    private fun generateSfx(name: String, applyToTimeline: Boolean = true) {
        val preset = VcsPresetCatalog.sounds.firstOrNull { it.name == name }
        if (preset == null) { announce("Sound effect preset not found."); return }
        val rate = 44100
        val count = (rate * preset.durationMs / 1000.0).toInt().coerceAtLeast(1)
        val file = projectMediaFile("sfx-" + name.lowercase().replace(" ", "-"), "wav")
        runCatching {
            FileOutputStream(file).use { out ->
                fun le16(v: Int) { out.write(v and 255); out.write((v shr 8) and 255) }
                fun le32(v: Int) { le16(v and 65535); le16(v ushr 16) }
                out.write("RIFF".toByteArray()); le32(36 + count * 2); out.write("WAVEfmt ".toByteArray())
                le32(16); le16(1); le16(1); le32(rate); le32(rate * 2); le16(2); le16(16)
                out.write("data".toByteArray()); le32(count * 2)
                for (i in 0 until count) {
                    val t = i.toDouble() / rate
                    val progress = i.toDouble() / count
                    val frequency = preset.startHz + (preset.endHz - preset.startHz) * progress
                    val phase = 2.0 * PI * frequency * t
                    val envelope = when (preset.wave) {
                        "click" -> exp(-progress * 32.0)
                        "double" -> if (progress < 0.28 || (progress > 0.48 && progress < 0.72)) exp(-((progress % 0.48) * 24.0)) else 0.0
                        "pop", "knock", "croak" -> exp(-progress * 10.0)
                        "boom", "thunder" -> exp(-progress * 3.2)
                        "ping", "chime" -> exp(-progress * 3.8)
                        "noise", "crash" -> (1.0 - progress * 0.45).coerceAtLeast(0.0)
                        "rise" -> progress * progress
                        "fall" -> (1.0 - progress).coerceAtLeast(0.0)
                        "reverse" -> progress
                        else -> (1.0 - progress * 0.72).coerceAtLeast(0.0)
                    }
                    val wave = when (preset.wave) {
                        "noise", "crash", "thunder" -> Random.nextDouble(-1.0, 1.0)
                        "buzz" -> sin(phase) * 0.65 + sin(phase * 2.0) * 0.25 + sin(phase * 3.0) * 0.1
                        "chirp" -> sin(phase) * sin(PI * progress).coerceAtLeast(0.0)
                        "double" -> sin(phase) * if (progress < 0.28 || (progress > 0.48 && progress < 0.72)) 1.0 else 0.0
                        else -> sin(phase)
                    }
                    val amplitude = when (preset.category) { "Impact" -> 0.9; "UI" -> 0.62; "Nature" -> 0.42; "Ambient" -> 0.30; else -> 0.68 }
                    val sample = (wave * envelope * amplitude * 26000.0).toInt().coerceIn(-32768, 32767)
                    le16(sample and 65535)
                }
            }
            if (!applyToTimeline) {
                stopSfxPreview()
                val player = MediaPlayer()
                player.setDataSource(file.absolutePath)
                player.setOnCompletionListener { completed ->
                    runCatching { completed.release() }
                    if (sfxPreviewPlayer === completed) sfxPreviewPlayer = null
                }
                player.prepare(); sfxPreviewPlayer = player; player.start()
                announce("Playing " + name + " preview. Nothing has been added to the project.")
            } else {
                stopSfxPreview(); saveSnapshot(); audioTargetTrack = "SFX/Voiceover"; voiceStartMs = playhead
                voiceUri = FileProvider.getUriForFile(this, packageName + ".fileprovider", file).toString()
                prepareAudioTrack(Uri.parse(voiceUri), true); saveDraft()
                announce(name + " added to SFX and Voiceover track."); openTool("Audio")
            }
        }.onFailure { announce("Could not generate sound effect: " + (it.message ?: "unknown error")) }
    }
    private fun requestVoiceRecording(){if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO),8104);return};startVoiceCountdown()}
    private fun startVoiceCountdown(){var count=3;val task=object:Runnable{override fun run(){if(count>0){announce(count.toString());count--;recordingHandler.postDelayed(this,1000)}else startVoiceRecorder()}};task.run()}
    private fun startVoiceRecorder(){
        saveSnapshot()
        voiceRecordingStartMs = playhead
        val file=projectMediaFile("voiceover","m4a")
        runCatching{val r=MediaRecorder();r.setAudioSource(if(toolSettings.optBoolean("audio.noise_reduction",false))MediaRecorder.AudioSource.VOICE_COMMUNICATION else MediaRecorder.AudioSource.MIC);r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);r.setAudioEncodingBitRate(128000);r.setAudioSamplingRate(44100);r.setOutputFile(file.absolutePath);r.prepare();r.start();voiceRecorder=r;voiceRecordingFile=file;isVoiceRecording=true;announce("Recording started");recordingMeterTask=object:Runnable{override fun run(){recordingMeter?.progress=runCatching{voiceRecorder?.maxAmplitude?:0}.getOrDefault(0).coerceIn(0,32767);if(isVoiceRecording)recordingHandler.postDelayed(this,120)}};recordingMeterTask?.run();openTool("Audio")}.onFailure{announce("Could not start voice recording: "+(it.message?:"unknown error"))}
    }
    private fun stopVoiceRecording(refreshSheet:Boolean=true){
        val file=voiceRecordingFile;runCatching{voiceRecorder?.stop()}.onFailure{announce("Recording was too short or could not be saved.")};runCatching{voiceRecorder?.release()};voiceRecorder=null;isVoiceRecording=false;recordingMeterTask?.let{recordingHandler.removeCallbacks(it)}
        if(file!=null&&file.exists()&&file.length()>1024)runCatching{voiceStartMs=voiceRecordingStartMs;voiceUri=FileProvider.getUriForFile(this,"${packageName}.fileprovider",file).toString();prepareAudioTrack(Uri.parse(voiceUri),true);saveDraft();announce("Voiceover saved to SFX and Voiceover track.")}.onFailure{announce("Voiceover could not be added to timeline.")}else announce("No usable recording was created.")
        if(refreshSheet)openTool("Audio")
    }
    private fun startAutoCaptions(){
        if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO),8105);return}
        if(!SpeechRecognizer.isRecognitionAvailable(this)){announce("Speech recognition is not available on this device.");return}
        runCatching{speechRecognizer?.destroy();speechRecognizer=SpeechRecognizer.createSpeechRecognizer(this).apply{setRecognitionListener(object:RecognitionListener{
            override fun onReadyForSpeech(params:Bundle?){announce("Listening for Urdu captions")};override fun onBeginningOfSpeech(){};override fun onRmsChanged(rmsdB:Float){};override fun onBufferReceived(buffer:ByteArray?){};override fun onEndOfSpeech(){};override fun onError(error:Int){announce("Speech recognition ended. Error "+error)};override fun onResults(results:Bundle?){addRecognizedCaption(results)};override fun onPartialResults(partialResults:Bundle?){partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.let{announce(it)}};override fun onEvent(eventType:Int,params:Bundle?){}
        })};val i=Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply{putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);putExtra(RecognizerIntent.EXTRA_LANGUAGE,"ur-PK");putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE,"ur-PK");putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS,true);putExtra(RecognizerIntent.EXTRA_MAX_RESULTS,3)};speechRecognizer?.startListening(i)}.onFailure{announce("Could not start speech recognition: "+(it.message?:"unknown error"))}
    }
    private fun addRecognizedCaption(results:Bundle?){val spoken=results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim().orEmpty();if(spoken.isBlank())return;saveSnapshot();val captions=toolSettings.optJSONArray("text.captions")?:JSONArray();captions.put(JSONObject().put("startMs",playhead).put("endMs",playhead+3000L).put("text",spoken).put("direction","RTL"));toolSettings.put("text.captions",captions);textOverlay=spoken;saveDraft();updatePreviewOverlays();announce("Urdu caption added: "+spoken)}
    private fun editCaptionText(){val field=EditText(this).apply{setText(textOverlay);setTextDirection(View.TEXT_DIRECTION_RTL);textAlignment=View.TEXT_ALIGNMENT_VIEW_START;minLines=3;setTextColor(Color.WHITE)};AlertDialog.Builder(this).setTitle("Edit Urdu caption").setView(field).setNegativeButton("Cancel",null).setPositiveButton("Save"){_,_->saveSnapshot();textOverlay=field.text.toString();val a=toolSettings.optJSONArray("text.captions")?:JSONArray();a.put(JSONObject().put("startMs",playhead).put("endMs",playhead+3000L).put("text",textOverlay).put("direction",toolSettings.optString("text.direction","RTL")));toolSettings.put("text.captions",a);saveDraft();updatePreviewOverlays();announce("Caption updated")}.show()}
    private fun saveCaptionsAsSrt(){
        val a=toolSettings.optJSONArray("text.captions")?:JSONArray()
        if(a.length()==0){announce("There are no captions to export.");return}
        fun stamp(ms:Long):String{val v=ms.coerceAtLeast(0);return String.format(java.util.Locale.US,"%02d:%02d:%02d,%03d",v/3600000,(v/60000)%60,(v/1000)%60,v%1000)}
        val nl=System.lineSeparator();saveSnapshot()
        val srt=(0 until a.length()).joinToString(nl+nl){n->val o=a.getJSONObject(n);"${n+1}"+nl+stamp(o.optLong("startMs"))+" --> "+stamp(o.optLong("endMs"))+nl+o.optString("text")}
        toolSettings.put("text.srt",srt);saveDraft()
        runCatching{
            val file=projectMediaFile("captions","srt");file.writeText(srt)
            val uri=FileProvider.getUriForFile(this,"${packageName}.fileprovider",file)
            val share=Intent(Intent.ACTION_SEND).apply{type="application/x-subrip";putExtra(Intent.EXTRA_STREAM,uri);addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)}
            startActivity(Intent.createChooser(share,"Share SRT captions"))
        }.onFailure{announce("SRT saved but could not be shared: "+(it.message?:"unknown error"))}
    }
    private fun firstVideoDurationMs(): Int {
        val raw = intent.getStringArrayListExtra(EXTRA_MEDIA_URIS).orEmpty()
            .firstOrNull { resolvedMediaMimeType(Uri.parse(it))?.startsWith("video/") == true }
            ?: return 5000
        return runCatching {
            MediaMetadataRetriever().let { retriever ->
                try {
                    retriever.setDataSource(this, Uri.parse(raw))
                    (retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 5000L)
                        .coerceIn(1L, Int.MAX_VALUE.toLong()).toInt()
                } finally { retriever.release() }
            }
        }.getOrDefault(5000)
    }

    private fun toolSlider(title:String,min:Int,max:Int,current:Int,displayValue:(Int)->String = { it.toString() },change:(Int)->Unit):View {
        val box=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL }
        val readout=label(title+": "+displayValue(current),11,Color.WHITE)
        box.addView(readout,lp(-1,dp(22)))
        box.addView(SeekBar(this).apply {
            this.max=(max-min).coerceAtLeast(1);progress=(current-min).coerceIn(0,this.max);contentDescription=title+" slider"
            setOnSeekBarChangeListener(object:SeekBar.OnSeekBarChangeListener{
                override fun onProgressChanged(seek:SeekBar?,value:Int,fromUser:Boolean){if(fromUser){val v=min+value;readout.text=getString(R.string.title_value,title,displayValue(v));change(v)}}
                override fun onStartTrackingTouch(seek:SeekBar?){saveSnapshot()}
                override fun onStopTrackingTouch(seek:SeekBar?){saveDraft()}
            })
        },lp(-1,dp(34)))
        return box
    }

    private fun prepareAudioTrack(uri: Uri, isVoice: Boolean) {
        runCatching {
            val player = MediaPlayer()
            player.setDataSource(this, uri)
            player.isLooping = !isVoice
            if (isVoice) {
                releaseAudioEffects(true)
                releaseOwnedMediaPlayer(voicePlayer)
                voicePlayer = player
            } else {
                releaseAudioEffects(false)
                releaseOwnedMediaPlayer(audioPlayer)
                audioPlayer = player
            }
            player.setOnPreparedListener { prepared ->
                val isCurrentPlayer = if (isVoice) voicePlayer === prepared else audioPlayer === prepared
                if (!isCurrentPlayer || !previewPlayerLifecycle.isPlaybackAllowed()) {
                    runCatching { prepared.pause() }
                    return@setOnPreparedListener
                }
                val duck = toolSettings.optBoolean("audio.auto_ducking", false) && voiceUri != null && !isVoice
                val normalizedGain = audioNormalizationGain(uri.toString())
                val volume = if (audioMuted) 0f else ((if (isVoice) voiceVolume else audioVolume) * normalizedGain * (if (duck) 0.28f else 1f)).coerceIn(0f, 1f)
                prepared.setVolume(volume, volume)
                applyRealtimeAudioEffects(prepared, isVoice)
                val pitch = toolSettings.optInt("audio.pitch", 0)
                runCatching { prepared.playbackParams = PlaybackParams().setPitch(Math.pow(2.0, pitch / 12.0).toFloat()) }
                val startOffset = if (isVoice) voiceStartMs else audioStartMs
                syncAudioPlayer(prepared, startOffset, isVoice)
            }
            player.setOnErrorListener { failedPlayer, _, _ ->
                val isCurrentPlayer = if (isVoice) voicePlayer === failedPlayer else audioPlayer === failedPlayer
                if (isCurrentPlayer) {
                    if (isVoice) voicePlayer = null else audioPlayer = null
                    releaseOwnedMediaPlayer(failedPlayer)
                    announce(if (isVoice) "Voiceover audio could not be played." else "Music audio could not be played.")
                } else {
                    releaseOwnedMediaPlayer(failedPlayer)
                }
                true
            }
            player.prepareAsync()
        }.onFailure {
            announce(if (isVoice) "Voiceover audio could not be opened." else "Music audio could not be opened.")
        }
    }

    private fun chooseFile(type:String,request:Int) {
        saveSnapshot()
        startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE);this.type=type
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        },request)
    }

    private fun ensureBackgroundRemoved(rawUri: String) {
        if (backgroundRemovalUri == rawUri && backgroundRemovedBitmap != null) return
        if (backgroundRemovalInProgress) return
        if (!hasMemoryHeadroom("Background removal")) return
        if (!HeavyProcessingPolicy.mayStartAnotherOperation(
                activeDenoiseTransformer != null, activeTransformer != null, activeAutoMotion, activeAutoTransitions,
                audioNormalizationInProgress, autoReframeThread != null || autoKeyframeThread != null
            )) {
            announce("Another media processing operation is already running.")
            pendingExportAfterBackgroundRemoval = false
            return
        }
        pausePreviewForHeavyProcessing()
        val operationToken = backgroundRemovalGuard.begin()
        backgroundRemovalInProgress = true
        announce("AI background removal started")
        val source = runCatching {
            decodeBitmapBounded(Uri.parse(rawUri), 1024)
        }.getOrNull()
        if (source == null) {
            backgroundRemovalInProgress = false
            pendingExportAfterBackgroundRemoval = false
            announce("Could not read the overlay image for background removal")
            return
        }
        selfieSegmenter.process(InputImage.fromBitmap(source, 0))
            .addOnSuccessListener { mask ->
                if (!backgroundRemovalGuard.isCurrent(operationToken) || isFinishing || isDestroyed) {
                    source.recycle()
                    return@addOnSuccessListener
                }
                runCatching {
                    val maskBuffer = mask.buffer.duplicate().order(ByteOrder.nativeOrder())
                    val maskWidth = mask.width
                    val maskHeight = mask.height
                    val pixels = IntArray(source.width * source.height)
                    source.getPixels(pixels, 0, source.width, 0, 0, source.width, source.height)
                    for (y in 0 until source.height) {
                        val my = (y.toLong() * maskHeight / source.height).toInt().coerceIn(0, maskHeight - 1)
                        for (x in 0 until source.width) {
                            val mx = (x.toLong() * maskWidth / source.width).toInt().coerceIn(0, maskWidth - 1)
                            val confidence = maskBuffer.getFloat((my * maskWidth + mx) * 4).coerceIn(0f, 1f)
                            val index = y * source.width + x
                            val color = pixels[index]
                            pixels[index] = Color.argb((confidence * 255f).toInt(), Color.red(color), Color.green(color), Color.blue(color))
                        }
                    }
                    Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888).also {
                        it.setPixels(pixels, 0, source.width, 0, 0, source.width, source.height)
                    }
                }.onSuccess { processed ->
                    backgroundRemovedBitmap?.takeIf { it !== processed }?.recycle()
                    backgroundRemovedBitmap = processed
                    backgroundRemovalUri = rawUri
                    backgroundRemovalInProgress = false
                    source.recycle()
                    updatePreviewOverlays()
                    announce("AI background removal completed")
                    if (pendingExportAfterBackgroundRemoval) {
                        pendingExportAfterBackgroundRemoval = false
                        exportProject()
                    }
                }.onFailure { error ->
                    backgroundRemovalInProgress = false
                    pendingExportAfterBackgroundRemoval = false
                    source.recycle()
                    announce("Background removal failed: " + (error.message ?: "unknown error"))
                }
            }
            .addOnFailureListener { error ->
                if (!backgroundRemovalGuard.isCurrent(operationToken) || isFinishing || isDestroyed) {
                    source.recycle()
                    return@addOnFailureListener
                }
                backgroundRemovalInProgress = false
                pendingExportAfterBackgroundRemoval = false
                source.recycle()
                announce("Background removal failed: " + (error.message ?: "unknown error"))
            }
    }

    private fun addPreviewOverlays() {
        flashOverlay = null
        shakeAnimator?.cancel();shakeAnimator=null
        if(fxPreset=="Shake"&&canvasContainer!=null){shakeAnimator=ObjectAnimator.ofFloat(canvasContainer,View.TRANSLATION_X,-dp(4).toFloat(),dp(4).toFloat()).apply{duration=90;repeatMode=android.animation.ValueAnimator.REVERSE;repeatCount=android.animation.ValueAnimator.INFINITE;start()}}
        if(Build.VERSION.SDK_INT>=31){val activeClipRaw=previewMediaUris.getOrNull(currentPreviewIndex)?.toString();val clipEffectId=activeClipRaw?.let{toolSettings.optString("fx.effect.clip."+it.hashCode(),"")}.orEmpty();val activeEffectId=VcsEffectRenderer.effectivePresetId(toolSettings.optString("fx.effect_id",""),clipEffectId,previewEffectId);val activeEffect=VcsEffectCatalog.find(activeEffectId);val bgBlur=when(toolSettings.optString("ratio.canvas_background","")){"Blur Low"->3f;"Blur Medium"->7f;"Blur High"->12f;"Smart Extend"->18f;else->0f};val effectBlur=if(activeEffect?.family==VcsEffectCatalog.Family.SOFT_BLUR)1.5f+activeEffect.intensity.coerceIn(0.12f,0.95f)*18f else 0f;val radius=maxOf(bgBlur,if(fxPreset=="Blur")7f else 0f,effectBlur);val clipFilterName=previewMediaUris.getOrNull(currentPreviewIndex)?.toString()?.let{toolSettings.optString("filter.clip."+it.hashCode(),"")}.orEmpty();val filterName=previewFilterName?:if(filterScope=="clip"&&clipFilterName.isNotBlank())clipFilterName else toolSettings.optString("filter.filter",filterPreset);val filter=VcsPresetCatalog.filters.firstOrNull{it.name==filterName};val effectContrast=if(activeEffect?.family==VcsEffectCatalog.Family.CONTRAST)1f+activeEffect.intensity.coerceIn(0.12f,0.95f)*0.85f else if(activeEffect?.family==VcsEffectCatalog.Family.COLOR_GRADE)1f+activeEffect.intensity.coerceIn(0.12f,0.95f)*0.45f else 1f;val contrastFactor=(contrast.coerceIn(0,200)/100f)*(filter?.contrast?:1f)*effectContrast;val filterSaturation=1f+(filter?.saturation?:0f)/100f;val effectSaturation=when(activeEffect?.family){VcsEffectCatalog.Family.MONOCHROME->0f;VcsEffectCatalog.Family.COLOR_GRADE->(1f+(activeEffect.secondary.coerceIn(-0.7f,0.7f)*0.55f+activeEffect.intensity*0.18f)).coerceIn(0f,2f);else->1f};val effectiveSaturation=(saturation.coerceIn(0,200)/100f*filterSaturation*effectSaturation).coerceIn(0f,2f);val effectLightness=if(activeEffect?.family==VcsEffectCatalog.Family.COLOR_GRADE)activeEffect.secondary.coerceIn(-0.7f,0.7f)*14f else 0f;val effectiveLightness=(brightness+(filter?.lightness?:0f)+effectLightness).coerceIn(-100f,100f);val offset=(1f-contrastFactor)*128f+effectiveLightness*2.55f;val colorMatrix=android.graphics.ColorMatrix().apply{setSaturation(effectiveSaturation);postConcat(android.graphics.ColorMatrix(floatArrayOf(contrastFactor,0f,0f,0f,offset,0f,contrastFactor,0f,0f,offset,0f,0f,contrastFactor,0f,offset,0f,0f,0f,1f,0f)));val tintAlpha=((filter?.tintAlpha?:0).coerceIn(0,255))/255f;if(tintAlpha>0f){val tint=filter?.tintRgb?:Color.BLACK;postConcat(android.graphics.ColorMatrix(floatArrayOf(1f-tintAlpha,0f,0f,0f,Color.red(tint)*tintAlpha,0f,1f-tintAlpha,0f,0f,Color.green(tint)*tintAlpha,0f,0f,1f-tintAlpha,0f,Color.blue(tint)*tintAlpha,0f,0f,0f,1f,0f)))} };val colorEffect=RenderEffect.createColorFilterEffect(android.graphics.ColorMatrixColorFilter(colorMatrix));val blurEffect=if(radius>0f)RenderEffect.createBlurEffect(radius,radius,Shader.TileMode.CLAMP)else null;canvasContainer?.setRenderEffect(if(blurEffect!=null)RenderEffect.createChainEffect(colorEffect,blurEffect)else colorEffect)}
        overlayUri?.let { raw ->
            val overlayType=resolvedMediaMimeType(Uri.parse(raw))?: ""
            if(overlayType.startsWith("video/")){
                val pip=VideoView(this).apply{
                    alpha=toolSettings.optInt("overlay.opacity",100).coerceIn(0,100)/100f
                    setOnPreparedListener{player->player.isLooping=false;player.setVolume(0f,0f);if(previewPlaying)start()else pause()}
                    contentDescription="Picture in picture video overlay"
                    setVideoURI(Uri.parse(raw))
                }
                overlayVideoView=pip;(canvasContainer?:preview).addView(pip,FrameLayout.LayoutParams(dp(140),dp(140),Gravity.TOP or Gravity.END))
            }else{
            val removeBg = toolSettings.optBoolean("overlay.remove_background", false)
            val bitmap = if (removeBg && backgroundRemovalUri == raw) backgroundRemovedBitmap else
                runCatching { decodeBitmapBounded(Uri.parse(raw), 1024) }.getOrNull()
            if (removeBg && backgroundRemovedBitmap == null) ensureBackgroundRemoved(raw)
            if(bitmap!=null) (canvasContainer ?: preview).addView(ImageView(this).apply {
                setImageBitmap(applyOverlayMask(if(!removeBg && toolSettings.optBoolean("overlay.chroma_key",false))applyGreenScreenKey(bitmap) else bitmap))
                alpha=toolSettings.optInt("overlay.opacity",opacity).coerceIn(0,100)/100f
                scaleType=ImageView.ScaleType.FIT_CENTER;contentDescription="Overlay image"
                val mask=toolSettings.optString("overlay.mask","None")
                if(mask=="Circle"){outlineProvider=object:android.view.ViewOutlineProvider(){override fun getOutline(view:View,outline:android.graphics.Outline){outline.setOval(0,0,view.width,view.height)}};clipToOutline=true}
                else if(mask=="Rectangle"){outlineProvider=android.view.ViewOutlineProvider.BACKGROUND;clipToOutline=true}
            },FrameLayout.LayoutParams(dp(140),dp(140),Gravity.TOP or Gravity.END))
            }
        }
        if(textOverlay.isNotBlank()) { val captionView=TextView(this).apply {
            text=textOverlay;textSize=textSizeSp.toFloat();setTextColor(when(toolSettings.optString("text.text_color","White")){"Yellow"->Color.YELLOW;"Cyan"->Color.CYAN;"Green"->Color.GREEN;"Red"->Color.RED;else->Color.WHITE});letterSpacing=toolSettings.optInt("text.letter_spacing",0)/100f;setLineSpacing(0f,toolSettings.optInt("text.line_spacing",100)/100f)
            val shadow=toolSettings.optInt("text.shadow",4).toFloat();setShadowLayer(maxOf(shadow,toolSettings.optInt("text.glow",0).toFloat()),1f,1f,if(toolSettings.optInt("text.glow",0)>0)Color.CYAN else Color.BLACK)
            val direction=toolSettings.optString("text.direction","RTL")
            setTextDirection(if(direction=="RTL")View.TEXT_DIRECTION_RTL else View.TEXT_DIRECTION_LTR)
            textAlignment=when(toolSettings.optString("text.alignment","Center")){"Start"->View.TEXT_ALIGNMENT_VIEW_START;"End"->View.TEXT_ALIGNMENT_VIEW_END;else->View.TEXT_ALIGNMENT_CENTER}
            typeface=if(toolSettings.optString("text.font","Noto Sans")=="Noto Nastaliq Urdu")runCatching{Typeface.createFromAsset(assets,"fonts/NotoNastaliqUrdu-Regular.ttf")}.getOrElse{Typeface.create("NotoNastaliqUrdu",Typeface.NORMAL)} else runCatching{Typeface.createFromAsset(assets,"fonts/NotoSans-Regular.ttf")}.getOrElse{Typeface.create("sans-serif",Typeface.NORMAL)}
            val outline=toolSettings.optInt("text.outline",0);if(outline>0)setShadowLayer(outline.toFloat(),0f,0f,Color.BLACK)
            gravity=Gravity.CENTER;contentDescription="Text overlay: "+textOverlay
            val bgAlpha=toolSettings.optInt("text.background_opacity",0);if(bgAlpha>0){background=GradientDrawable().apply{setColor(Color.argb((bgAlpha*2.55f).toInt(),0,0,0));cornerRadius=dp(toolSettings.optInt("text.corner_radius",0)).toFloat()};setPadding(dp(12),dp(6),dp(12),dp(6))}
        };(canvasContainer?:preview).addView(captionView,FrameLayout.LayoutParams(-1,dp(88),Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL));animateCaption(captionView) }
        applyCanvasBackground()
        val intensity=toolSettings.optInt("filter.intensity",100).coerceIn(0,100)
        val sticker=toolSettings.optString("overlay.sticker","None")
        val emoji=when(sticker){"Star"->"⭐";"Heart"->"❤️";"Fire"->"🔥";"Sparkle"->"✨";else->""}
        if(emoji.isNotEmpty())(canvasContainer?:preview).addView(TextView(this).apply{text=emoji;textSize=34f;contentDescription="Sticker "+sticker},FrameLayout.LayoutParams(dp(64),dp(64),Gravity.TOP or Gravity.START))
        val clipFilterName = previewMediaUris.getOrNull(currentPreviewIndex)?.toString()?.let { toolSettings.optString("filter.clip." + it.hashCode(), "") }.orEmpty()
        val activeFilterName = previewFilterName ?: if (filterScope == "clip" && clipFilterName.isNotBlank()) clipFilterName else toolSettings.optString("filter.filter", filterPreset)
        val activeFilter = VcsPresetCatalog.filters.firstOrNull { it.name == activeFilterName }
        val tintAlpha = ((activeFilter?.tintAlpha ?: 0) * intensity / 100).coerceIn(0, 255)
        val tint = if (activeFilter != null && tintAlpha > 0) Color.argb(tintAlpha, Color.red(activeFilter.tintRgb), Color.green(activeFilter.tintRgb), Color.blue(activeFilter.tintRgb)) else Color.TRANSPARENT
        (canvasContainer ?: preview).addView(View(this).apply { setBackgroundColor(tint);alpha=if(fxPreset=="Warm Glow") .12f else 1f;isClickable=false;contentDescription=if(previewFilterName!=null)"Filter preview: "+activeFilterName else "Applied filter overlay" },FrameLayout.LayoutParams(-1,-1))
        if(fxPreset=="Light Leak")(canvasContainer?:preview).addView(View(this).apply{background=GradientDrawable(GradientDrawable.Orientation.TL_BR,intArrayOf(0x88ffb347.toInt(),0x00ff6b00,0x00000000));isClickable=false},FrameLayout.LayoutParams(-1,-1))
        if(fxPreset=="Grain"){val noise=Bitmap.createBitmap(96,160,Bitmap.Config.ARGB_8888);val pixels=IntArray(96*160){val n=Random.nextInt(80,220);Color.argb(40,n,n,n)};noise.setPixels(pixels,0,96,0,0,96,160);(canvasContainer?:preview).addView(ImageView(this).apply{setImageBitmap(noise);alpha=.25f;scaleType=ImageView.ScaleType.FIT_XY;contentDescription="Film grain effect"},FrameLayout.LayoutParams(-1,-1))}
        if(fxPreset=="Glitch"){for(i in 0..3)(canvasContainer?:preview).addView(View(this).apply{setBackgroundColor(if(i%2==0)0x22ff0000 else 0x2200ffff);isClickable=false},FrameLayout.LayoutParams(-1,dp(3),Gravity.TOP or Gravity.START).apply{topMargin=dp(i*28+18)})}
        if (fxPreset == "Flash") {
            flashOverlay = View(this).apply { setBackgroundColor(Color.WHITE); alpha = 0f; isClickable = false }
            (canvasContainer ?: preview).addView(flashOverlay, FrameLayout.LayoutParams(-1, -1))
        }
        val temperature=toolSettings.optInt("adjust.temperature",0);if(temperature!=0)(canvasContainer?:preview).addView(View(this).apply{setBackgroundColor(if(temperature>0)0xffff6b00.toInt() else 0xff287bff.toInt());alpha=kotlin.math.abs(temperature)/500f},FrameLayout.LayoutParams(-1,-1))
        val tintAdjust=toolSettings.optInt("adjust.tint",0);if(tintAdjust!=0)(canvasContainer?:preview).addView(View(this).apply{setBackgroundColor(if(tintAdjust>0)0xffcc22aa.toInt() else 0xff22aa55.toInt());alpha=kotlin.math.abs(tintAdjust)/500f},FrameLayout.LayoutParams(-1,-1))
        val highlights=toolSettings.optInt("adjust.highlights",0);if(highlights>0)(canvasContainer?:preview).addView(View(this).apply{setBackgroundColor(Color.WHITE);alpha=highlights/500f},FrameLayout.LayoutParams(-1,-1))
        val shadows=toolSettings.optInt("adjust.shadows",0);if(shadows<0)(canvasContainer?:preview).addView(View(this).apply{setBackgroundColor(Color.BLACK);alpha=kotlin.math.abs(shadows)/500f},FrameLayout.LayoutParams(-1,-1))
        val adjustVignette=toolSettings.optInt("adjust.vignette",0);if(adjustVignette>0)fxPreset="Vignette"
        if(brightness!=0) (canvasContainer ?: preview).addView(View(this).apply {
            setBackgroundColor(if(brightness>0)Color.WHITE else Color.BLACK);alpha=kotlin.math.abs(brightness)/300f
        },FrameLayout.LayoutParams(-1,-1))
        if (fxPreset == "Vignette") (canvasContainer ?: preview).addView(object : View(this) {
            private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
                super.onSizeChanged(w, h, oldw, oldh)
                val radius = maxOf(w, h) * 0.72f
                paint.shader = RadialGradient(
                    w / 2f, h / 2f, radius,
                    intArrayOf(0x00000000, 0x99000000.toInt()),
                    floatArrayOf(0.52f, 1f), Shader.TileMode.CLAMP
                )
            }
            override fun onDraw(canvas: Canvas) {
                canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
            }
        }, FrameLayout.LayoutParams(-1, -1))
    }

    private fun applyAspectRatio() {
        if (!::preview.isInitialized || preview.width <= 0 || preview.height <= 0) return
        val parts = aspectRatio.split(":")
        val ratio = if (parts.size == 2) {
            (parts[0].toFloatOrNull() ?: 9f) / (parts[1].toFloatOrNull() ?: 16f)
        } else 9f / 16f
        val availableW = preview.width
        val availableH = preview.height
        val canvasW: Int
        val canvasH: Int
        if (availableW.toFloat() / availableH > ratio) {
            canvasH = availableH
            canvasW = (availableH * ratio).toInt()
        } else {
            canvasW = availableW
            canvasH = (availableW / ratio).toInt()
        }
        val container = canvasContainer ?: return
        val params = container.layoutParams as? FrameLayout.LayoutParams
        if (params == null || params.width != canvasW || params.height != canvasH || params.gravity != Gravity.CENTER) {
            container.layoutParams = FrameLayout.LayoutParams(canvasW.coerceAtLeast(1), canvasH.coerceAtLeast(1), Gravity.CENTER)
        }
        // Recalculate subject framing after the canvas has its new measured dimensions.
        container.post { if (container.isAttachedToWindow) applyTransform() }
    }

    private fun configurePreviewGestures() {
        previewScaleDetector = ScaleGestureDetector(this, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScaleBegin(detector: ScaleGestureDetector): Boolean {
                saveSnapshot()
                previewGestureMoved = true
                return true
            }
            override fun onScale(detector: ScaleGestureDetector): Boolean {
                scale = (scale * detector.scaleFactor).toInt().coerceIn(25, 500)
                applyTransform()
                return true
            }
            override fun onScaleEnd(detector: ScaleGestureDetector) {
                saveDraft()
                announce("Preview zoom " + scale + " percent")
            }
        })
    }

    private fun configureMediaGestureTarget(target: View) {
        target.setOnTouchListener { touchedView, event ->
            val detector = previewScaleDetector ?: return@setOnTouchListener false
            detector.onTouchEvent(event)
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    previewGestureLastX = event.x
                    previewGestureLastY = event.y
                    previewGestureMoved = false
                }
                MotionEvent.ACTION_POINTER_DOWN -> previewGestureMoved = true
                MotionEvent.ACTION_MOVE -> if (event.pointerCount == 1 && !detector.isInProgress && scale > 100) {
                    val dx = event.x - previewGestureLastX
                    val dy = event.y - previewGestureLastY
                    xPos = (xPos + dx / resources.displayMetrics.density).toInt().coerceIn(-2000, 2000)
                    yPos = (yPos + dy / resources.displayMetrics.density).toInt().coerceIn(-2000, 2000)
                    applyTransform()
                    previewGestureMoved = true
                    previewGestureLastX = event.x
                    previewGestureLastY = event.y
                }
                MotionEvent.ACTION_UP -> {
                    if (previewGestureMoved) saveDraft() else touchedView.performClick()
                }
                MotionEvent.ACTION_CANCEL -> if (previewGestureMoved) saveDraft()
            }
            event.pointerCount > 1 || detector.isInProgress || previewGestureMoved || event.actionMasked == MotionEvent.ACTION_UP
        }
    }

    private fun updatePreviewOverlays() {
        if(!::preview.isInitialized)return
        val target = canvasContainer ?: preview
        target.removeAllViews()
        transitionFlashOverlay = null
        releaseVideoView(overlayVideoView);overlayVideoView=null
        releasePreviewOverlapResources()
        if (exoPlayerView != null) exoPlayerView?.let { (it.parent as? ViewGroup)?.removeView(it); target.addView(it, FrameLayout.LayoutParams(-1,-1,Gravity.CENTER)) } else videoView?.let { (it.parent as? ViewGroup)?.removeView(it); target.addView(it,FrameLayout.LayoutParams(-1,-1,Gravity.CENTER)) }
        if (exoPlayerView == null && videoView == null) imagePreviewView?.let { target.addView(it, FrameLayout.LayoutParams(-1, -1)) }
        addPreviewOverlays()
        applyAspectRatio()
        preview.contentDescription="Video preview. Ratio "+aspectRatio+". Filter "+filterPreset+". Effect "+fxPreset
    }

    private fun inspectAudioTracks(uri: Uri): EmbeddedAudioTrackInspector.Inspection {
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(this, uri, null)
            val trackMimeTypes = (0 until extractor.trackCount).map { index ->
                extractor.getTrackFormat(index).getString(MediaFormat.KEY_MIME)
            }
            EmbeddedAudioTrackInspector.inspect(trackMimeTypes)
        } catch (error: Exception) {
            EmbeddedAudioTrackInspector.inspectionFailed(error.javaClass.simpleName)
        } finally {
            runCatching { extractor.release() }
        }
    }

    private fun hasAudioTrack(uri: Uri): Boolean = inspectAudioTracks(uri).hasAudioTrack

    private fun createSilenceWav(durationMs: Long): File {
        val safeDuration = durationMs.coerceIn(1L, 6L * 60L * 60L * 1000L)
        val directory = File(filesDir, "exports").apply { mkdirs() }
        val file = File(directory, "silence-${safeDuration}.wav")
        if (file.exists() && file.length() > 44L) return file
        file.delete()
        val temporaryFile = File(directory, "silence-${safeDuration}.wav.tmp")
        temporaryFile.delete()
        val sampleRate = 16000
        val channels = 1
        val bitsPerSample = 16
        val dataSize = (sampleRate.toLong() * channels * (bitsPerSample / 8) * safeDuration / 1000L).coerceAtMost(Int.MAX_VALUE - 44L).toInt()
        fun writeIntLe(out: java.io.OutputStream, value: Int) {
            out.write(value and 0xff); out.write((value shr 8) and 0xff); out.write((value shr 16) and 0xff); out.write((value shr 24) and 0xff)
        }
        fun writeShortLe(out: java.io.OutputStream, value: Int) {
            out.write(value and 0xff); out.write((value shr 8) and 0xff)
        }
        try {
        temporaryFile.outputStream().buffered().use { out ->
            out.write("RIFF".toByteArray(Charsets.US_ASCII)); writeIntLe(out, 36 + dataSize)
            out.write("WAVEfmt ".toByteArray(Charsets.US_ASCII)); writeIntLe(out, 16)
            writeShortLe(out, 1); writeShortLe(out, channels); writeIntLe(out, sampleRate)
            writeIntLe(out, sampleRate * channels * bitsPerSample / 8); writeShortLe(out, channels * bitsPerSample / 8)
            writeShortLe(out, bitsPerSample); out.write("data".toByteArray(Charsets.US_ASCII)); writeIntLe(out, dataSize)
            val zeros = ByteArray(8192)
            var remaining = dataSize
            while (remaining > 0) {
                val count = minOf(remaining, zeros.size)
                out.write(zeros, 0, count)
                remaining -= count
            }
        }
        if (!temporaryFile.renameTo(file)) {
            temporaryFile.copyTo(file, overwrite = true)
            temporaryFile.delete()
        }
        return file
        } catch (error: Exception) {
            temporaryFile.delete()
            file.delete()
            throw error
        }
    }

    private fun supportsH264ExportSize(width: Int, height: Int): Boolean {
        return runCatching {
            android.media.MediaCodecList(android.media.MediaCodecList.ALL_CODECS).codecInfos.any { codec ->
                codec.isEncoder && codec.supportedTypes.any { it.equals(MimeTypes.VIDEO_H264, true) } &&
                    runCatching {
                        val type = codec.supportedTypes.first { it.equals(MimeTypes.VIDEO_H264, true) }
                        codec.getCapabilitiesForType(type).videoCapabilities?.areSizeAndRateSupported(width, height, 30.0) == true
                    }.getOrDefault(false)
            }
        }.getOrDefault(false)
    }

    private fun showExportFailureDialog(title: String, summary: String, error: Throwable? = null) {
        val details = buildString {
            append(summary)
            append("\n\nResolution: ").append(exportResolution)
            append("\nAspect ratio: ").append(aspectRatio)
            append("\nMedia items: ").append(previewMediaUris.size)
            if (error is ExportException) append("\nMedia3 error code: ").append(error.errorCode)
            var cause = error?.cause
            var depth = 0
            while (cause != null && depth < 5) {
                append("\nCause ").append(depth + 1).append(": ")
                    .append(cause.javaClass.simpleName).append(": ")
                    .append(cause.message ?: "No message")
                cause = cause.cause
                depth++
            }
        }
        if (error != null) android.util.Log.e("VCS-Export", details, error)
        else android.util.Log.e("VCS-Export", details)
        val dialog = AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage(details)
            .setPositiveButton("OK", null)
            .setNeutralButton("Copy details") { _, _ ->
                val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                clipboard.setPrimaryClip(android.content.ClipData.newPlainText("Vision Craft Studio export error", details))
                announce("Export error details copied.")
            }
            .setCancelable(false)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.requestFocus()
        }
        dialog.show()
        announce("Export failed. A detailed error message is open and will remain until you close it.")
    }

    private fun exportProject() {
        if (!hasMemoryHeadroom("Video export")) return
        if (!HeavyProcessingPolicy.mayStartAnotherOperation(
                activeTransformer != null, activeDenoiseTransformer != null, activeAutoMotion, activeAutoTransitions,
                audioNormalizationInProgress, backgroundRemovalInProgress, autoReframeThread != null || autoKeyframeThread != null
            )) {
            announce("Another media processing operation is already running.")
            return
        }
        pausePreviewForHeavyProcessing()
        val backgroundUri = overlayUri
        if (backgroundUri != null && toolSettings.optBoolean("overlay.remove_background", false) && resolvedMediaMimeType(Uri.parse(backgroundUri))?.startsWith("image/") == true && (backgroundRemovalUri != backgroundUri || backgroundRemovedBitmap == null)) {
            pendingExportAfterBackgroundRemoval = true
            ensureBackgroundRemoved(backgroundUri)
            announce("Export will start after AI background removal finishes")
            return
        }
        val uris = if (previewMediaUris.isNotEmpty()) previewMediaUris.map { it.toString() } else intent.getStringArrayListExtra(EXTRA_MEDIA_URIS).orEmpty()
        val mediaSources = uris.filter { raw ->
            val type = resolvedMediaMimeType(Uri.parse(raw)) ?: ""
            type.startsWith("video/") || type.startsWith("image/")
        }
        val sourceVideo = mediaSources.firstOrNull { resolvedMediaMimeType(Uri.parse(it))?.startsWith("video/") == true }
        if (mediaSources.isEmpty()) {
            Toast.makeText(this, "Select at least one video or image before exporting.", Toast.LENGTH_LONG).show()
            announce("No exportable media selected.")
            return
        }
        val outputDirectory = File(filesDir, "exports").apply { mkdirs() }
        outputDirectory.listFiles()?.filter { it.isFile && it.lastModified() < System.currentTimeMillis() - 7L * 24 * 60 * 60 * 1000 }?.forEach { it.delete() }
        val output = File(outputDirectory, "VisionCraft-${System.currentTimeMillis()}.mp4")
        val videoEffects = mutableListOf<Effect>()
        val ratioParts = aspectRatio.split(":")
        val ratio = if (ratioParts.size == 2) (ratioParts[0].toFloatOrNull() ?: 9f) / (ratioParts[1].toFloatOrNull() ?: 16f) else 9f / 16f
        val exportSize = TransitionExportResolutionPolicy.resolve(exportResolution, ratio)
        val evenWidth = exportSize.width
        val evenHeight = exportSize.height
        videoEffects.add(Presentation.createForWidthAndHeight(evenWidth, evenHeight, Presentation.LAYOUT_SCALE_TO_FIT))
        videoEffects.add(FrameDropEffect.createDefaultFrameDropEffect(30f))
        val filterName = toolSettings.optString("filter.filter", filterPreset)
        val filterStrength = toolSettings.optInt("filter.intensity", 100).coerceIn(0, 100) / 100f
        val selectedFilter = VcsPresetCatalog.filters.firstOrNull { it.name == filterName }
        if (selectedFilter != null && filterStrength > 0f) {
            videoEffects.add(HslAdjustment.Builder()
                .adjustSaturation(selectedFilter.saturation * filterStrength)
                .adjustLightness(selectedFilter.lightness * filterStrength)
                .build())
            val contrastAmount = ((selectedFilter.contrast - 1f) * filterStrength).coerceIn(-0.9f, 0.9f)
            if (kotlin.math.abs(contrastAmount) > 0.001f) videoEffects.add(Contrast(contrastAmount))
        }
        if (fxPreset == "Blur") videoEffects.add(GaussianBlur(12f))
        if (contrast != 100 || saturation != 100 || brightness != 0) {
            videoEffects.add(HslAdjustment.Builder()
                .adjustSaturation((saturation - 100).coerceIn(-100, 100).toFloat())
                .adjustLightness(brightness.coerceIn(-100, 100).toFloat()).build())
            if (contrast != 100) videoEffects.add(Contrast(((contrast - 100) / 100f).coerceIn(-1f, 1f)))
        if (toolSettings.optBoolean("adjust.auto_enhance", false)) {
            if (contrast == 100) videoEffects.add(Contrast(0.12f))
            if (saturation == 100) videoEffects.add(HslAdjustment.Builder().adjustSaturation(8f).build())
        }
        }

        val overlays = mutableListOf<androidx.media3.effect.TextureOverlay>()
        val stickerText = when (toolSettings.optString("overlay.sticker", "None")) { "Star" -> "⭐"; "Heart" -> "❤️"; "Fire" -> "🔥"; "Sparkle" -> "✨"; else -> "" }
        if (stickerText.isNotEmpty()) {
            val stickerBitmap = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888)
            val stickerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 150f; textAlign = Paint.Align.CENTER; color = Color.WHITE }
            Canvas(stickerBitmap).drawText(stickerText, 128f, 178f, stickerPaint)
            val stickerSettings = StaticOverlaySettings.Builder().setScale(0.18f, 0.18f).setOverlayFrameAnchor(0.08f, 0.08f).build()
            overlays.add(BitmapOverlay.createStaticBitmapOverlay(stickerBitmap, stickerSettings))
        }
        overlayUri?.let { raw ->
            val bitmap = if (toolSettings.optBoolean("overlay.remove_background", false) && backgroundRemovalUri == raw) backgroundRemovedBitmap else runCatching {
                contentResolver.openInputStream(Uri.parse(raw))?.use {
                    android.graphics.BitmapFactory.decodeStream(it, null, android.graphics.BitmapFactory.Options().apply { inSampleSize = 2 })
                }
            }.getOrNull()
            if (bitmap != null) {
                val processed=applyOverlayMask(if(!toolSettings.optBoolean("overlay.remove_background",false) && toolSettings.optBoolean("overlay.chroma_key",false))applyGreenScreenKey(bitmap) else bitmap)
                val settings = StaticOverlaySettings.Builder().setScale(0.45f, 0.45f).setAlphaScale(toolSettings.optInt("overlay.opacity",100).coerceIn(0,100)/100f).setOverlayFrameAnchor(0.65f, 0.65f).build()
                overlays.add(BitmapOverlay.createStaticBitmapOverlay(processed, settings))
            }
        }
        if (textOverlay.isNotBlank()) {
            val textBitmap = Bitmap.createBitmap(1080, 1920, Bitmap.Config.ARGB_8888)
            Canvas(textBitmap).apply {
                val face=if(toolSettings.optString("text.font","Noto Sans")=="Noto Nastaliq Urdu")runCatching{Typeface.createFromAsset(assets,"fonts/NotoNastaliqUrdu-Regular.ttf")}.getOrElse{Typeface.create("NotoNastaliqUrdu",Typeface.NORMAL)}else Typeface.create("sans-serif",Typeface.NORMAL)
                val paint=TextPaint(Paint.ANTI_ALIAS_FLAG).apply{color=when(toolSettings.optString("text.text_color","White")){"Yellow"->Color.YELLOW;"Cyan"->Color.CYAN;"Green"->Color.GREEN;"Red"->Color.RED;else->Color.WHITE};textSize=textSizeSp.coerceIn(12,64)*2.2f;setLetterSpacing(toolSettings.optInt("text.letter_spacing",0)/100f);typeface=face;setShadowLayer(if(fxPreset=="Neon Glow")18f else maxOf(8f,toolSettings.optInt("text.glow",0).toFloat()),2f,2f,if(fxPreset=="Neon Glow"||toolSettings.optInt("text.glow",0)>0)Color.CYAN else Color.BLACK)}
                val layout=StaticLayout.Builder.obtain(textOverlay,0,textOverlay.length,paint,960).setAlignment(when(toolSettings.optString("text.alignment","Center")){"Start"->Layout.Alignment.ALIGN_NORMAL;"End"->Layout.Alignment.ALIGN_OPPOSITE;else->Layout.Alignment.ALIGN_CENTER}).setTextDirection(if(toolSettings.optString("text.direction","RTL")=="RTL")TextDirectionHeuristics.RTL else TextDirectionHeuristics.LTR).setLineSpacing(0f,toolSettings.optInt("text.line_spacing",100)/100f).setIncludePad(true).build()
                save();val left=(width-layout.width)/2f;val top=height-layout.height-dp(140).toFloat();val bgAlpha=toolSettings.optInt("text.background_opacity",0);if(bgAlpha>0){val boxPaint=Paint(Paint.ANTI_ALIAS_FLAG).apply{color=Color.argb((bgAlpha*2.55f).toInt(),0,0,0)};drawRoundRect(left-18f,top-8f,left+layout.width+18f,top+layout.height+8f,toolSettings.optInt("text.corner_radius",0).toFloat().coerceAtLeast(0f),toolSettings.optInt("text.corner_radius",0).toFloat().coerceAtLeast(0f),boxPaint)};translate(left,top);val outlineWidth=toolSettings.optInt("text.outline",0).coerceIn(0,20)*2.2f;if(outlineWidth>0f){paint.style=Paint.Style.STROKE;paint.strokeWidth=outlineWidth;paint.strokeJoin=Paint.Join.ROUND;paint.color=Color.BLACK;layout.draw(this)};paint.style=Paint.Style.FILL;paint.color=when(toolSettings.optString("text.text_color","White")){"Yellow"->Color.YELLOW;"Cyan"->Color.CYAN;"Green"->Color.GREEN;"Red"->Color.RED;else->Color.WHITE};layout.draw(this);restore()
            }
            val textTotalDurationMs = mediaSources.sumOf { raw -> mediaDurationMs(Uri.parse(raw)).coerceAtLeast(1L) }
            val textAnimationDurationMs = toolSettings.optInt("text.animation_duration", 500).coerceIn(100, 5000).toLong()
            val textAnimationIn = toolSettings.optString("text.animation_in", "None")
            val textAnimationOut = toolSettings.optString("text.animation_out", "None")
            val textAnimationLoop = toolSettings.optString("text.animation_loop", "None")
            overlays.add(object : BitmapOverlay() {
                override fun getBitmap(presentationTimeUs: Long): Bitmap = textBitmap
                override fun getOverlaySettings(presentationTimeUs: Long): OverlaySettings {
                    val timeMs = presentationTimeUs / 1000L
                    var alpha = 1f
                    var scale = 1f
                    var anchorX = 0f
                    var anchorY = 0f
                    if (textAnimationIn != "None" && timeMs < textAnimationDurationMs) {
                        val progress = (timeMs.toFloat() / textAnimationDurationMs).coerceIn(0f, 1f)
                        when (textAnimationIn) {
                            "Fade", "Typewriter" -> alpha = progress
                            "Slide" -> anchorX = -0.45f * (1f - progress)
                            "Pop" -> scale = 0.2f + 0.8f * progress
                        }
                    }
                    if (textAnimationOut != "None" && textTotalDurationMs > 0L && timeMs > textTotalDurationMs - textAnimationDurationMs) {
                        val progress = ((textTotalDurationMs - timeMs).toFloat() / textAnimationDurationMs).coerceIn(0f, 1f)
                        when (textAnimationOut) {
                            "Fade" -> alpha = minOf(alpha, progress)
                            "Slide" -> anchorX = maxOf(anchorX, 0.45f * (1f - progress))
                            "Pop" -> scale *= 0.2f + 0.8f * progress
                        }
                    }
                    if (textAnimationLoop == "Pulse") scale *= 1f + kotlin.math.sin(timeMs / 180f).toFloat() * 0.045f
                    if (textAnimationLoop == "Fade") alpha *= 0.75f + 0.25f * kotlin.math.sin(timeMs / 240f).toFloat().coerceIn(0f, 1f)
                    return StaticOverlaySettings.Builder().setAlphaScale(alpha.coerceIn(0f, 1f)).setScale(scale, scale).setOverlayFrameAnchor(anchorX, anchorY).build()
                }
            })
        }
        val tintIntensity=filterStrength
        val tintColor = if (selectedFilter != null && selectedFilter.tintAlpha > 0) {
            Color.argb((selectedFilter.tintAlpha * tintIntensity).toInt().coerceIn(0,255),
                Color.red(selectedFilter.tintRgb), Color.green(selectedFilter.tintRgb), Color.blue(selectedFilter.tintRgb))
        } else 0
        if (tintColor != 0 || fxPreset == "Warm Glow") {
            val tintBitmap = Bitmap.createBitmap(1080, 1920, Bitmap.Config.ARGB_8888)
            Canvas(tintBitmap).drawColor(if (tintColor != 0) tintColor else 0x22ffbb55)
            overlays.add(BitmapOverlay.createStaticBitmapOverlay(tintBitmap))
        }
        val tempValue=toolSettings.optInt("adjust.temperature",0);val tintValue=toolSettings.optInt("adjust.tint",0)
        if(tempValue!=0||tintValue!=0){val color=when{tempValue>0->0x22ff6b00;tempValue<0->0x22287bff;tintValue>0->0x22cc22aa;tintValue<0->0x2222aa55;else->0};val colorBitmap=Bitmap.createBitmap(1080,1920,Bitmap.Config.ARGB_8888);Canvas(colorBitmap).drawColor(color);overlays.add(BitmapOverlay.createStaticBitmapOverlay(colorBitmap))}
        val highlightValue=toolSettings.optInt("adjust.highlights",0);if(highlightValue>0){val b=Bitmap.createBitmap(1080,1920,Bitmap.Config.ARGB_8888);Canvas(b).drawColor(Color.argb((highlightValue/4).coerceIn(0,80),255,255,255));overlays.add(BitmapOverlay.createStaticBitmapOverlay(b))}
        val shadowValue=toolSettings.optInt("adjust.shadows",0);if(shadowValue<0){val b=Bitmap.createBitmap(1080,1920,Bitmap.Config.ARGB_8888);Canvas(b).drawColor(Color.argb((kotlin.math.abs(shadowValue)/4).coerceIn(0,80),0,0,0));overlays.add(BitmapOverlay.createStaticBitmapOverlay(b))}
        if(fxPreset=="Light Leak"){val leak=Bitmap.createBitmap(1080,1920,Bitmap.Config.ARGB_8888);val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply{shader=android.graphics.LinearGradient(0f,0f,1080f,1920f,intArrayOf(0x77ffb347,0x22ff6b00,0x00000000),null,Shader.TileMode.CLAMP)};Canvas(leak).drawRect(0f,0f,1080f,1920f,paint);overlays.add(BitmapOverlay.createStaticBitmapOverlay(leak))}
        if(fxPreset=="Glitch"){val glitch=Bitmap.createBitmap(1080,1920,Bitmap.Config.ARGB_8888);val c=Canvas(glitch);val p=Paint(Paint.ANTI_ALIAS_FLAG);for(y in 100..1800 step 170){p.color=0x33ff0000;c.drawRect(0f,y.toFloat(),1080f,(y+5).toFloat(),p);p.color=0x3300ffff;c.drawRect(40f,y+9f,1080f,y+13f,p)};overlays.add(BitmapOverlay.createStaticBitmapOverlay(glitch))}
        if(fxPreset=="Grain"){val grain=Bitmap.createBitmap(270,480,Bitmap.Config.ARGB_8888);val noise=IntArray(270*480){val n=Random.nextInt(50,240);Color.argb(38,n,n,n)};grain.setPixels(noise,0,270,0,0,270,480);overlays.add(BitmapOverlay.createStaticBitmapOverlay(Bitmap.createScaledBitmap(grain,1080,1920,false)))}
        if (fxPreset == "Vignette") {
            val vignetteBitmap = Bitmap.createBitmap(1080, 1920, Bitmap.Config.ARGB_8888)
            val vignettePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(540f, 960f, 1380f,
                    intArrayOf(0x00000000, 0x99000000.toInt()),
                    floatArrayOf(0.52f, 1f), Shader.TileMode.CLAMP)
            }
            Canvas(vignetteBitmap).drawRect(0f, 0f, 1080f, 1920f, vignettePaint)
            overlays.add(BitmapOverlay.createStaticBitmapOverlay(vignetteBitmap))
        }
        val firstVideoDuration = sourceVideo?.let { raw ->
            runCatching {
                MediaMetadataRetriever().let { retriever ->
                    try {
                        retriever.setDataSource(this, Uri.parse(raw))
                        retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                    } finally { retriever.release() }
                }
            }.getOrDefault(0L)
        }?.takeIf { it > 0L } ?: exoPlayer?.duration?.takeIf { it > 0L && it != C.TIME_UNSET } ?: videoView?.duration?.takeIf { it > 0 }?.toLong() ?: 5000L
        val firstClipStart = if (sourceVideo != null) trimStartMs.coerceAtLeast(0).toLong() else 0L
        val firstClipEnd = if (sourceVideo != null) {
            trimEndMs.takeIf { it > firstClipStart && (firstVideoDuration <= 0 || it <= firstVideoDuration) }?.toLong()
                ?: firstVideoDuration.takeIf { it > firstClipStart } ?: 0L
        } else 5000L
        if (sourceVideo != null && firstClipEnd <= firstClipStart) {
            Toast.makeText(this, "Trim range is invalid. Check Edit settings.", Toast.LENGTH_LONG).show()
            return
        }
        val opacityBitmap = Bitmap.createBitmap(1080, 1920, Bitmap.Config.ARGB_8888).also { Canvas(it).drawColor(Color.BLACK) }
        val transitionFlashBitmap = Bitmap.createBitmap(1080,1920,Bitmap.Config.ARGB_8888).also { Canvas(it).drawColor(Color.WHITE) }
        val fxBitmap = if (fxPreset == "Fade" || fxPreset == "Flash") {
            Bitmap.createBitmap(1080, 1920, Bitmap.Config.ARGB_8888).also { Canvas(it).drawColor(if (fxPreset == "Fade") Color.BLACK else Color.WHITE) }
        } else null
        val videoItems = mutableListOf<EditedMediaItem>()
        val transitionVideoSources = mutableListOf<TransitionVideoCompositionFactory.SourceSegment>()
        var skippedEmbeddedVideoSilenceRemoval = false
        // Split source videos get a dedicated audio-only sequence. This reads the
        // original compressed audio samples directly, avoiding an intermediate
        // lossy transcode or changes to the user's separate Music/Voiceover tracks.
         var videoTotalDurationMs = 0L
        var sequenceOffsetMs = 0L
        mediaSources.forEachIndexed { mediaIndex, raw ->
            val uri = Uri.parse(raw)
            val isVideo = resolvedMediaMimeType(uri)?.startsWith("video/") == true
            val duration = if (isVideo) {
                if (raw == sourceVideo) firstVideoDuration else mediaDurationMs(uri)
            } else 5000L
            val savedTrim = clipTrims[clipStateKey(mediaIndex)]
            val isFirstVideo = mediaIndex == mediaSources.indexOf(sourceVideo)
            val clipStart = (savedTrim?.startMs?.toLong() ?: if (isFirstVideo) firstClipStart else 0L).coerceIn(0L, duration.coerceAtLeast(2L) - 1L)
            val defaultEnd = if (isFirstVideo) firstClipEnd else duration.coerceAtLeast(1L)
            val clipEnd = (savedTrim?.endMs?.takeIf { it > 0 }?.toLong() ?: defaultEnd).coerceIn(clipStart + 1L, duration.coerceAtLeast(clipStart + 1L))
            val clipTimelineOffset = sequenceOffsetMs
            val autoReframeTrack = if (toolSettings.optBoolean("ratio.auto_reframe_all", false)) readAutoReframeTrack(raw) else null
            val autoReframeSourceRatio = autoReframeTrack?.first ?: ratio
            val autoReframePoints = autoReframeTrack?.second.orEmpty()
            val clipSplitPoints = clipSplits[clipStateKey(mediaIndex)] ?: if (raw == sourceVideo && mediaIndex == mediaSources.indexOfFirst { it == sourceVideo }) splitMarkers else emptyList()
            val splitPoints = if (isVideo) clipSplitPoints.filter { it > clipStart && it < clipEnd }.distinct().sorted() else emptyList()
            val motionMap = toolSettings.optJSONObject("edit.auto_motion_segments") ?: JSONObject()
            val motionCandidates = motionMap.keys().asSequence().mapNotNull { key ->
                if (!key.startsWith("segment:$mediaIndex:")) return@mapNotNull null
                val start = key.substringAfterLast(':').toLongOrNull() ?: return@mapNotNull null
                val value = motionMap.optJSONObject(key) ?: return@mapNotNull null
                val durationMs = value.optLong("clipDurationMs", clipEnd - clipStart).coerceAtLeast(1L)
                Triple(start, durationMs, value)
            }.sortedBy { it.first }.toList()
            val motionSceneBoundaries = motionCandidates.flatMap { (start, durationMs, _) ->
                listOf(start, start + durationMs)
            }.filter { it > clipStart && it < clipEnd }
            val boundaries = (listOf(clipStart) + splitPoints + motionSceneBoundaries + listOf(clipEnd)).distinct().sorted()
            val splitAudioInspection = if (isVideo && splitPoints.isNotEmpty() && !audioMuted) {
                inspectAudioTracks(uri)
            } else null
            if (splitAudioInspection != null &&
                !EmbeddedAudioTrackInspector.canSafelyProcessSplit(splitAudioInspection, true)
            ) {
                val reason = splitAudioInspection.failureType ?: "unknown metadata error"
                Toast.makeText(
                    this,
                    "Could not inspect embedded audio for this split video ($reason). Retry with an accessible source file.",
                    Toast.LENGTH_LONG
                ).show()
                announce("Embedded audio could not be inspected. Export stopped to prevent audio gaps or duplicated sound.")
                return
            }
            val hasSourceAudio = isVideo && !audioMuted &&
                (splitAudioInspection?.hasAudioTrack ?: hasAudioTrack(uri))
            val separateSplitAudio = EmbeddedAudioSeparationPolicy.shouldSeparate(
                isVideo = isVideo,
                hasEmbeddedAudio = hasSourceAudio,
                hasInternalSplits = splitPoints.isNotEmpty(),
                muted = audioMuted
            )
            for (segmentIndex in 0 until boundaries.size - 1) {
                val segmentStart = boundaries[segmentIndex]
                val segmentEnd = boundaries[segmentIndex + 1]
                if (segmentEnd <= segmentStart) continue
                val mediaBuilder = MediaItem.Builder().setUri(uri)
                if (isVideo) {
                    mediaBuilder.setClippingConfiguration(
                        MediaItem.ClippingConfiguration.Builder()
                            .setStartPositionMs(segmentStart)
                            .setEndPositionMs(segmentEnd)
                            .build()
                    )
                } else {
                    mediaBuilder.setImageDurationMs(((segmentEnd - segmentStart) / playbackSpeed.coerceIn(0.2f, 8f)).toLong().coerceAtLeast(500L))
                }
                videoTotalDurationMs += if (isVideo) ((segmentEnd - segmentStart) / playbackSpeed.coerceIn(0.2f, 8f)).toLong() else ((segmentEnd - segmentStart) / playbackSpeed.coerceIn(0.2f, 8f)).toLong()
                val segmentEffects = videoEffects.toMutableList()
                val clipEffectId = toolSettings.optString("fx.effect.clip." + raw.hashCode(), "")
                val effectiveEffectId = VcsEffectRenderer.effectivePresetId(toolSettings.optString("fx.effect_id", ""), clipEffectId)
                VcsEffectCatalog.find(effectiveEffectId)?.let { clipEffect ->
                    segmentEffects.addAll(VcsEffectRenderer.effectsFor(clipEffect))
                }
                val clipFilterName = toolSettings.optString("filter.clip." + raw.hashCode(), "")
                val clipFilter = VcsPresetCatalog.filters.firstOrNull { it.name == clipFilterName }
                if (clipFilter != null) {
                    val clipStrength = toolSettings.optInt("filter.intensity", 100).coerceIn(0, 100) / 100f
                    if (clipStrength > 0f) {
                        segmentEffects.add(HslAdjustment.Builder().adjustSaturation(clipFilter.saturation * clipStrength).adjustLightness(clipFilter.lightness * clipStrength).build())
                        val clipContrast = ((clipFilter.contrast - 1f) * clipStrength).coerceIn(-0.9f, 0.9f)
                        if (kotlin.math.abs(clipContrast) > 0.001f) segmentEffects.add(Contrast(clipContrast))
                    }
                }
                val clipAnimationDuration=toolSettings.optInt("edit.animation_duration",500).toLong().coerceAtLeast(100L)
                val clipDurationMs=(segmentEnd-segmentStart).coerceAtLeast(1L)
                val animationInName=toolSettings.optString("edit.animation_in","None")
                val animationOutName=toolSettings.optString("edit.animation_out","None")
                val animationComboName=toolSettings.optString("edit.animation_combo","None")
                val animationInPreset=VcsPresetCatalog.animations.firstOrNull { it.name == animationInName && it.kind == "In" }
                val animationOutPreset=VcsPresetCatalog.animations.firstOrNull { it.name == animationOutName && it.kind == "Out" }
                val animationComboPreset=VcsPresetCatalog.animations.firstOrNull { it.name == animationComboName && it.kind == "Combo" }
                val animationIn=animationInPreset?.motion ?: animationInName
                val animationOut=animationOutPreset?.motion ?: animationOutName
                val animationCombo=animationComboPreset?.motion ?: animationComboName
                val inIntensity=animationInPreset?.intensity ?: 1f
                val outIntensity=animationOutPreset?.intensity ?: 1f
                val comboIntensity=animationComboPreset?.intensity ?: 1f
                val transitionClip=toolSettings.optInt("fx.transition_clip",-1)
                val legacyTransitionName=toolSettings.optString("fx.transition","None")
                val legacyTransitionDuration=(toolSettings.optInt("fx.transition_duration",5)*100L).coerceIn(100L,3000L)
                val autoTransitionDefaultDuration=toolSettings.optInt("edit.auto_transition_duration",250).toLong().coerceIn(50L,3000L)
                val transitionMap=toolSettings.optJSONObject("edit.auto_transitions") ?: JSONObject()
                val hasIncomingSegmentBoundary = splitPoints.contains(segmentStart)
                val hasOutgoingSegmentBoundary = splitPoints.contains(segmentEnd)
                val isFirstClipSegment = segmentStart == clipStart
                val isLastClipSegment = segmentEnd == clipEnd
                val incomingKey=if(hasIncomingSegmentBoundary)segmentTransitionKey(mediaIndex,segmentStart) else if(isFirstClipSegment && mediaIndex>0)TransitionBoundarySettings.clipKey(mediaIndex-1) else "none"
                val outgoingKey=if(hasOutgoingSegmentBoundary)segmentTransitionKey(mediaIndex,segmentEnd) else if(isLastClipSegment)TransitionBoundarySettings.clipKey(mediaIndex) else "none"
                val incomingTransition=transitionMap.optJSONObject(incomingKey)
                val outgoingTransition=transitionMap.optJSONObject(outgoingKey)
                val hasOutgoingBoundary = isLastClipSegment && mediaIndex < mediaSources.lastIndex
                val hasIncomingBoundary = isFirstClipSegment && mediaIndex > 0
                val outgoingRawName=outgoingTransition?.optString("name","Fade") ?: if(hasOutgoingBoundary && transitionClip==mediaIndex) legacyTransitionName else if(hasOutgoingBoundary || hasOutgoingSegmentBoundary) "Fade" else "None"
                val incomingRawName=incomingTransition?.optString("name","Fade") ?: if(hasIncomingBoundary && transitionClip+1==mediaIndex) legacyTransitionName else if(hasIncomingBoundary || hasIncomingSegmentBoundary) "Fade" else "None"
                val outgoingName=if(outgoingTransition!=null || hasOutgoingBoundary || hasOutgoingSegmentBoundary) AutoTransitionSuggestion.normalize(outgoingRawName) else "None"
                val incomingName=if(incomingTransition!=null || hasIncomingBoundary || hasIncomingSegmentBoundary) AutoTransitionSuggestion.normalize(incomingRawName) else "None"
                val transitionOut=outgoingName!="None"
                val transitionIn=incomingName!="None"
                val transitionInDuration=transitionBoundaryDurationMs(incomingKey,incomingTransition)
                val transitionOutDuration=transitionBoundaryDurationMs(outgoingKey,outgoingTransition)
                val exportMotionRanges = motionCandidates.map { (sceneStart, sceneDuration, _) ->
                    AutoMotionProfile.SceneRange(sceneStart, sceneStart + sceneDuration)
                }
                val selectedExportRange = AutoMotionProfile.sceneRangeAt(exportMotionRanges, segmentStart)
                val motionEntry = selectedExportRange?.let { selectedRange ->
                    motionCandidates.firstOrNull { it.first == selectedRange.startMs }
                } ?: motionCandidates.filter { it.first <= segmentStart }.maxByOrNull { it.first }
                val motionSettings = motionEntry?.third
                val motionSceneStartMs = motionEntry?.first ?: clipStart
                val motionStyle=motionSettings?.optString("style","Static") ?: "Static"
                val motionIntensity=motionSettings?.optDouble("intensity",0.55)?.toFloat()?.coerceIn(0f,1f) ?: 0f
                val motionClipDurationMs = motionEntry?.second ?: (clipEnd - clipStart).coerceAtLeast(1L)
                segmentEffects.add(object : MatrixTransformation {
                    override fun getMatrix(presentationTimeUs: Long): Matrix {
                        val localMs=presentationTimeUs/1000L
                        val values = transformAt(clipTimelineOffset + TransitionSpeedTimeline.outputOffsetMs(clipStart, segmentStart, playbackSpeed, toolSettings.optString("speed.speed_curve", "None")) + localMs, previewClipIds.getOrNull(mediaIndex), clipTimelineOffset)
                        val inProgress=(localMs.toFloat()/clipAnimationDuration).coerceIn(0f,1f)
                        val outProgress=((clipDurationMs-localMs).toFloat()/clipAnimationDuration).coerceIn(0f,1f)
                        val comboZoom=animationCombo in listOf("Zoom","Ripple","Reveal","Glow")
                        val comboSlide=animationCombo in listOf("Slide","Rise")
                        val zoomIn=animationIn in listOf("Zoom","Ripple","Reveal","Glow")||comboZoom
                        val zoomOut=animationOut in listOf("Zoom","Ripple","Reveal","Glow")
                        val slideIn=animationIn in listOf("Slide","Rise")||comboSlide
                        val slideOut=animationOut in listOf("Slide","Rise")
                        val zoomFactor=when{zoomIn&&localMs<clipAnimationDuration->(1f-(0.45f*inIntensity* (1f-inProgress))).coerceAtLeast(0.2f);zoomOut&&localMs>clipDurationMs-clipAnimationDuration->(1f-(0.45f*outIntensity*(1f-outProgress))).coerceAtLeast(0.2f);else->1f}
                        var slideOffset=when{slideIn&&localMs<clipAnimationDuration->(1f-inProgress)*0.35f*comboIntensity;slideOut&&localMs>clipDurationMs-clipAnimationDuration->-(1f-outProgress)*0.35f*outIntensity;else->0f}
                        val animationRotation=when { animationIn=="Rotate"&&localMs<clipAnimationDuration -> -24f*inIntensity*(1f-inProgress); animationOut=="Rotate"&&localMs>clipDurationMs-clipAnimationDuration -> 24f*outIntensity*(1f-outProgress); animationCombo=="Rotate" -> -18f*comboIntensity*(1f-inProgress); else -> 0f }
                        var transitionScale=1f
                        val shakeOffset = if (fxPreset == "Shake") kotlin.math.sin(localMs / 38f) * 0.025f else 0f
                        // Slide and Zoom are rendered by the two-input compositor so preview/export use one transition curve.
                        val transform=toolSettings.optString("edit.transform","None")
                        val motionProgress=AutoMotionProfile.progressAtSourceTime(segmentStart+localMs,motionSceneStartMs,motionClipDurationMs)
                        val motion=AutoMotionProfile.evaluate(motionStyle,motionProgress,motionIntensity)
                        return Matrix().apply {
                            val reframeScale=if(toolSettings.optBoolean("edit.center_reframe",false))1.12f else 1f
                            val subjectPoint = if (toolSettings.optBoolean("ratio.auto_reframe_all", false)) AutoReframeTracker.at(autoReframePoints, segmentStart + localMs) else null
                            val autoCrop = if (toolSettings.optBoolean("ratio.auto_reframe_all", false)) AutoReframeTracker.cropForSubject(subjectPoint, autoReframeSourceRatio, ratio) else null
                            val finalScale=values.zoom.coerceIn(10,500)/100f*zoomFactor*transitionScale*reframeScale*motion.scale*(autoCrop?.scale ?: 1f)
                            setScale(finalScale*(if(transform=="Flip H"||transform=="Mirror")-1f else 1f),finalScale*(if(transform=="Flip V")-1f else 1f))
                            postRotate(values.rotation.toFloat()+animationRotation+motion.rotation)
                            postTranslate(values.x/100f+slideOffset+shakeOffset+motion.x+(autoCrop?.translateX ?: 0f),-values.y/100f+motion.y+(autoCrop?.translateY ?: 0f))
                        }
                    }
                })
                val canvasBackground = toolSettings.optString("ratio.canvas_background", "Black")
                if (canvasBackground.startsWith("Blur ") || canvasBackground == "Smart Extend") {
                    val sigma = when (canvasBackground) { "Blur Low" -> 5f; "Blur Medium" -> 10f; "Smart Extend" -> 18f; else -> 16f }
                    val sourceRatio = mediaAspectRatio(uri, ratio)
                    val sharpX = if (sourceRatio < ratio) sourceRatio / ratio else 1f
                    val sharpY = if (sourceRatio > ratio) ratio / sourceRatio else 1f
                    segmentEffects.add(GaussianBlurWithFrameOverlaid(sigma, sharpX.coerceIn(0.05f,1f), sharpY.coerceIn(0.05f,1f)))
                } else {
                    buildCanvasBarsOverlay(uri, ratio, evenWidth, evenHeight)?.let { segmentEffects.add(OverlayEffect(listOf(it))) }
                }
                if (overlays.isNotEmpty()) segmentEffects.add(OverlayEffect(overlays))
                segmentEffects.add(OverlayEffect(listOf(object : BitmapOverlay() {
                    override fun getBitmap(presentationTimeUs: Long) = if(((TransitionCatalog.find(incomingName)?.familyId=="flash")&&transitionIn)||((TransitionCatalog.find(outgoingName)?.familyId=="flash")&&transitionOut))transitionFlashBitmap else opacityBitmap
                    override fun getOverlaySettings(presentationTimeUs: Long): OverlaySettings {
                        val values = transformAt(clipTimelineOffset + TransitionSpeedTimeline.outputOffsetMs(clipStart, segmentStart, playbackSpeed, toolSettings.optString("speed.speed_curve", "None")) + presentationTimeUs / 1000L, previewClipIds.getOrNull(mediaIndex), clipTimelineOffset)
                        val localMs=presentationTimeUs/1000L
                        val fadeIn=animationIn=="Fade"||animationCombo=="Fade"
                        val fadeOut=animationOut=="Fade"||animationCombo=="Fade"
                        val inAlpha=if(fadeIn)(localMs.toFloat()/clipAnimationDuration).coerceIn(0f,1f)else 1f
                        val outAlpha=if(fadeOut)((clipDurationMs-localMs).toFloat()/clipAnimationDuration).coerceIn(0f,1f)else 1f
                        val animationAlpha=minOf(inAlpha,outAlpha)
                        val baseAlpha=1f-values.opacity.coerceIn(0,100)/100f
                        val incomingIsFlash = TransitionCatalog.find(incomingName)?.familyId == "flash"
                        val outgoingIsFlash = TransitionCatalog.find(outgoingName)?.familyId == "flash"
                        val flashInProgress = (localMs.toFloat() / transitionInDuration.coerceAtLeast(1L)).coerceIn(0f, 1f)
                        val flashOutProgress = ((localMs - (clipDurationMs - transitionOutDuration)).toFloat() / transitionOutDuration.coerceAtLeast(1L)).coerceIn(0f, 1f)
                        val flashInAlpha = if (transitionIn && incomingIsFlash && localMs < transitionInDuration) {
                            TransitionFlashOverlayPolicy.alpha(flashInProgress)
                        } else 0f
                        val flashOutAlpha = if (transitionOut && outgoingIsFlash && localMs > clipDurationMs - transitionOutDuration) {
                            TransitionFlashOverlayPolicy.alpha(flashOutProgress)
                        } else 0f
                        val transitionFlashAlpha=maxOf(flashInAlpha,flashOutAlpha)
                        // Fade, Slide, and Zoom are handled by the two-input compositor.
                        // Only Flash adds a timed full-frame bitmap overlay here.
                        val overlayAlpha=maxOf(baseAlpha,1f-animationAlpha,transitionFlashAlpha)
                        return StaticOverlaySettings.Builder().setAlphaScale(overlayAlpha).build()
                    }
                })))
                if (fxPreset == "Fade" || fxPreset == "Flash") {
                    val segmentDurationUs = (segmentEnd - segmentStart).coerceAtLeast(1L) * 1000L
                    val selectedFx = fxPreset
                    segmentEffects.add(OverlayEffect(listOf(object : BitmapOverlay() {
                        override fun getBitmap(presentationTimeUs: Long) = fxBitmap!!
                        override fun getOverlaySettings(presentationTimeUs: Long): OverlaySettings {
                            val alpha = if (selectedFx == "Fade") {
                                val edge = 500_000L
                                val progress = minOf(presentationTimeUs.toFloat() / edge, (segmentDurationUs - presentationTimeUs).toFloat() / edge).coerceIn(0f, 1f)
                                1f - progress
                            } else if ((presentationTimeUs / 250_000L) % 8L == 0L) 0.38f else 0f
                            return StaticOverlaySettings.Builder().setAlphaScale(alpha).build()
                        }
                    })))
                }
                val speedCurveName = toolSettings.optString("speed.speed_curve", "None")
                val segmentAudioEffects = mutableListOf<AudioProcessor>()
                if (isVideo && hasSourceAudio && !audioMuted) {
                    if (silenceRemovalEnabled(raw) && !SilenceRemovalSyncPolicy.shouldApply(
                            SilenceRemovalSyncPolicy.SourceKind.EMBEDDED_VIDEO_AUDIO
                        )
                    ) skippedEmbeddedVideoSilenceRemoval = true
                    val clipGain = (toolSettings.optInt("audio.clip_volume",100) / 100f * audioNormalizationGain(raw)).coerceIn(0f,2f)
                    val clipChannelGain = ChannelMixingAudioProcessor().apply {
                        putChannelMixingMatrix(ChannelMixingMatrix.createForConstantGain(1,1).scaleBy(clipGain))
                        putChannelMixingMatrix(ChannelMixingMatrix.createForConstantGain(2,2).scaleBy(clipGain))
                    }
                    segmentAudioEffects.add(clipChannelGain)
                    if (toolSettings.optBoolean(videoAudioKey("remove_noise",raw),false)) {
                        segmentAudioEffects.add(SonicAudioProcessor().apply { setOutputSampleRateHz(48_000) })
                        segmentAudioEffects.add(RnnoiseAudioProcessor())
                    }
                    val clipEnhancer = toolSettings.optBoolean(videoAudioKey("enhance",raw),false)
                    val bassDb = toolSettings.optInt("audio.eq_bass",0).coerceIn(-12,12).toFloat()
                    val midDb = toolSettings.optInt("audio.eq_mid",0).coerceIn(-12,12).toFloat()
                    val trebleDb = toolSettings.optInt("audio.eq_treble",0).coerceIn(-12,12).toFloat()
                    val finalBass = (bassDb + toolSettings.optInt("audio.bass_boost",0).coerceIn(0,100) * 0.045f).coerceIn(-12f,12f)
                    if (finalBass != 0f || midDb != 0f || trebleDb != 0f || clipEnhancer) segmentAudioEffects.add(AudioToneProcessor(finalBass,midDb,trebleDb,if (clipEnhancer) 0.65f else 0f))
                    val echoAmount = toolSettings.optInt("audio.echo",0).coerceIn(0,100)
                    val reverbAmount = if (toolSettings.optBoolean("audio.reverb",false)) 55 else 0
                    val stereoWidth = toolSettings.optInt("audio.stereo_width",100).coerceIn(0,200)
                    if (echoAmount > 0 || reverbAmount > 0 || stereoWidth != 100) segmentAudioEffects.add(AudioSpatialProcessor(echoAmount,reverbAmount,stereoWidth))
                    val clipFadeIn = (toolSettings.optInt("audio.fade_in",0) * 1000L).coerceAtLeast(0L)
                    val clipFadeOut = (toolSettings.optInt("audio.fade_out",0) * 1000L).coerceAtLeast(0L)
                    if (clipFadeIn > 0L || clipFadeOut > 0L) segmentAudioEffects.add(FadeEnvelopeProcessor(clipFadeIn,clipFadeOut,clipEnd-clipStart,timeOffsetMs=segmentStart-clipStart))
                }
                transitionVideoSources.add(
                    TransitionVideoCompositionFactory.SourceSegment(
                        uri = uri,
                        sourceGroupId = mediaIndex,
                        isVideo = isVideo,
                        sourceStartMs = segmentStart,
                        sourceEndMs = segmentEnd,
                        durationMs = if (isVideo) TransitionSpeedTimeline.outputDurationMs(segmentStart, segmentEnd, playbackSpeed, speedCurveName) else TransitionTimelinePlanner.imageOutputDurationMs(segmentEnd - segmentStart, playbackSpeed),
                        audioEffects = segmentAudioEffects.toList(),
                        videoEffects = segmentEffects.toList(),
                        removeAudio = isVideo && (audioMuted || separateSplitAudio),
                        separateAudio = separateSplitAudio,
                        playbackSpeed = playbackSpeed,
                        speedCurve = toolSettings.optString("speed.speed_curve", "None"),
                        transitionName = incomingName,
                        transitionDurationMs = transitionInDuration
                    )
                )
                val item = EditedMediaItem.Builder(mediaBuilder.build())
                    .setFrameRate(30)
                    .setRemoveAudio(isVideo && (audioMuted || separateSplitAudio))
                    .setEffects(Effects(segmentAudioEffects, segmentEffects))
                    .build()
                videoItems.add(item)
            }
            sequenceOffsetMs += if (isVideo) TransitionSpeedTimeline.outputDurationMs(clipStart, clipEnd, playbackSpeed, toolSettings.optString("speed.speed_curve", "None")) else TransitionTimelinePlanner.imageOutputDurationMs(clipEnd - clipStart, playbackSpeed)
        }
        if (skippedEmbeddedVideoSilenceRemoval) {
            announce("Silence Remover was skipped on embedded video audio to keep the original video and audio synchronized. Use it on separate Music or Voiceover tracks.")
        }
        if (videoItems.isEmpty()) {
            Toast.makeText(this, "No valid clips are available for export.", Toast.LENGTH_LONG).show()
            return
        }
        // Plan every exported segment, including manual split boundaries and imported
        // clip boundaries, then preserve continuous embedded audio beyond overlap-shortened video.
        val transitionPlan = TransitionExportPlanBuilder.plan(
            transitionVideoSources.map { source ->
                TransitionExportPlanBuilder.Segment(
                    durationMs = source.durationMs,
                    incomingTransitionName = source.transitionName,
                    incomingTransitionDurationMs = source.transitionDurationMs
                )
            }
        )
        val continuousSplitAudioLanes = AudioTimelinePlanner.groupContiguousSourceSegments(
            transitionVideoSources.mapIndexed { index, source ->
                AudioTimelinePlanner.SplitSourceSegmentRequest(
                    sourceGroupId = source.sourceGroupId,
                    sourceStartMs = source.sourceStartMs,
                    sourceEndMs = source.sourceEndMs,
                    timelineStartMs = transitionPlan.clipTimelineStartsMs[index],
                    outputDurationMs = source.durationMs,
                    playbackSpeed = source.playbackSpeed,
                    speedCurve = source.speedCurve,
                    hasAudio = source.separateAudio,
                    muted = !source.separateAudio
                )
            }
        )
        val splitAudioTailMs = AudioTimelinePlanner.requiredVideoTailDurationMs(
            transitionPlan.totalDurationMs,
            continuousSplitAudioLanes
        )
        var transitionTailFrameFile: File? = null
        val transitionTailFrameUri = if (splitAudioTailMs > 0L) {
            val lastVisual = transitionVideoSources.last()
            if (lastVisual.isVideo) {
                val tailFile = runCatching { createTransitionTailFrame(lastVisual) }.getOrElse { failure ->
                    Toast.makeText(
                        this,
                        "Could not preserve the final audio tail: ${failure.message ?: "final frame unavailable"}",
                        Toast.LENGTH_LONG
                    ).show()
                    return
                }
                transitionTailFrameFile = tailFile
                Uri.fromFile(tailFile)
            } else {
                lastVisual.uri
            }
        } else null
        // Keep the original transition-composed project duration for independent
        // Music/Voiceover mapping. Only the visual composition is extended for embedded audio.
        val independentAudioTimelineDurationMs = transitionPlan.totalDurationMs
        // Extend the visual timeline with a still of the final frame, never by cutting
        // the continuous source-audio lane at an internal transition overlap.
        videoTotalDurationMs = transitionPlan.totalDurationMs + splitAudioTailMs
        val exportCompositionData = try {
        val transitionVideoLanes = TransitionVideoCompositionFactory.build(
            transitionVideoSources,
            transitionPlan,
            transitionTailFrameUri,
            splitAudioTailMs,
            outputSize = Size(evenWidth, evenHeight)
        )
        val sequences = transitionVideoLanes.sequences.toMutableList()
        var skippedContinuousSilenceRemoval = false
        continuousSplitAudioLanes.forEach { lane ->
            val source = transitionVideoSources[lane.firstSegmentIndex]
            val audioMedia = MediaItem.Builder().setUri(source.uri).setClippingConfiguration(
                MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionMs(lane.sourceStartMs)
                    .setEndPositionMs(lane.sourceEndMs)
                    .build()
            ).build()
            // One original-source read per imported clip keeps split audio continuous.
            // The transition planner's overlapping video start offsets are deliberately
            // not applied to the audio samples, so an internal split cannot replay them.
            // Rebuild the source-audio envelope for the complete coalesced range.
            // Reusing the first split segment's fade processor would fade out at that
            // internal split boundary and could create an audible dip before later samples.
            val effectSelection = ContinuousSourceAudioEffectPolicy.preserveVideoTimeline(source.audioEffects)
            if (effectSelection.skippedEffectNames.isNotEmpty()) {
                skippedContinuousSilenceRemoval = true
            }
            val continuousAudioEffects = effectSelection.processors
                .filterNot { it is FadeEnvelopeProcessor }
                .toMutableList()
            val continuousFadeInMs = (toolSettings.optInt("audio.fade_in", 0) * 1_000L).coerceAtLeast(0L)
            val continuousFadeOutMs = (toolSettings.optInt("audio.fade_out", 0) * 1_000L).coerceAtLeast(0L)
            if (continuousFadeInMs > 0L || continuousFadeOutMs > 0L) {
                continuousAudioEffects.add(
                    FadeEnvelopeProcessor(
                        continuousFadeInMs,
                        continuousFadeOutMs,
                        (lane.sourceEndMs - lane.sourceStartMs).coerceAtLeast(1L)
                    )
                )
            }
            if (lane.playbackSpeed != 1f || lane.speedCurve != "None") {
                continuousAudioEffects.add(
                    Effects.createExperimentalSpeedChangingEffect(
                        TransitionSpeedTimeline.speedProvider(
                            lane.sourceStartMs, lane.playbackSpeed, lane.speedCurve
                        )
                    ).first
                )
            }
            val audioItem = EditedMediaItem.Builder(audioMedia)
                .setRemoveVideo(true)
                .setEffects(Effects(continuousAudioEffects, emptyList()))
                .build()
            val silence = EditedMediaItem.Builder(
                MediaItem.fromUri(Uri.fromFile(createSilenceWav(lane.timelineStartMs)))
            ).setRemoveVideo(true).build()
            sequences.add(
                if (lane.timelineStartMs > 0L) EditedMediaItemSequence.Builder(silence).addItem(audioItem).build()
                else EditedMediaItemSequence.Builder(audioItem).build()
            )
        }
        if (skippedContinuousSilenceRemoval) {
            announce("Silence Remover was skipped on continuous split-video audio to preserve audio and video synchronization.")
        }
        overlayUri?.let { raw ->
            val overlay = Uri.parse(raw)
            if (resolvedMediaMimeType(overlay)?.startsWith("video/") == true) {
                val overlayDuration = mediaDurationMs(overlay).coerceAtLeast(1L)
                val overlayEnd = minOf(overlayDuration, videoTotalDurationMs.coerceAtLeast(1L))
                val overlayMedia = MediaItem.Builder().setUri(overlay).setClippingConfiguration(
                    MediaItem.ClippingConfiguration.Builder().setStartPositionMs(0).setEndPositionMs(overlayEnd).build()
                ).build()
                val overlayTransform = object : MatrixTransformation {
                    override fun getMatrix(presentationTimeUs: Long): Matrix = Matrix().apply {
                        setScale(0.45f, 0.45f)
                        postTranslate(0.25f, 0.25f)
                    }
                }
                val overlayEffects = Effects(emptyList(), listOf(overlayTransform, AlphaScale(toolSettings.optInt("overlay.opacity", 100).coerceIn(0, 100) / 100f)))
                val overlayItem = EditedMediaItem.Builder(overlayMedia).setRemoveAudio(true).setEffects(overlayEffects).build()
                sequences.add(EditedMediaItemSequence.Builder(overlayItem).setIsLooping(overlayDuration < videoTotalDurationMs).build())
            }
        }
        fun buildAudioSequence(rawUri: String, looping: Boolean, startOffsetMs: Long): EditedMediaItemSequence {
            val sourceDurationMs = mediaDurationMs(Uri.parse(rawUri)).toLong().coerceAtLeast(1L)
            val trackDurationMs = IndependentAudioDurationPolicy.trackDurationMs(
                sourceDurationMs,
                looping,
                independentAudioTimelineDurationMs,
                startOffsetMs
            )
            val offsetMs = startOffsetMs.coerceIn(0L, independentAudioTimelineDurationMs.coerceAtLeast(0L))
            val splitKey = "audio:" + rawUri
            val splitPoints = clipSplits[splitKey].orEmpty().filter { it > 0L && it < sourceDurationMs }.distinct().sorted()
            val duckMusic = rawUri != voiceUri && toolSettings.optBoolean("audio.auto_ducking",false) && !voiceUri.isNullOrBlank()
            val normalizedGain = audioNormalizationGain(rawUri)
            val gain = IndependentAudioTrackPolicy.gain(rawUri == voiceUri, voiceVolume, audioVolume, normalizedGain, duckMusic)
            val echoAmount = toolSettings.optInt("audio.echo",0).coerceIn(0,100)
            val reverbAmount = if (toolSettings.optBoolean("audio.reverb",false)) 55 else 0
            val stereoWidth = toolSettings.optInt("audio.stereo_width",100).coerceIn(0,200)
            val enhancer = toolSettings.optBoolean("audio.enhancer",false)
            val bassDb = toolSettings.optInt("audio.eq_bass",0).coerceIn(-12,12).toFloat()
            val midDb = toolSettings.optInt("audio.eq_mid",0).coerceIn(-12,12).toFloat()
            val trebleDb = toolSettings.optInt("audio.eq_treble",0).coerceIn(-12,12).toFloat()
            val bassBoost = toolSettings.optInt("audio.bass_boost",0).coerceIn(0,100)
            val finalBass = (bassDb + bassBoost * 0.045f).coerceIn(-12f,12f)
            val fadeInMs = (toolSettings.optInt("audio.fade_in",0) * 1000L).coerceAtLeast(0L)
            val fadeOutMs = (toolSettings.optInt("audio.fade_out",0) * 1000L).coerceAtLeast(0L)
            val captionArray = toolSettings.optJSONArray("text.captions")
            val duckIntervals = if (duckMusic && captionArray != null && captionArray.length() > 0) {
                (0 until captionArray.length()).mapNotNull { index ->
                    captionArray.optJSONObject(index)?.let { caption ->
                        val start = (caption.optLong("startMs") - offsetMs).coerceAtLeast(0L)
                        val end = (caption.optLong("endMs") - offsetMs).coerceAtMost(trackDurationMs)
                        if (end > start) start to end else null
                    }
                }
            } else if (duckMusic) listOf(0L to trackDurationMs) else emptyList()
            fun buildSegment(startMs: Long, endMs: Long, timelineOffsetMs: Long): EditedMediaItem {
                val media = MediaItem.Builder().setUri(Uri.parse(rawUri)).setClippingConfiguration(
                    MediaItem.ClippingConfiguration.Builder().setStartPositionMs(startMs).setEndPositionMs(endMs).build()
                ).build()
                val processors = mutableListOf<AudioProcessor>()
                if (silenceRemovalEnabled(rawUri) && SilenceRemovalSyncPolicy.shouldApply(
                        SilenceRemovalSyncPolicy.SourceKind.INDEPENDENT_AUDIO_TRACK
                    )
                ) processors.add(SilenceRemovalAudioProcessor(silenceKeepDurationMs(rawUri)))
                if ((toolSettings.optBoolean("audio.noise_removal",false) || toolSettings.optBoolean("audio.noise_reduction",false)) && !toolSettings.optBoolean("audio.denoised." + rawUri.hashCode(),false)) {
                    processors.add(SonicAudioProcessor().apply { setOutputSampleRateHz(48_000) })
                    processors.add(RnnoiseAudioProcessor())
                }
                if (echoAmount > 0 || reverbAmount > 0 || stereoWidth != 100) processors.add(AudioSpatialProcessor(echoAmount,reverbAmount,stereoWidth))
                if (finalBass != 0f || midDb != 0f || trebleDb != 0f || enhancer) processors.add(AudioToneProcessor(finalBass,midDb,trebleDb,if (enhancer) 0.65f else 0f))
                val channelProcessor = ChannelMixingAudioProcessor().apply {
                    putChannelMixingMatrix(ChannelMixingMatrix.createForConstantGain(1,1).scaleBy(gain))
                    putChannelMixingMatrix(ChannelMixingMatrix.createForConstantGain(2,2).scaleBy(gain))
                }
                processors.add(channelProcessor)
                if (fadeInMs > 0L || fadeOutMs > 0L || duckIntervals.isNotEmpty() || duckMusic) {
                    processors.add(FadeEnvelopeProcessor(fadeInMs,fadeOutMs,trackDurationMs,duckIntervals,if (duckMusic) 0.28f else 1f,timelineOffsetMs))
                }
                val pitchSemitones = toolSettings.optInt("audio.pitch",0).coerceIn(-12,12)
                if (pitchSemitones != 0) SonicAudioProcessor().also { it.setPitch(Math.pow(2.0,pitchSemitones / 12.0).toFloat()); processors.add(it) }
                return EditedMediaItem.Builder(media).setRemoveVideo(true).setEffects(Effects(processors,emptyList())).build()
            }
            val sequenceBuilder = if (offsetMs > 0L) {
                val silence = EditedMediaItem.Builder(MediaItem.fromUri(Uri.fromFile(createSilenceWav(offsetMs)))).setRemoveVideo(true).build()
                EditedMediaItemSequence.Builder(silence)
            } else null
            var builder = sequenceBuilder
            var cycleOffsetMs = 0L
            var remainingTrackMs = trackDurationMs
            while (remainingTrackMs > 0L) {
                val cycleLength = minOf(sourceDurationMs,remainingTrackMs).coerceAtLeast(1L)
                val cycleBoundaries = (listOf(0L) + splitPoints.filter { it < cycleLength } + listOf(cycleLength)).distinct().sorted()
                for (index in 0 until cycleBoundaries.size - 1) {
                    val segmentStart = cycleBoundaries[index]
                    val segmentEnd = cycleBoundaries[index+1]
                    val item = buildSegment(segmentStart,segmentEnd,cycleOffsetMs+segmentStart)
                    if (builder == null) builder = EditedMediaItemSequence.Builder(item) else builder!!.addItem(item)
                }
                cycleOffsetMs += cycleLength
                remainingTrackMs -= cycleLength
                if (!looping) break
            }
            return builder?.build() ?: throw IllegalStateException("Audio sequence is empty.")
        }
        if (!audioUri.isNullOrBlank()) sequences.add(buildAudioSequence(audioUri!!, true, audioStartMs))
        if (!voiceUri.isNullOrBlank()) sequences.add(buildAudioSequence(voiceUri!!, false, voiceStartMs))
        val composition = Composition.Builder(sequences)
            .setVideoCompositorSettings(transitionVideoLanes.compositorSettings)
            .build()
        // A split source is known to contain embedded audio because the extraction
        // policy only enables separateAudio after checking the source audio track.
        // Unsplit silent videos must not be treated as requiring an audio track.
        val expectRenderedAudio = continuousSplitAudioLanes.isNotEmpty() ||
            !audioUri.isNullOrBlank() || !voiceUri.isNullOrBlank()
        val minimumContinuousAudioEndMs = continuousSplitAudioLanes.maxOfOrNull { it.timelineEndMs } ?: 0L
        val verifyContinuousAudioSync = continuousSplitAudioLanes.isNotEmpty() &&
            audioUri.isNullOrBlank() && voiceUri.isNullOrBlank()
        Triple(composition, expectRenderedAudio, minimumContinuousAudioEndMs to verifyContinuousAudioSync)
        } catch (failure: Exception) {
            transitionTailFrameFile?.delete()
            transitionTailFrameFile = null
            ExportService.finish(applicationContext)
            Toast.makeText(
                this,
                "Could not prepare export: ${failure.message ?: failure.javaClass.simpleName}",
                Toast.LENGTH_LONG
            ).show()
            return
        }
        val composition = exportCompositionData.first
        val expectRenderedAudio = exportCompositionData.second
        val minimumContinuousAudioEndMs = exportCompositionData.third.first
        val verifyContinuousAudioSync = exportCompositionData.third.second

        val cancellationGuard = ExportCancellationGuard()
        ExportCoordinator.cancellationGuard = cancellationGuard
        exportDialog = ProgressDialog(this).apply {
            setTitle("Exporting video")
            setMessage("Preparing your edited video...")
            setProgressStyle(ProgressDialog.STYLE_HORIZONTAL)
            max = 100
            setCancelable(true)
            setOnCancelListener {
                cancellationGuard.cancel()
                activeTransformer?.cancel()
                activeTransformer = null
                transitionTailFrameFile?.delete()
                transitionTailFrameFile = null
                ExportCoordinator.transformer = null
                ExportCoordinator.cancellationGuard = null
                ExportService.finish(applicationContext)
                exportProgressHandler.removeCallbacks(exportProgressTask)
                output.delete()
                Toast.makeText(this@EditorActivity, "Export cancelled.", Toast.LENGTH_SHORT).show()
            }
            show()
        }
        val listener = object : Transformer.Listener {
            override fun onCompleted(composition: androidx.media3.transformer.Composition, exportResult: ExportResult) {
                if (!cancellationGuard.mayPublish()) {
                    activeTransformer = null
                    transitionTailFrameFile?.delete()
                    transitionTailFrameFile = null
                    ExportCoordinator.transformer = null
                    ExportCoordinator.cancellationGuard = null
                    ExportService.finish(applicationContext)
                    exportProgressHandler.removeCallbacks(exportProgressTask)
                    exportDialog?.dismiss()
                    exportDialog = null
                    output.delete()
                    return
                }
                activeTransformer = null
                transitionTailFrameFile?.delete()
                transitionTailFrameFile = null
                ExportCoordinator.transformer = null
                // Keep the shared guard reachable while rendered-output verification runs.
                // The notification cancel action must still be able to cancel before publication.
                exportProgressHandler.removeCallbacks(exportProgressTask)
                exportDialog?.dismiss()
                exportDialog = null
                Thread({
                    val verificationFailure = verifyRenderedExport(
                        output,
                        videoTotalDurationMs,
                        evenWidth,
                        evenHeight,
                        minimumContinuousAudioEndMs,
                        expectRenderedAudio,
                        TransitionTimelinePlanner.transitionBoundarySampleTimesMs(transitionPlan.transitions),
                        verifyContinuousAudioSync
                    )
                    runOnUiThread {
                        if (verificationFailure != null) {
                            output.delete()
                            ExportCoordinator.cancellationGuard = null
                            ExportService.finish(applicationContext)
                            showExportFailureDialog(
                                "Rendered export verification failed",
                                verificationFailure,
                                IllegalStateException(verificationFailure)
                            )
                        } else if (cancellationGuard.tryBeginPublish()) {
                            // Publication is now reserved; late notification cancels cannot revoke it.
                            ExportCoordinator.cancellationGuard = null
                            publishExport(output)
                        } else {
                            output.delete()
                            ExportCoordinator.cancellationGuard = null
                            ExportService.finish(applicationContext)
                        }
                    }
                }, "vcs-rendered-export-check").start()
            }
            override fun onError(composition: androidx.media3.transformer.Composition, exportResult: ExportResult, exportException: ExportException) {
                if (!cancellationGuard.mayPublish()) {
                    activeTransformer = null
                    transitionTailFrameFile?.delete()
                    transitionTailFrameFile = null
                    ExportCoordinator.transformer = null
                    ExportCoordinator.cancellationGuard = null
                    ExportService.finish(applicationContext)
                    exportProgressHandler.removeCallbacks(exportProgressTask)
                    exportDialog?.dismiss()
                    exportDialog = null
                    output.delete()
                    return
                }
                activeTransformer = null
                transitionTailFrameFile?.delete()
                transitionTailFrameFile = null
                ExportCoordinator.transformer = null
                ExportCoordinator.cancellationGuard = null
                ExportService.finish(applicationContext)
                exportProgressHandler.removeCallbacks(exportProgressTask)
                exportDialog?.dismiss()
                exportDialog = null
                output.delete()
                showExportFailureDialog(
                    "Video export failed",
                    "The export engine stopped before completing.\nReason: " + (exportException.message ?: "No error message supplied by the encoder."),
                    exportException
                )
            }
        }
        runCatching {
            val targetBitrate = exportSize.targetBitrate
            if (!supportsH264ExportSize(evenWidth, evenHeight)) {
                throw IllegalStateException("This device does not report an H.264 encoder that supports ${evenWidth}×${evenHeight} at 30 FPS. Choose a lower resolution.")
            }
            val encoderFactory = DefaultEncoderFactory.Builder(applicationContext)
                .setRequestedVideoEncoderSettings(VideoEncoderSettings.Builder().setBitrate(targetBitrate).build())
                .setRequestedAudioEncoderSettings(AudioEncoderSettings.Builder().setBitrate(192_000).build())
                .setEnableFallback(true)
                .build()
            activeTransformer = Transformer.Builder(applicationContext)
                .setVideoMimeType(MimeTypes.VIDEO_H264)
                .setAudioMimeType(MimeTypes.AUDIO_AAC)
                .setEncoderFactory(encoderFactory)
                .addListener(listener)
                .build()
            ExportCoordinator.transformer = activeTransformer
            ExportService.start(this)
            activeTransformer?.start(composition, output.absolutePath)
            exportProgressHandler.post(exportProgressTask)
            announce("Video export started.")
        }.onFailure {
            activeTransformer = null
            transitionTailFrameFile?.delete()
            transitionTailFrameFile = null
            ExportCoordinator.transformer = null
                ExportCoordinator.cancellationGuard = null
            ExportService.finish(applicationContext)
            exportProgressHandler.removeCallbacks(exportProgressTask)
            exportDialog?.dismiss()
            exportDialog = null
            output.delete()
            showExportFailureDialog("Could not start export", it.message ?: "Unknown error", it)
        }
    }

    private fun createTransitionTailFrame(source: TransitionVideoCompositionFactory.SourceSegment): File {
        require(source.isVideo && source.sourceEndMs > 0L) { "A valid final video frame is required." }
        val retriever = MediaMetadataRetriever()
        val bitmap = try {
            retriever.setDataSource(this, source.uri)
            val width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull()?.coerceAtLeast(1) ?: 1920
            val height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull()?.coerceAtLeast(1) ?: 1080
            val scale = minOf(1f, 1920f / maxOf(width, height).toFloat())
            val targetWidth = (width * scale).toInt().coerceAtLeast(1)
            val targetHeight = (height * scale).toInt().coerceAtLeast(1)
            val timeUs = ((source.sourceEndMs - 1L).coerceAtLeast(0L)) * 1_000L
            val frame = if (Build.VERSION.SDK_INT >= 27) {
                retriever.getScaledFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST, targetWidth, targetHeight)
            } else {
                retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST)
            }
            frame ?: throw IllegalStateException("Could not decode the final video frame for the audio tail.")
        } finally {
            retriever.release()
        }
        // Keep the hold frame lossless before the user's selected export encoder
        // applies the project's output resolution and bitrate settings.
        val file = File(cacheDir, ExportTempFileCleanup.TRANSITION_TAIL_PREFIX + "${System.nanoTime()}.png")
        try {
            FileOutputStream(file).use { stream ->
                if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)) {
                    throw IllegalStateException("Could not write the final video frame.")
                }
                stream.flush()
            }
            return file
        } catch (failure: Throwable) {
            file.delete()
            throw failure
        } finally {
            bitmap.recycle()
        }
    }

    /**
     * Performs a bounded post-render inspection before the output is published.
     * This verifies the MP4 tracks, duration, continuous split-audio coverage,
     * and decodability of representative frames. It does not claim visual
     * transition-quality or sample-perfect audio verification.
     */
    private fun verifyRenderedExport(
        file: File,
        expectedVideoDurationMs: Long,
        expectedVideoWidth: Int,
        expectedVideoHeight: Int,
        minimumAudioDurationMs: Long,
        expectAudioTrack: Boolean,
        transitionBoundarySampleTimesMs: List<Long> = emptyList(),
        verifyContinuousAudioSync: Boolean = false
    ): String? {
        if (!file.exists() || file.length() <= 0L) return "The rendered MP4 is missing or empty."
        val extractor = MediaExtractor()
        val retriever = MediaMetadataRetriever()
        return try {
            extractor.setDataSource(file.absolutePath)
            val tracks = (0 until extractor.trackCount).map { index ->
                val format = extractor.getTrackFormat(index)
                RenderedMp4VerificationPolicy.Track(
                    mimeType = format.getString(MediaFormat.KEY_MIME).orEmpty(),
                    durationUs = if (format.containsKey(MediaFormat.KEY_DURATION)) {
                        format.getLong(MediaFormat.KEY_DURATION).coerceAtLeast(0L)
                    } else 0L,
                    width = if (format.containsKey(MediaFormat.KEY_WIDTH)) format.getInteger(MediaFormat.KEY_WIDTH) else 0,
                    height = if (format.containsKey(MediaFormat.KEY_HEIGHT)) format.getInteger(MediaFormat.KEY_HEIGHT) else 0
                )
            }
            retriever.setDataSource(file.absolutePath)
            val metadataDurationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
            val verification = RenderedMp4VerificationPolicy.verify(
                tracks = tracks,
                fallbackVideoDurationMs = metadataDurationMs,
                expectedVideoDurationMs = expectedVideoDurationMs,
                expectedWidth = expectedVideoWidth,
                expectedHeight = expectedVideoHeight,
                expectAudioTrack = expectAudioTrack,
                minimumAudioDurationMs = minimumAudioDurationMs,
                verifyContinuousAudioSync = verifyContinuousAudioSync
            )
            verification.failure?.let { return it }
            val actualVideoDurationMs = verification.videoDurationMs
            val sampleTimesUs = TransitionFrameSamplePolicy.sampleTimesMs(
                actualVideoDurationMs,
                transitionBoundarySampleTimesMs
            ).map { TransitionTimelinePlanner.millisecondsToMicroseconds(it) }
            for (timeUs in sampleTimesUs) {
                val frame = if (Build.VERSION.SDK_INT >= 27) {
                    retriever.getScaledFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST, 640, 640)
                } else {
                    retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST)
                } ?: return "A representative rendered video frame could not be decoded at ${timeUs / 1_000L} ms."
                frame.recycle()
            }
            null
        } catch (failure: Exception) {
            "The rendered MP4 could not be inspected: ${failure.message ?: failure.javaClass.simpleName}"
        } finally {
            runCatching { extractor.release() }
            runCatching { retriever.release() }
        }
    }

    private fun publishExport(file: File) {
        if (!file.exists() || file.length() == 0L) {
            file.delete()
            ExportCoordinator.cancellationGuard = null
            ExportService.finish(applicationContext)
            Toast.makeText(this, "Export output file is missing.", Toast.LENGTH_LONG).show()
            return
        }
        var pendingMediaStoreUri: Uri? = null
        var legacySavedFile: File? = null
        runCatching {
            val outputUri: Uri
            if (android.os.Build.VERSION.SDK_INT >= 29) {
                val values = ContentValues().apply {
                    put(MediaStore.Video.Media.DISPLAY_NAME, file.name)
                    put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                    put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/VisionCraftStudio")
                    put(MediaStore.Video.Media.IS_PENDING, 1)
                }
                outputUri = contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                    ?: throw IllegalStateException("Could not create Movies output entry")
                pendingMediaStoreUri = outputUri
                contentResolver.openOutputStream(outputUri)?.use { target -> file.inputStream().use { it.copyTo(target) } }
                    ?: throw IllegalStateException("Could not write exported video")
                values.clear()
                values.put(MediaStore.Video.Media.IS_PENDING, 0)
                if (contentResolver.update(outputUri, values, null, null) <= 0) {
                    throw IllegalStateException("Could not finalize the Movies output entry")
                }
                pendingMediaStoreUri = null
                file.delete()
            } else {
                val folder = getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: filesDir
                val saved = File(folder, file.name)
                legacySavedFile = saved
                file.copyTo(saved, overwrite = true)
                file.delete()
                outputUri = FileProvider.getUriForFile(this, "$packageName.fileprovider", saved)
            }
            // Stop the foreground progress service as soon as the verified file is saved.
            ExportService.complete(applicationContext)
            Toast.makeText(applicationContext, "Video saved to Movies/VisionCraftStudio.", Toast.LENGTH_LONG).show()
            if (!isFinishing && !isDestroyed) {
                announce("Export complete. Video saved.")
                AlertDialog.Builder(this)
                    .setTitle("Export complete")
                    .setMessage("Your video is saved in Movies/VisionCraftStudio.")
                    .setPositiveButton("Share") { _, _ ->
                        startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                            type = "video/mp4"
                            putExtra(Intent.EXTRA_STREAM, outputUri)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }, "Share exported video"))
                    }
                    .setNegativeButton("Done", null)
                    .show()
            }
        }.onFailure {
            pendingMediaStoreUri?.let { uri -> runCatching { contentResolver.delete(uri, null, null) } }
            legacySavedFile?.delete()
            file.delete()
            ExportCoordinator.cancellationGuard = null
            ExportService.finish(applicationContext)
            Toast.makeText(this, "Export completed but saving failed: " + (it.message ?: "Unknown error"), Toast.LENGTH_LONG).show()
        }
    }

    override fun onRequestPermissionsResult(requestCode:Int,permissions:Array<out String>,grantResults:IntArray){super.onRequestPermissionsResult(requestCode,permissions,grantResults);if(grantResults.firstOrNull()==PackageManager.PERMISSION_GRANTED){if(requestCode==8104)startVoiceCountdown()else if(requestCode==8105)startAutoCaptions()}else if(requestCode==8104||requestCode==8105)announce("Microphone permission is required for this audio feature.")}

    override fun onActivityResult(requestCode:Int,resultCode:Int,data:Intent?) {
        super.onActivityResult(requestCode,resultCode,data)
        if(resultCode!=RESULT_OK)return
        val uri=data?.data?:return
        runCatching { contentResolver.takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        when(requestCode){
            REQUEST_AUDIO -> {
                audioStartMs=0L
                audioUri=uri.toString()
                prepareAudioTrack(uri, false)
                saveDraft();audioTargetTrack="Music";openTool("Audio")
            }
            REQUEST_VOICE -> {
                voiceStartMs=playhead
                voiceUri=uri.toString()
                prepareAudioTrack(uri, true)
                saveDraft();audioTargetTrack="SFX/Voiceover";openTool("Audio")
            }
            REQUEST_OVERLAY -> { val type=resolvedMediaMimeType(uri)?: "";if(type.startsWith("image/")||type.startsWith("video/")){saveSnapshot();overlayUri=uri.toString();saveDraft();updatePreviewOverlays();openTool("Overlay")}else announce("Choose an image or video for the overlay.") }
            REQUEST_REPLACE -> { val type=resolvedMediaMimeType(uri)?: "";if((type.startsWith("image/")||type.startsWith("video/"))&&previewMediaUris.isNotEmpty()){saveSnapshot();val items=previewMediaUris.toMutableList();items[currentPreviewIndex]=uri;previewMediaUris=items;clipTrims.remove(clipStateKey(currentPreviewIndex));clipSplits.remove(clipStateKey(currentPreviewIndex));val duration=mediaDurationMs(uri).coerceIn(1L,Int.MAX_VALUE.toLong()).toInt();clipTrims[clipStateKey(currentPreviewIndex)]=ClipTrim(0,duration);savedMediaOrder=items.map{it.toString()};saveDraft();render();announce("Selected clip replaced.")}else announce("Choose a video or image to replace this clip.") }
            REQUEST_CANVAS -> { if((resolvedMediaMimeType(uri)?: "").startsWith("image/")){saveSnapshot();toolSettings.put("ratio.custom_background",uri.toString());saveDraft();updatePreviewOverlays();openTool("Ratio")}else announce("Choose an image for the canvas background.") }
        }
    }

    private fun openSheet() {
        sheetTriggerLabel="Keyframe ◇";activeToolName="Keyframe"
        sheet?.let { (it.parent as? ViewGroup)?.removeView(it); sheet=null; render(); return }
        val p=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setPadding(dp(7),dp(5),dp(7),dp(5)); setBackgroundColor(bg) }
        p.addView(LinearLayout(this).apply {
            gravity=Gravity.CENTER_VERTICAL
            addView(button("Reset","Reset values"){ saveSnapshot(); scale=100;xPos=0;yPos=0;this@EditorActivity.rotation=0;opacity=100;refreshSheet() },LinearLayout.LayoutParams(0,dp(40),1f))
            addView(label("KEYFRAME",14,Color.WHITE).apply{gravity=Gravity.CENTER},LinearLayout.LayoutParams(0,dp(40),2f))
            addView(button("Done","Close keyframe panel"){ closeSheet() },LinearLayout.LayoutParams(0,dp(40),1f))
        },lp(-1,dp(50)))
        p.addView(LinearLayout(this).apply {
            gravity=Gravity.CENTER
            listOf(1,5,10).forEach { n -> addView(button("$n%","Set step to $n percent"){step=n;refreshSheet()},lp(dp(72),dp(48))) }
        },lp(-1,dp(48)))
        p.addView(button("Auto Keyframe","Analyze this clip and generate automatic keyframes without replacing manual keyframes") {
            runAutoKeyframe()
        }, lp(-1, dp(48)))
        p.addView(control("Zoom",scale,"%",10,500){scale=it})
        p.addView(control("X Position",xPos,"",-100,100){xPos=it})
        p.addView(control("Y Position",yPos,"",-100,100){yPos=it})
        p.addView(control("Rotation",rotation,"°",-180,180){rotation=it})
        p.addView(control("Opacity",opacity,"%",0,100){opacity=it})
        p.addView(LinearLayout(this).apply {
            gravity=Gravity.CENTER
            addView(button("Prev ◇","Previous keyframe"){seekFrame(-1)},lp(dp(82),dp(48)))
            addView(button("Add / Remove","Toggle keyframe"){toggleFrame()},lp(dp(116),dp(48)))
            addView(button("Next ◇","Next keyframe"){seekFrame(1)},lp(dp(82),dp(40)))
        },lp(-1,dp(42)))
        p.addView(LinearLayout(this).apply {
            gravity=Gravity.CENTER
            listOf("Linear","Ease In","Ease Out").forEach { e -> addView(button(e,"$e interpolation"){setEasing(e)},lp(dp(88),dp(48))) }
        },lp(-1,dp(40)))
        sheet=LinearLayout(this).apply {
            orientation=LinearLayout.VERTICAL
            setBackgroundColor(bg)
            importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_YES
            addView(ScrollView(this@EditorActivity).apply { isFillViewport=false; isFocusable=false; contentDescription="Keyframe editing controls"; addView(p) },LinearLayout.LayoutParams(-1,0,1f))
            addView(toolbar(),lp(-1,dp(104)))
        }
        refreshEditorSheet()
        sheet?.sendAccessibilityEvent(android.view.accessibility.AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED)
        p.getChildAt(0)?.requestFocus()
    }

    private fun control(name:String,value:Int,unit:String,min:Int,max:Int,change:(Int)->Unit):View {
        val box=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(2),dp(3),dp(2),dp(3))}
        box.addView(label(name,12,Color.WHITE),lp(-1,dp(24)))
        var activeStep=step
        lateinit var readout:Button
        fun applyValue(next:Int){val v=next.coerceIn(min,max);saveSnapshot();change(v);readout.text=getString(R.string.value_with_unit,v,unit);readout.contentDescription=getString(R.string.value_description,name,v,unit);applyTransform();saveDraft();announce(getString(R.string.value_description,name,v,unit))}
        readout=button(value.toString()+unit,name+" exact value. Tap to enter"){val field=EditText(this).apply{inputType=InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_SIGNED;setText(readout.text.toString().removeSuffix(unit));selectAll()};AlertDialog.Builder(this).setTitle("Set "+name).setView(field).setNegativeButton("Cancel",null).setPositiveButton("Apply"){_,_->field.text.toString().toIntOrNull()?.let{applyValue(it)}}.show()}
        val row=buildStepperRow(name,readout,activeStep.toString()+unit,
            {applyValue(readout.text.toString().removeSuffix(unit).toIntOrNull()?.minus(activeStep)?:value-activeStep)},
            {applyValue(readout.text.toString().removeSuffix(unit).toIntOrNull()?.plus(activeStep)?:value+activeStep)})
        box.addView(row,lp(-1,dp(54)))
        val pills=LinearLayout(this).apply{gravity=Gravity.CENTER}
        listOf(1,5,10).forEach{n->pills.addView(button(if(n==activeStep)"✓ "+n else n.toString(),"Set "+name+" step to "+n){activeStep=n;step=n;updateStepperRowDescriptions(row,name,activeStep.toString()+unit);for(i in 0 until pills.childCount)(pills.getChildAt(i) as Button).text=if(listOf(1,5,10)[i]==n)"✓ "+n else listOf(1,5,10)[i].toString();announce(name+" step "+n)},LinearLayout.LayoutParams(0,dp(44),1f))}
        box.addView(pills,lp(-1,dp(50)));return box
    }
    private fun buildStepperRow(title:String,readout:Button,step:String,onDecrease:()->Unit,onIncrease:()->Unit):LinearLayout {
        val row=LinearLayout(this).apply{gravity=Gravity.CENTER_VERTICAL}
        val minus=button("−","Decrease "+title+" minus "+step,onDecrease).apply{background=shape(Color.BLACK)}
        readout.apply{background=shape(Color.BLACK);minWidth=dp(48);minHeight=dp(48)}
        val plus=button("+","Increase "+title+" plus "+step,onIncrease).apply{background=shape(Color.BLACK)}
        row.addView(minus,lp(dp(56),dp(52)))
        row.addView(readout,LinearLayout.LayoutParams(0,dp(52),1f))
        row.addView(plus,lp(dp(56),dp(52)))
        return row
    }
    private fun updateStepperRowDescriptions(row:LinearLayout,title:String,step:String) {
        (row.getChildAt(0) as? View)?.contentDescription="Decrease "+title+" minus "+step
        (row.getChildAt(2) as? View)?.contentDescription="Increase "+title+" plus "+step
    }

    private fun refreshSheet(){ sheet=null; openSheet() }
    private fun closeSheet(){
        val closedTool=activeToolName
        if (closedTool in setOf("Trim","Clip Duration","Animation","Auto Motion","Transform","Reverse","Move Clip","Replace Clip","Duplicate Clip","Freeze Frame","Extract Audio","Delete Clip","Delete & Gap","Freeze & Reverse","Video Stabilization","Crop","Center Reframe","Speed","Split","Clip Audio","Audio Volume","Audio Fade","Audio Enhance")) {
            val returnTool = when {
                closedTool == "Split" && splitTargetAudio -> "Audio"
                closedTool in setOf("Audio Volume","Audio Fade","Audio Enhance") -> "Audio"
                else -> "Edit"
            }
            openTool(returnTool); announce(closedTool + " controls closed."); return
        }
        sheet?.let{(it.parent as? ViewGroup)?.removeView(it)};sheet=null;activeToolName="Edit";refreshEditorSheet()
        findButtonByText(sheetTriggerLabel)?.requestFocus()
        findButtonByText(sheetTriggerLabel)?.sendAccessibilityEvent(android.view.accessibility.AccessibilityEvent.TYPE_VIEW_FOCUSED)
        announce(closedTool + " controls closed.")
    }
    private fun findButtonByText(value:String):Button? { fun walk(v:View):Button? { if(v is Button && v.text.toString().contains(value,true)) return v; if(v is ViewGroup) for(i in 0 until v.childCount) walk(v.getChildAt(i))?.let{return it}; return null };return walk(root) }
    private fun currentKeyframeClipId(): String = previewClipIds.getOrNull(currentPreviewIndex).orEmpty()

    private fun invalidateKeyframePreviewCache() {
        keyframePreviewCacheClipId = null
        keyframePreviewCacheTimelineStartMs = Long.MIN_VALUE
        keyframePreviewCacheFrameCount = -1
        keyframePreviewCacheFrames = emptyList()
        keyframePreviewCachePoints = emptyList()
    }

    private fun refreshKeyframePreviewCacheIfNeeded() {
        val clipId = currentKeyframeClipId()
        if (keyframePreviewCacheClipId == clipId &&
            keyframePreviewCacheTimelineStartMs == currentClipTimelineStartMs &&
            keyframePreviewCacheFrameCount == frames.size
        ) return
        val legacy = frames.filter { it.clipId.isBlank() }
        val scoped = if (clipId.isBlank()) emptyList() else frames
            .filter { it.clipId == clipId }
            .map { it.copy(time = currentClipTimelineStartMs + it.time) }
        val visibleFrames = (legacy + scoped).sortedBy { it.time }
        keyframePreviewCacheClipId = clipId
        keyframePreviewCacheTimelineStartMs = currentClipTimelineStartMs
        keyframePreviewCacheFrameCount = frames.size
        keyframePreviewCacheFrames = visibleFrames
        keyframePreviewCachePoints = visibleFrames.map { frame ->
            KeyframeInterpolator.Point(frame.time, frame.zoom, frame.x, frame.y, frame.rotation, frame.opacity, frame.easing)
        }
    }

    private fun framesForCurrentClip(): List<Frame> {
        refreshKeyframePreviewCacheIfNeeded()
        return keyframePreviewCacheFrames
    }

    private fun runAutoKeyframe() {
        if (currentPreviewIndex !in previewMediaUris.indices) {
            announce("Select a clip before running Auto Keyframe.")
            return
        }
        if (autoKeyframeThread != null) {
            announce("Auto Keyframe is already running.")
            return
        }
        if (!hasMemoryHeadroom("Auto Keyframe")) return
        if (!HeavyProcessingPolicy.mayStartAnotherOperation(
                autoReframeThread != null || autoKeyframeThread != null,
                activeDenoiseTransformer != null, activeTransformer != null,
                activeAutoMotion, activeAutoTransitions, audioNormalizationInProgress,
                backgroundRemovalInProgress
            )) {
            announce("Another media processing operation is already running.")
            return
        }
        val clipIndex = currentPreviewIndex
        val uri = previewMediaUris[clipIndex]
        val clipId = currentKeyframeClipId()
        if (clipId.isBlank()) {
            announce("The selected clip identity is unavailable. Reopen the project and try again.")
            return
        }
        val timelineDuration = clipDurationMs(clipIndex).coerceAtLeast(1L)
        val sourceDuration = mediaDurationMs(uri)
        val trim = clipTrimFor(clipIndex, sourceDuration)
        val sourceSpan = (trim.endMs - trim.startMs).toLong().coerceAtLeast(1L)
        val base = transformAt(playhead, clipId)
        pausePreviewForHeavyProcessing()
        val dialog = ProgressDialog(this).apply {
            setTitle("Auto Keyframe")
            setMessage("Analyzing selected clip...")
            setProgressStyle(ProgressDialog.STYLE_HORIZONTAL)
            max = 100
            progress = 0
            setCancelable(true)
            setCanceledOnTouchOutside(false)
            setOnCancelListener { autoKeyframeThread?.interrupt() }
            show()
        }
        autoKeyframeThread = Thread {
            var failure: Throwable? = null
            var plan: AutoKeyframePlanner.Plan? = null
            try {
                val samples = AutoKeyframeAnalyzer.analyze(
                    this, uri, selfieSegmenter, trim.startMs.toLong(), trim.endMs.toLong()
                ) { value ->
                    runOnUiThread {
                        if (dialog.isShowing) {
                            dialog.progress = value
                            dialog.setMessage("Analyzing selected clip · $value%")
                        }
                    }
                }
                check(!Thread.currentThread().isInterrupted) { "Auto Keyframe analysis cancelled." }
                val mappedSamples = samples.map { sample ->
                    sample.copy(timeMs = (sample.timeMs.toDouble() * timelineDuration / sourceSpan)
                        .toLong().coerceIn(0L, timelineDuration))
                }
                plan = AutoKeyframePlanner.create(
                    timelineDuration,
                    mappedSamples,
                    AutoKeyframePlanner.BaseTransform(base.zoom, base.x, base.y, base.rotation, base.opacity)
                )
                if (plan!!.frames.isEmpty()) error("No usable visual samples were found.")
            } catch (error: Throwable) {
                failure = error
            }
            runOnUiThread {
                autoKeyframeThread = null
                if (dialog.isShowing) dialog.dismiss()
                if (isFinishing || isDestroyed) return@runOnUiThread
                val error = failure
                if (error != null) {
                    if (error is InterruptedException || error is java.util.concurrent.CancellationException) {
                        announce("Auto Keyframe analysis cancelled. Existing keyframes were not changed.")
                    } else {
                        AlertDialog.Builder(this).setTitle("Auto Keyframe failed")
                            .setMessage(error.message ?: "Clip analysis could not finish.")
                            .setPositiveButton("OK", null).show()
                        announce("Auto Keyframe could not finish.")
                    }
                    return@runOnUiThread
                }
                if (previewClipIds.getOrNull(clipIndex) != clipId) {
                    announce("Selected clip changed. Auto Keyframe results were discarded.")
                    return@runOnUiThread
                }
                val result = plan ?: return@runOnUiThread
                saveSnapshot()
                frames.removeAll { ClipKeyframeScope.isAutoFrameForClip(it.clipId, it.origin, clipId) }
                var added = 0
                result.frames.forEach { generated ->
                    val clipLocalTime = generated.timeMs
                    if (ClipKeyframeScope.shouldAddGeneratedFrame(
                        frames.map { ClipKeyframeScope.Entry(it.time, it.clipId, it.origin) },
                        clipLocalTime,
                        clipId
                    )) {
                        frames.add(Frame(
                            clipLocalTime, generated.zoom, generated.x, generated.y,
                            generated.rotation, generated.opacity, "Ease In", clipId, "auto"
                        ))
                        added++
                    }
                }
                frames.sortBy { it.time }
                invalidateKeyframePreviewCache()
                saveDraft()
                val properties = result.properties.joinToString { it.name.lowercase().replaceFirstChar(Char::uppercase) }
                announce("Auto Keyframe applied to selected clip. Properties: $properties. Added $added keyframes. Manual keyframes preserved.")
                refreshSheet()
            }
        }.apply { name = "AutoKeyframeAnalysis"; start() }
    }

    private fun toggleFrame(){
        saveSnapshot()
        val clipId = currentKeyframeClipId()
        val localTime = (playhead - currentClipTimelineStartMs).coerceAtLeast(0L)
        val index=frames.indexOfFirst{it.time==localTime && it.clipId==clipId}
        if(index>=0) frames.removeAt(index) else frames.add(Frame(localTime,scale,xPos,yPos,rotation,opacity,selectedEasing,clipId,"manual"))
        frames.sortBy{it.time};invalidateKeyframePreviewCache();saveDraft();announce(if(index>=0)"Keyframe removed" else "Keyframe added");refreshSheet()
    }
    private fun seekFrame(direction:Int){
        val scopedFrames = framesForCurrentClip()
        val f=if(direction<0) scopedFrames.filter{it.time<playhead}.maxByOrNull{it.time} else scopedFrames.filter{it.time>playhead}.minByOrNull{it.time}
        if(f==null){announce("No more keyframes");return}
        playhead=f.time;scale=f.zoom;xPos=f.x;yPos=f.y;rotation=f.rotation;opacity=f.opacity;seekVideoPreview(playhead);audioPlayer?.let { runCatching { it.seekTo((playhead-trimStartMs).coerceAtLeast(0).toInt()) } };voicePlayer?.let { runCatching { it.seekTo((playhead-trimStartMs).coerceAtLeast(0).toInt()) } };timeLabel?.text=clock(playhead);saveDraft();applyTransform();applyFadeEffect();refreshSheet()
    }
    private fun setEasing(e:String){
        saveSnapshot()
        selectedEasing=e
        val localTime = (playhead - currentClipTimelineStartMs).coerceAtLeast(0L)
        val i=frames.indexOfFirst{it.time==localTime && it.clipId==currentKeyframeClipId()}
        if(i>=0) frames[i]=frames[i].copy(easing=e)
        invalidateKeyframePreviewCache()
        saveDraft();announce("$e interpolation selected")
    }
    private fun move(delta:Long){
        val lower = currentClipTimelineStartMs
        val upper = lower + clipDurationMs(currentPreviewIndex).coerceAtLeast(1L)
        playhead = (playhead + delta).coerceIn(lower, upper)
        if (toolSettings.optBoolean("pro.magnetic_snap", false)) {
            val snapPoints = (frames.map { it.time } + splitMarkers +
                (if(currentPreviewIndex in previewMediaUris.indices)clipSplits[clipStateKey(currentPreviewIndex)].orEmpty() else emptyList()))
            val nearest = snapPoints.minByOrNull { kotlin.math.abs(it - playhead) }
            if (nearest != null && kotlin.math.abs(nearest - playhead) <= 120L) playhead = nearest.coerceIn(lower, upper)
        }
        if ((exoPlayerView != null || videoView != null) && imagePreviewView == null) {
            val sourceOffset = TransitionSpeedTimeline.sourceOffsetMsForOutputMs(
                currentPreviewSourceStartMs,
                currentPreviewSourceEndMs,
                playbackSpeed,
                toolSettings.optString("speed.speed_curve", "None"),
                (playhead - lower).coerceAtLeast(0L)
            )
            seekVideoPreview(currentPreviewSourceStartMs + sourceOffset)
            applyExoPreviewSpeed(currentPreviewSourceStartMs + sourceOffset)
        } else if (imagePreviewView != null) {
            imagePreviewBaseTime = playhead
            imagePreviewStartedAt = android.os.SystemClock.elapsedRealtime()
        }
        seekAudioPlayersToPlayhead()
        timelineScrubber?.progress = playhead.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        timeLabel?.text=clock(playhead);applyInterpolatedTransform();applyFadeEffect();saveDraft();announce("Playhead "+clock(playhead))
    }
    private fun seekToProjectTime(requestedTimeMs: Long, finalize: Boolean = true) {
        if (previewMediaUris.isEmpty()) return
        pendingTimelineSeekMs = -1L
        previewPlaying = false
        playbackHandler.removeCallbacks(playbackTicker)
        pauseVideoPreview()
        audioPlayer?.pause()
        voicePlayer?.pause()
        splitPreviewAudioPlayer?.pause()
        playButton?.text = "▶"
        playButton?.contentDescription = "Play preview"
        val timelineStarts = previewClipTimelineStarts()
        val total = previewProjectDurationMs().coerceAtLeast(1L)
        val target = requestedTimeMs.coerceIn(0L, (total - 1L).coerceAtLeast(0L))
        val targetIndex = timelineStarts.indices.lastOrNull { index ->
            timelineStarts[index] <= target
        } ?: 0
        val offset = timelineStarts.getOrElse(targetIndex) { 0L }
        val localTimeline = (target - offset).coerceIn(0L, (clipDurationMs(targetIndex) - 1L).coerceAtLeast(0L))
        val clipChanged = targetIndex != currentPreviewIndex
        currentPreviewIndex = targetIndex
        currentClipTimelineStartMs = offset
        playhead = target
        val trim = clipTrimFor(targetIndex)
        trimStartMs = trim.startMs
        trimEndMs = trim.endMs
        val targetIsVideo = (resolvedMediaMimeType(previewMediaUris[targetIndex]) ?: "").startsWith("video/")
        val sourceOffset = if (targetIsVideo) {
            TransitionSpeedTimeline.sourceOffsetMsForOutputMs(
                trim.startMs.toLong(),
                trim.endMs.toLong(),
                playbackSpeed,
                toolSettings.optString("speed.speed_curve", "None"),
                localTimeline
            )
        } else (localTimeline * playbackSpeed.coerceIn(0.2f, 8f)).toLong()
        val sourcePosition = (trim.startMs.toLong() + sourceOffset)
            .coerceIn(trim.startMs.toLong(), (trim.endMs - 1).coerceAtLeast(trim.startMs).toLong())
        if (clipChanged) {
            pendingPreviewSeekMs = sourcePosition
            videoPlayer = null
            displayPreviewMedia(targetIndex, false)
        } else if (targetIsVideo) {
            currentPreviewSourceStartMs = trim.startMs.toLong()
            currentPreviewSourceEndMs = trim.endMs.toLong()
            if (exoPlayer?.playbackState != Player.STATE_READY) {
                // ExoPlayer may still be preparing. Keep the requested seek for its READY callback.
                pendingPreviewSeekMs = sourcePosition
                runCatching { seekVideoPreview(sourcePosition) }
            } else {
                pendingPreviewSeekMs = null
                runCatching { seekVideoPreview(sourcePosition) }
            }
        } else if (imagePreviewView != null) {
            pendingPreviewSeekMs = null
            imagePreviewBaseTime = playhead
            imagePreviewStartedAt = android.os.SystemClock.elapsedRealtime()
        }
        seekAudioPlayersToPlayhead()
        timeLabel?.text = clock(playhead)
        timelineScrubber?.progress = playhead.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        applyInterpolatedTransform()
        applyFadeEffect()
        if (finalize) {
            saveDraft()
            announce("Playhead " + clock(playhead))
        }
        // Refresh transforms after Android has presented the newly-seeked video frame.
        playbackHandler.postDelayed({
            if (!previewPlaying && currentPreviewIndex == targetIndex) {
                applyInterpolatedTransform()
                applyFadeEffect()
            }
        }, 140L)
    }

    private fun seekAudioPlayersToPlayhead() {
        fun seek(player: MediaPlayer?, startOffset: Long) {
            if (player == null) return
            runCatching {
                val position = IndependentAudioTimelinePolicy.positionAt(
                    playhead.coerceAtLeast(0L),
                    startOffset.coerceAtLeast(0L),
                    player.duration.coerceAtLeast(0).toLong(),
                    player.isLooping
                )
                if (position.active || player.duration <= 0) {
                    player.seekTo(position.sourcePositionMs.coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
                }
            }
        }
        seek(audioPlayer, audioStartMs)
        seek(voicePlayer, voiceStartMs)
        val splitPosition = currentVideoPositionMs()
        if (splitPosition != null && splitPreviewAudioPrepared) {
            runCatching { splitPreviewAudioPlayer?.seekTo(splitPosition.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()) }
        }
    }

    private val mediaMimeTypeCache = MediaMimeTypeCache(256)

    private fun resolvedMediaMimeType(uri: Uri): String {
        val key = uri.toString()
        mediaMimeTypeCache.get(key)?.let { return it }
        return resolveMediaMimeTypeUncached(uri).also { mediaMimeTypeCache.put(key, it) }
    }

    private fun resolveMediaMimeTypeUncached(uri: Uri): String {
        val providerType = contentResolver.getType(uri).orEmpty()
        if (providerType.startsWith("video/") || providerType.startsWith("image/")) return providerType
        var mediaType = -1
        var storedMime = ""
        var displayName = ""
        runCatching {
            contentResolver.query(
                uri,
                arrayOf(MediaStore.MediaColumns.MIME_TYPE, MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.Files.FileColumns.MEDIA_TYPE),
                null, null, null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    storedMime = cursor.getString(0).orEmpty()
                    displayName = cursor.getString(1).orEmpty()
                    mediaType = cursor.getInt(2)
                }
            }
        }
        if (storedMime.startsWith("video/") || storedMime.startsWith("image/")) return storedMime
        if (mediaType == MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO) return "video/*"
        if (mediaType == MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE) return "image/*"
        val extension = displayName.substringAfterLast('.', "").lowercase()
        return when (extension) {
            "mp4" -> "video/mp4"
            "m4v" -> "video/x-m4v"
            "mov" -> "video/quicktime"
            "webm" -> "video/webm"
            "mkv" -> "video/x-matroska"
            "3gp" -> "video/3gpp"
            "avi" -> "video/x-msvideo"
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "webp" -> "image/webp"
            "gif" -> "image/gif"
            "heic" -> "image/heic"
            "heif" -> "image/heif"
            "bmp" -> "image/bmp"
            else -> providerType
        }
    }

    private fun mediaDurationMs(uri: Uri): Long {
        if ((resolvedMediaMimeType(uri) ?: "").startsWith("image/")) {
            val key = "edit.clip_duration." + uri.toString().hashCode()
            return toolSettings.optLong(key, imagePreviewDurationMs).coerceIn(1000L, 60000L)
        }
        val cacheKey = uri.toString()
        mediaDurationCache.get(cacheKey)?.let { return it }
        val duration = runCatching {
            MediaMetadataRetriever().let { retriever ->
                try {
                    retriever.setDataSource(this, uri)
                    retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 5000L
                } finally { retriever.release() }
            }
        }.getOrDefault(5000L).coerceAtLeast(1L)
        mediaDurationCache.put(cacheKey, duration)
        return duration
    }

    private fun clipTrimFor(index: Int, durationMs: Long = mediaDurationMs(previewMediaUris[index])): ClipTrim {
        val key = clipStateKey(index)
        clipTrims[key]?.let {
            val maxDuration = durationMs.coerceIn(1L, Int.MAX_VALUE.toLong()).toInt()
            val start = it.startMs.coerceIn(0, maxDuration - 1)
            val end = it.endMs.coerceIn(start + 1, maxDuration)
            return ClipTrim(start, end)
        }
        val firstVideoIndex = firstVideoClipIndex()
        if (index == firstVideoIndex) {
            val start = trimStartMs.coerceIn(0, durationMs.toInt() - 1)
            val end = trimEndMs.takeIf { it > start }?.coerceAtMost(durationMs.toInt()) ?: durationMs.toInt()
            return ClipTrim(start, end)
        }
        return ClipTrim(0, durationMs.toInt())
    }

    /** Recalculate the selected clip's timeline after its source trim range changes. */
    private fun refreshTimelineAfterTrimChange() {
        val index = currentPreviewIndex
        if (index !in previewMediaUris.indices) return
        val uri = previewMediaUris[index]
        val trim = clipTrimFor(index)
        val isVideo = (resolvedMediaMimeType(uri) ?: "").startsWith("video/")
        val oldPosition = currentVideoPositionMs()
            ?: pendingPreviewSeekMs
        val sourcePosition = if (isVideo) {
            (oldPosition ?: trim.startMs.toLong()).coerceIn(
                trim.startMs.toLong(), (trim.endMs - 1).coerceAtLeast(trim.startMs).toLong()
            )
        } else null
        currentClipTimelineStartMs = (0 until index).sumOf { clipDurationMs(it) }
        if (isVideo) {
            currentPreviewSourceStartMs = trim.startMs.toLong()
            currentPreviewSourceEndMs = trim.endMs.toLong()
            val position = sourcePosition ?: trim.startMs.toLong()
            playhead = currentClipTimelineStartMs + TransitionSpeedTimeline.outputDurationMs(
                trim.startMs.toLong(), position, playbackSpeed, toolSettings.optString("speed.speed_curve", "None")
            )
            if (oldPosition == null || oldPosition < trim.startMs || oldPosition >= trim.endMs) {
                pendingPreviewSeekMs = position
                runCatching { seekVideoPreview(position) }
                applyExoPreviewSpeed(position)
            }
        } else {
            playhead = currentClipTimelineStartMs
            imagePreviewBaseTime = playhead
            imagePreviewStartedAt = android.os.SystemClock.elapsedRealtime()
        }
        val totalDuration = previewMediaUris.indices.sumOf { clipDurationMs(it) }.coerceAtLeast(1L)
        timelineScrubber?.max = totalDuration.coerceAtMost(Int.MAX_VALUE.toLong()).toInt().coerceAtLeast(1)
        timelineScrubber?.progress = playhead.coerceIn(0L, timelineScrubber?.max?.toLong() ?: Int.MAX_VALUE.toLong()).toInt()
        timeLabel?.text = clock(playhead)
        seekAudioPlayersToPlayhead()
        saveDraft()
    }

    /**
     * Rebuilds project-time positions after a speed edit while keeping the
     * currently displayed source frame stable. Clip starts are recalculated
     * because every preceding clip may have changed duration as well.
     */
    private fun refreshTimelineAfterPlaybackSpeedChange(previousSpeed: Float) {
        if (previewMediaUris.isEmpty()) return
        val index = currentPreviewIndex.coerceIn(0, previewMediaUris.lastIndex)
        val uri = previewMediaUris[index]
        val isVideo = (resolvedMediaMimeType(uri) ?: "").startsWith("video/")
        val curve = toolSettings.optString("speed.speed_curve", "None")
        val oldClipStart = currentClipTimelineStartMs
        val oldLocalOutput = (playhead - oldClipStart).coerceAtLeast(0L)
        val trim = clipTrimFor(index)
        val sourcePosition = if (isVideo) {
            val livePosition = currentVideoPositionMs()
            livePosition?.takeIf { it >= trim.startMs && it < trim.endMs }
                ?: runCatching {
                    trim.startMs.toLong() + TransitionSpeedTimeline.sourceOffsetMsForOutputMs(
                        trim.startMs.toLong(), trim.endMs.toLong(), previousSpeed, curve, oldLocalOutput
                    )
                }.getOrDefault(trim.startMs.toLong())
        } else null

        currentClipTimelineStartMs = (0 until index).sumOf { clipDurationMs(it) }
        if (isVideo) {
            val boundedSource = (sourcePosition ?: trim.startMs.toLong())
                .coerceIn(trim.startMs.toLong(), (trim.endMs - 1).coerceAtLeast(trim.startMs).toLong())
            currentPreviewSourceStartMs = trim.startMs.toLong()
            currentPreviewSourceEndMs = trim.endMs.toLong()
            val localOutput = TransitionSpeedTimeline.outputDurationMs(
                trim.startMs.toLong(), boundedSource, playbackSpeed, curve
            )
            playhead = currentClipTimelineStartMs + localOutput
            if (previewOverlapVideoView != null || previewOverlapImageView != null) {
                pendingPreviewSeekMs = boundedSource
                displayPreviewMedia(index, previewPlaying)
            } else {
                pendingPreviewSeekMs = null
                runCatching { seekVideoPreview(boundedSource) }
                applyExoPreviewSpeed(boundedSource)
            }
        } else {
            val sourceElapsed = (oldLocalOutput.toDouble() * previousSpeed.coerceIn(0.2f, 8f)).toLong()
            val newLocalOutput = (sourceElapsed.toDouble() / playbackSpeed.coerceIn(0.2f, 8f)).toLong()
                .coerceIn(0L, clipDurationMs(index))
            playhead = currentClipTimelineStartMs + newLocalOutput
            imagePreviewBaseTime = playhead
            imagePreviewStartedAt = android.os.SystemClock.elapsedRealtime()
        }
        val totalDuration = previewMediaUris.indices.sumOf { clipDurationMs(it) }.coerceAtLeast(1L)
        timelineScrubber?.max = totalDuration.coerceAtMost(Int.MAX_VALUE.toLong()).toInt().coerceAtLeast(1)
        timelineScrubber?.progress = playhead.coerceIn(0L, timelineScrubber?.max?.toLong() ?: Int.MAX_VALUE.toLong()).toInt()
        timeLabel?.text = clock(playhead)
        seekAudioPlayersToPlayhead()
        saveDraft()
    }

    private fun previewPlaybackSpeedAt(sourcePositionMs: Long): Float {
        val curve = toolSettings.optString("speed.speed_curve", "None")
        val sourceUs = sourcePositionMs.coerceAtLeast(0L) * 1_000L
        return TransitionSpeedTimeline.speedAt(0L, sourceUs, playbackSpeed, curve)
    }

    private fun applyPreviewPlaybackSpeed(player: MediaPlayer?, sourcePositionMs: Long) {
        if (player == null) return
        val targetSpeed = previewPlaybackSpeedAt(sourcePositionMs)
        val currentSpeed = runCatching { player.playbackParams.speed }.getOrNull()
        if (currentSpeed == null || !currentSpeed.isFinite() || kotlin.math.abs(currentSpeed - targetSpeed) > 0.001f) {
            runCatching { player.playbackParams = PlaybackParams().setSpeed(targetSpeed) }
        }
    }

    private fun previewOutputElapsedMs(sourceStartMs: Long, sourcePositionMs: Long): Long {
        val boundedEnd = sourcePositionMs.coerceAtMost(currentPreviewSourceEndMs)
        if (boundedEnd <= sourceStartMs) return 0L
        return TransitionSpeedTimeline.outputDurationMs(
            sourceStartMs, boundedEnd, playbackSpeed, toolSettings.optString("speed.speed_curve", "None")
        )
    }

    private fun clipDurationMs(index: Int): Long {
        if (index !in previewMediaUris.indices) return 0L
        val uri = previewMediaUris[index]
        val duration = mediaDurationMs(uri)
        val trim = clipTrimFor(index, duration)
        val start = trim.startMs.toLong()
        val end = trim.endMs.toLong()
        val curve = toolSettings.optString("speed.speed_curve", "None")
        val cacheKey = listOf(
            clipStateKey(index),
            uri.toString(),
            start.toString(),
            end.toString(),
            playbackSpeed.toBits().toString(),
            curve
        ).joinToString("|")
        clipDurationCache.get(cacheKey)?.let { return it }
        val outputDuration = if (resolvedMediaMimeType(uri).startsWith("video/")) {
            TransitionSpeedTimeline.outputDurationMs(start, end, playbackSpeed, curve)
        } else {
            ((end - start).coerceAtLeast(1L) / playbackSpeed.coerceIn(0.2f, 8f)).toLong().coerceAtLeast(1L)
        }
        clipDurationCache.put(cacheKey, outputDuration)
        return outputDuration
    }

    /**
     * Returns clip start positions on the composed preview timeline. Applied
     * transition overlaps shorten the timeline, so raw duration sums cannot
     * be used for seeking or clip selection after Auto Transition is applied.
     */
    private fun previewClipTimelineStarts(): List<Long> {
        if (previewMediaUris.isEmpty()) return emptyList()
        val starts = ArrayList<Long>(previewMediaUris.size)
        var cursor = 0L
        for (index in previewMediaUris.indices) {
            starts.add(cursor)
            val duration = clipDurationMs(index).coerceAtLeast(1L)
            if (index < previewMediaUris.lastIndex) {
                val nextDuration = clipDurationMs(index + 1).coerceAtLeast(1L)
                val key = TransitionBoundarySettings.clipKey(index)
                val transition = toolSettings.optJSONObject("edit.auto_transitions")?.optJSONObject(key)
                val overlap = if (transition != null && !previewOverlapFallbacks.usesSequentialFallback(key)) {
                    minOf(transitionBoundaryDurationMs(key, transition), duration / 2L, nextDuration / 2L)
                } else 0L
                cursor += (duration - overlap.coerceAtLeast(0L)).coerceAtLeast(1L)
            }
        }
        return starts
    }

    private fun previewProjectDurationMs(): Long {
        if (previewMediaUris.isEmpty()) return 0L
        val starts = previewClipTimelineStarts()
        return (starts.lastOrNull() ?: 0L) + clipDurationMs(previewMediaUris.lastIndex).coerceAtLeast(1L)
    }

    private fun movePreviewClip(index: Int, direction: Int) {
        val destination = (index + direction).coerceIn(0, previewMediaUris.lastIndex)
        if (destination == index) {
            announce("Clip is already at that end of the sequence.")
            return
        }
        val selectedId = previewClipIds.getOrNull(currentPreviewIndex)
        val reordered = previewMediaUris.toMutableList()
        val moved = reordered.removeAt(index)
        reordered.add(destination, moved)
        val reorderedIds = previewClipIds.toMutableList()
        val movedId = reorderedIds.removeAt(index)
        reorderedIds.add(destination, movedId)
        previewMediaUris = reordered
        previewClipIds.clear(); previewClipIds.addAll(reorderedIds)
        savedMediaOrder = previewMediaUris.map { it.toString() }
        currentPreviewIndex = selectedId?.let { previewClipIds.indexOf(it) }?.takeIf { it >= 0 } ?: destination
        currentClipTimelineStartMs = (0 until currentPreviewIndex).sumOf { clipDurationMs(it) }
        playhead = currentClipTimelineStartMs
        val trim = clipTrimFor(currentPreviewIndex)
        trimStartMs = trim.startMs
        trimEndMs = trim.endMs
        previewPlaying = false
        playbackHandler.removeCallbacks(playbackTicker)
        pauseVideoPreview()
        splitPreviewAudioPlayer?.pause()
        displayPreviewMedia(currentPreviewIndex, false)
        saveDraft()
        render()
        announce("Clip order updated. Clip ${destination + 1} is now in the new position.")
    }

    private fun selectPreviewClip(index: Int) {
        if (index !in previewMediaUris.indices) return
        previewPlaying = false
        playbackHandler.removeCallbacks(playbackTicker)
        pauseVideoPreview()
        overlayVideoView?.pause()
        previewOverlapVideoView?.pause()
        audioPlayer?.pause()
        voicePlayer?.pause()
        splitPreviewAudioPlayer?.pause()
        currentPreviewIndex = index
        currentClipTimelineStartMs = previewClipTimelineStarts().getOrElse(index) { 0L }
        playhead = currentClipTimelineStartMs
        val selectedTrim = clipTrimFor(index)
        trimStartMs = selectedTrim.startMs
        trimEndMs = selectedTrim.endMs
        displayPreviewMedia(index, false)
        timeLabel?.text = clock(playhead)
        saveDraft()
        announce("Selected clip ${index + 1} of ${previewMediaUris.size}")
        render()
    }

    private fun attachMediaPreview(): Boolean {
        val incomingMedia = intent.getStringArrayListExtra(EXTRA_MEDIA_URIS).orEmpty()
            .map { Uri.parse(it) }
            .filter { uri ->
                val type = resolvedMediaMimeType(uri) ?: ""
                type.startsWith("video/") || type.startsWith("image/")
            }
        if (incomingMedia.isEmpty()) return false
        val remaining = incomingMedia.toMutableList()
        val ordered = mutableListOf<Uri>()
        if (savedMediaOrder.isNotEmpty()) savedMediaOrder.forEach { key ->
            val match = remaining.indexOfFirst { it.toString() == key }
            if (match >= 0) ordered.add(remaining.removeAt(match))
        }
        ordered.addAll(remaining)
        previewOverlapFallbacks.clear()
        val oldIds = previewClipIds.toList()
        val oldUris = previewMediaUris.map { it.toString() }
        previewMediaUris = ordered
        previewClipIds.clear()
        previewClipIds.addAll(ClipInstanceIdentity.restoreIds(oldUris, oldIds, previewMediaUris.map { it.toString() }))
        savedMediaOrder = previewMediaUris.map { it.toString() }
        while (previewClipIds.size < previewMediaUris.size) previewClipIds.add(ClipInstanceIdentity.newId())
        migrateLegacyClipState()
        val firstVideoIndex = firstVideoClipIndex()
        previewMediaUris.forEachIndexed { index, uri ->
            val key = clipStateKey(index)
            if (!clipTrims.containsKey(key)) {
                val duration = mediaDurationMs(uri).coerceIn(1L, Int.MAX_VALUE.toLong()).toInt()
                val isFirstVideo = index == firstVideoIndex
                val start = if (isFirstVideo) trimStartMs.coerceIn(0, duration - 1) else 0
                val end = if (isFirstVideo) trimEndMs.takeIf { it > start }?.coerceAtMost(duration) ?: duration else duration
                clipTrims[key] = ClipTrim(start, end)
            }
        }
        // Importing media must only load the first clip; playback starts only after Play is pressed.
        previewPlaying = false
        playbackHandler.removeCallbacks(playbackTicker)
        currentPreviewIndex = currentPreviewIndex.coerceIn(0, previewMediaUris.lastIndex)
        return displayPreviewMedia(currentPreviewIndex, false, false)
    }

    private fun displayPreviewMedia(index: Int, autoplay: Boolean, refreshOverlays: Boolean = true): Boolean {
        if (index !in previewMediaUris.indices) return false
        val uri = previewMediaUris[index]
        val type = resolvedMediaMimeType(uri) ?: return false
        CrashDiagnostics.updatePlaybackState("preview clip=${index + 1}/${previewMediaUris.size} playing=$autoplay")
        val loadToken = previewLoadGuard.begin()
        previewOverlapLoadGuard.begin()
        val target = canvasContainer ?: preview
        pauseVideoPreview()
        releaseVideoView(videoView)
        videoView = null
        overlayVideoView?.let { releaseVideoView(it) }
        overlayVideoView = null
        previewOverlapVideoView?.let { releaseVideoView(it) }
        previewOverlapVideoView = null
        previewOverlapPlayer = null
        previewOverlapImageView = null
        previewOverlapNextIndex = -1
        previewOverlapIsSplit = false
        previewOverlapSplitSourceMs = 0L
        previewOverlapDurationMs = 0L
        target.removeAllViews()
        transitionFlashOverlay = null
        imagePreviewView = null
        if (!SplitPreviewAudioPolicy.canReuseSourcePlayer(
                splitPreviewAudioUri, splitPreviewAudioClipIndex, uri.toString(), index
            )
        ) releaseSplitPreviewAudio()
        videoPlayer = null
        if (type.startsWith("video/")) {
            releaseClipAudioEffects()
            val player = ensureExoPreviewPlayer()
            val playerView = exoPlayerView ?: TextureView(this).apply {
                // A TextureView participates in View transforms and RenderEffect.
                // ExoPlayer renders directly into this view instead of a SurfaceView.
                contentDescription = "Video clip ${index + 1} of ${previewMediaUris.size}"
            }.also { exoPlayerView = it }
            (playerView.parent as? ViewGroup)?.removeView(playerView)
            player.setVideoTextureView(playerView)
            player.stop()
            player.clearMediaItems()
            exoPreviewListener?.let { player.removeListener(it) }
            var readyHandled = false
            val listener = object : Player.Listener {
                override fun onPlaybackStateChanged(playbackState: Int) {
                    if (!previewLoadGuard.isCurrent(loadToken) || currentPreviewIndex != index || previewMediaUris.getOrNull(index) != uri) return
                    if (playbackState == Player.STATE_READY && !readyHandled) {
                        readyHandled = true
                        val mediaDuration = player.duration.takeIf { it > 0L && it != C.TIME_UNSET }
                            ?: mediaDurationMs(uri).toLong().coerceAtLeast(1L)
                        val trim = clipTrimFor(index, mediaDuration)
                        val deferredSeek = pendingPreviewSeekMs
                        pendingPreviewSeekMs = null
                        val seekPosition = (deferredSeek ?: trim.startMs.toLong()).coerceIn(
                            trim.startMs.toLong(), (trim.endMs - 1).coerceAtLeast(trim.startMs).toLong()
                        )
                        currentPreviewSourceStartMs = pendingPreviewSourceStartMs ?: trim.startMs.toLong()
                        pendingPreviewSourceStartMs = null
                        currentPreviewSourceEndMs = trim.endMs.toLong()
                        player.seekTo(seekPosition)
                        applyExoPreviewSpeed(seekPosition)
                        val hasContinuousSplitAudio = hasSplitEmbeddedAudio(uri, index)
                        player.volume = if (SplitPreviewAudioPolicy.muteVideoPlayer(hasContinuousSplitAudio, audioMuted)) 0f else 1f
                        if (hasContinuousSplitAudio) {
                            ensureSplitPreviewAudio(uri, seekPosition)
                        } else {
                            if (splitPreviewAudioPlayer != null) releaseSplitPreviewAudio()
                            applyClipAudioEffects(player.audioSessionId)
                        }
                        applyAudioEnvelope()
                        if (previewPlaying) {
                            player.play()
                            startPreviewAudio()
                        } else {
                            player.pause()
                            playButton?.text = "▶"
                            playButton?.contentDescription = "Play preview"
                        }
                    } else if (playbackState == Player.STATE_ENDED) {
                        if (previewLoadGuard.isCurrent(loadToken) && currentPreviewIndex == index) advancePreviewMedia()
                    }
                }

                override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                    CrashDiagnostics.recordNonFatal(this@EditorActivity, "Media3 editor preview", error)
                    if (!previewLoadGuard.isCurrent(loadToken) || currentPreviewIndex != index) return
                    previewPlaying = false
                    playbackHandler.removeCallbacks(playbackTicker)
                    playButton?.text = "▶"
                    playButton?.contentDescription = "Play preview"
                    announce("Video preview could not be decoded. " + (error.errorCodeName ?: "Playback error"))
                }
            }
            exoPreviewListener = listener
            player.addListener(listener)
            player.repeatMode = Player.REPEAT_MODE_OFF
            player.setMediaItem(MediaItem.fromUri(uri))
            playerView.contentDescription = "Video clip ${index + 1} of ${previewMediaUris.size}"
            target.addView(playerView, FrameLayout.LayoutParams(-1, -1, Gravity.CENTER))
            configureMediaGestureTarget(playerView)
            player.prepare()
        } else if (type.startsWith("image/")) {
            releaseExoPreviewPlayer()
            releaseClipAudioEffects()
            val bitmap = runCatching { decodeBitmapBounded(uri, 1280) }.getOrNull() ?: return false
            imagePreviewView = ImageView(this).apply {
                setImageBitmap(bitmap)
                scaleType = ImageView.ScaleType.FIT_CENTER
                contentDescription = "Image clip ${index + 1} of ${previewMediaUris.size}"
            }
            target.addView(imagePreviewView, FrameLayout.LayoutParams(-1, -1))
            configureMediaGestureTarget(imagePreviewView!!)
            currentPreviewSourceStartMs = 0L
            currentPreviewSourceEndMs = mediaDurationMs(uri).toLong()
            pendingPreviewSeekMs = null
            pendingPreviewSourceStartMs = null
            imagePreviewBaseTime = playhead
            imagePreviewStartedAt = android.os.SystemClock.elapsedRealtime()
        } else return false
        if (refreshOverlays) {
            addPreviewOverlays()
            applyAspectRatio()
            applyTransform()
            applyInterpolatedTransform()
        }
        if (autoplay && previewPlaying) playbackHandler.post(playbackTicker)
        return true
    }

    /**
     * Starts the next clip before the current one ends, then crossfades both
     * preview surfaces using the same per-boundary transition settings as export.
     * SurfaceView alpha composition is reliable on Android 14+; older devices keep
     * the safe hard-cut preview rather than showing a broken partial overlay.
     */
    private fun updatePreviewOverlap(sourcePositionMs: Long, clipElapsedMs: Long) {
        if (!TransitionPreviewPlatformPolicy.supportsOverlapPreview(Build.VERSION.SDK_INT) || currentPreviewIndex !in previewMediaUris.indices) return
        if (previewOverlapNextIndex >= 0 && (previewOverlapVideoView != null || previewOverlapImageView != null)) {
            val transitionDuration = previewOverlapDurationMs.coerceAtLeast(1L)
            val progress = if (previewOverlapIsSplit) {
                val speedCurve = toolSettings.optString("speed.speed_curve", "None")
                val overlap = TransitionPreviewPlanner.plan(
                    currentPreviewSourceStartMs,
                    previewOverlapSplitSourceMs,
                    currentPreviewSourceEndMs,
                    playbackSpeed,
                    previewOverlapDurationMs,
                    speedCurve
                )
                val sourceSpanMs = overlap?.sourceSpanMs
                    ?: (previewOverlapDurationMs * playbackSpeed.coerceIn(0.2f, 8f)).toLong().coerceAtLeast(1L)
                val transitionStartSourceMs = previewOverlapSplitSourceMs - sourceSpanMs
                ((sourcePositionMs - transitionStartSourceMs).toFloat() / sourceSpanMs).coerceIn(0f, 1f)
            } else {
                val transitionStartElapsed = (clipDurationMs(currentPreviewIndex) - transitionDuration).coerceAtLeast(0L)
                ((clipElapsedMs - transitionStartElapsed).toFloat() / transitionDuration).coerceIn(0f, 1f)
            }
            val incoming: View = previewOverlapVideoView ?: previewOverlapImageView ?: return
            val outgoing: View? = exoPlayerView ?: videoView ?: imagePreviewView
            val definition = TransitionCatalog.find(previewOverlapName) ?: TransitionCatalog.legacy("Fade")!!
            val presentation = TransitionCatalog.evaluate(definition, progress)
            incoming.alpha = presentation.alpha
            incoming.scaleX = presentation.scaleX
            incoming.scaleY = presentation.scaleY
            val surface = (canvasContainer ?: preview)
            incoming.translationX = presentation.anchorX * surface.width.coerceAtLeast(1)
            incoming.translationY = presentation.anchorY * surface.height.coerceAtLeast(1)
            outgoing?.alpha = 1f
            if (definition.familyId == "flash") {
                val flash = transitionFlashOverlay ?: View(this).apply {
                    setBackgroundColor(Color.WHITE)
                    alpha = 0f
                    isClickable = false
                    contentDescription = "Transition flash overlay"
                }.also {
                    transitionFlashOverlay = it
                    surface.addView(it, FrameLayout.LayoutParams(-1, -1))
                }
                flash.bringToFront()
                flash.alpha = (1f - kotlin.math.abs(progress - 0.5f) * 2f).coerceIn(0f, 1f) * 0.9f
            } else {
                transitionFlashOverlay?.alpha = 0f
            }
            if (progress >= 1f) promotePreviewOverlap(previewOverlapNextIndex)
            return
        }
        if (previewOverlapVideoView != null || previewOverlapImageView != null || previewOverlapNextIndex >= 0) return
        val currentUri = previewMediaUris[currentPreviewIndex]
        val currentRaw = currentUri.toString()
        val nextSplit = if ((resolvedMediaMimeType(currentUri) ?: "").startsWith("video/")) {
            clipSplits[clipStateKey(currentPreviewIndex)].orEmpty().filter {
                it.toLong() > sourcePositionMs && it.toLong() < currentPreviewSourceEndMs
            }.minOrNull()
        } else null
        if (nextSplit != null) {
            val splitSourceMs = nextSplit.toLong()
            val splitBoundaryKey = segmentTransitionKey(currentPreviewIndex, splitSourceMs)
            if (previewOverlapFallbacks.usesSequentialFallback(splitBoundaryKey)) return
            val transition = toolSettings.optJSONObject("edit.auto_transitions")
                ?.optJSONObject(segmentTransitionKey(currentPreviewIndex, splitSourceMs))
            val requested = transitionBoundaryDurationMs(segmentTransitionKey(currentPreviewIndex, splitSourceMs), transition)
            val overlap = TransitionPreviewPlanner.plan(
                currentPreviewSourceStartMs,
                splitSourceMs,
                currentPreviewSourceEndMs,
                playbackSpeed,
                requested,
                toolSettings.optString("speed.speed_curve", "None")
            )
            if (overlap != null && sourcePositionMs >= overlap.transitionStartSourceMs) {
                startPreviewSplitOverlap(currentUri, splitSourceMs, overlap.durationMs, transition?.optString("name", "Fade") ?: "Fade")
            }
            return
        }
        if (currentPreviewIndex >= previewMediaUris.lastIndex) return
        val next = currentPreviewIndex + 1
        val clipBoundaryKey = TransitionBoundarySettings.clipKey(currentPreviewIndex)
        if (previewOverlapFallbacks.usesSequentialFallback(clipBoundaryKey)) return
        val transition = toolSettings.optJSONObject("edit.auto_transitions")?.optJSONObject(clipBoundaryKey)
        val duration = transitionBoundaryDurationMs(clipBoundaryKey, transition)
        val currentDuration = clipDurationMs(currentPreviewIndex)
        val nextDuration = clipDurationMs(next)
        val overlap = minOf(duration, currentDuration / 2L, nextDuration / 2L)
        if (overlap < 1L || clipElapsedMs < currentDuration - overlap) return
        val nextUri = previewMediaUris[next]
        val nextType = resolvedMediaMimeType(nextUri) ?: return
        if (!nextType.startsWith("video/") && !nextType.startsWith("image/")) return
        val target = canvasContainer ?: preview
        if (nextType.startsWith("image/")) {
            previewOverlapLoadGuard.begin()
            val bitmap = runCatching { decodeBitmapBounded(nextUri, 1280) }.getOrNull() ?: run {
                previewOverlapFallbacks.markSequentialFallback(clipBoundaryKey)
                return
            }
            val incomingImage = ImageView(this).apply {
                alpha = 0f
                setImageBitmap(bitmap)
                scaleType = ImageView.ScaleType.FIT_CENTER
                contentDescription = "Incoming image transition preview for clip ${next + 1}"
            }
            previewOverlapNextIndex = next
            previewOverlapDurationMs = overlap
            previewOverlapName = AutoTransitionSuggestion.normalize(transition?.optString("name", "Fade") ?: "Fade")
            previewOverlapImageView = incomingImage
            target.addView(incomingImage, 1, FrameLayout.LayoutParams(-1, -1))
            return
        }
        val overlapLoadToken = previewOverlapLoadGuard.begin()
        val sourceIndex = currentPreviewIndex
        val incoming = VideoView(this).apply {
            alpha = 0f
            setOnPreparedListener { player ->
                if (!previewOverlapLoadGuard.isCurrent(overlapLoadToken) || currentPreviewIndex != sourceIndex || previewOverlapVideoView !== this) return@setOnPreparedListener
                previewOverlapPlayer = player
                player.isLooping = false
                player.setVolume(0f, 0f)
                val trim = clipTrimFor(next, player.duration.toLong())
                seekTo(trim.startMs)
                applyPreviewPlaybackSpeed(player, trim.startMs.toLong())
                if (previewPlayerLifecycle.isPlaybackAllowed() && previewPlaying) start() else pause()
            }
            setOnCompletionListener {
                if (!previewOverlapLoadGuard.isCurrent(overlapLoadToken) || currentPreviewIndex != sourceIndex || previewOverlapVideoView !== this) return@setOnCompletionListener
                if (previewOverlapNextIndex == next) promotePreviewOverlap(next)
                else if (currentPreviewIndex == next && videoView === this) advancePreviewMedia()
            }
            setOnErrorListener { _, _, _ ->
                if (!previewOverlapLoadGuard.isCurrent(overlapLoadToken) || currentPreviewIndex != sourceIndex || previewOverlapVideoView !== this) return@setOnErrorListener true
                previewOverlapFallbacks.markSequentialFallback(clipBoundaryKey)
                releasePreviewOverlapResources()
                exoPlayerView?.alpha = 1f
        videoView?.alpha = 1f
                true
            }
            contentDescription = "Incoming transition preview for clip ${next + 1}"
        }
        previewOverlapNextIndex = next
        previewOverlapDurationMs = overlap
        previewOverlapName = AutoTransitionSuggestion.normalize(transition?.optString("name", "Fade") ?: "Fade")
        previewOverlapStartElapsedMs = android.os.SystemClock.elapsedRealtime()
        configureTransitionOverlaySurface(incoming)
        previewOverlapVideoView = incoming
        target.addView(incoming, 1, FrameLayout.LayoutParams(-1, -1, Gravity.CENTER))
        incoming.setVideoURI(nextUri)
        if (sourcePositionMs < 0L) previewOverlapStartElapsedMs = 0L
    }

    /** Places the incoming transition surface above the outgoing preview surface. */
    private fun configureTransitionOverlaySurface(view: VideoView) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        fun configure(child: View) {
            if (child is SurfaceView) {
                child.setZOrderMediaOverlay(true)
            } else if (child is ViewGroup) {
                for (index in 0 until child.childCount) configure(child.getChildAt(index))
            }
        }
        configure(view)
    }

    private fun startPreviewSplitOverlap(uri: Uri, splitSourceMs: Long, overlapMs: Long, transitionName: String) {
        val target = canvasContainer ?: preview
        val overlapLoadToken = previewOverlapLoadGuard.begin()
        val sourceIndex = currentPreviewIndex
        val incoming = VideoView(this).apply {
            alpha = 0f
            setOnPreparedListener { player ->
                if (!previewOverlapLoadGuard.isCurrent(overlapLoadToken) || currentPreviewIndex != sourceIndex || previewOverlapVideoView !== this) return@setOnPreparedListener
                previewOverlapPlayer = player
                player.isLooping = false
                player.setVolume(0f, 0f)
                seekTo(splitSourceMs.toInt().coerceIn(0, (player.duration - 1).coerceAtLeast(0)))
                applyPreviewPlaybackSpeed(player, splitSourceMs)
                if (previewPlayerLifecycle.isPlaybackAllowed() && previewPlaying) start() else pause()
            }
            setOnCompletionListener {
                if (!previewOverlapLoadGuard.isCurrent(overlapLoadToken) || currentPreviewIndex != sourceIndex || previewOverlapVideoView !== this) return@setOnCompletionListener
                if (videoView === this) advancePreviewMedia()
            }
            setOnErrorListener { _, _, _ ->
                if (!previewOverlapLoadGuard.isCurrent(overlapLoadToken) || currentPreviewIndex != sourceIndex || previewOverlapVideoView !== this) return@setOnErrorListener true
                previewOverlapFallbacks.markSequentialFallback(segmentTransitionKey(sourceIndex, splitSourceMs))
                releasePreviewOverlapResources()
                videoView?.alpha = 1f
                true
            }
            contentDescription = "Incoming split transition preview at split point"
        }
        previewOverlapNextIndex = currentPreviewIndex
        previewOverlapIsSplit = true
        previewOverlapSplitSourceMs = splitSourceMs
        previewOverlapDurationMs = overlapMs
        previewOverlapName = AutoTransitionSuggestion.normalize(transitionName)
        configureTransitionOverlaySurface(incoming)
        previewOverlapVideoView = incoming
        target.addView(incoming, 1, FrameLayout.LayoutParams(-1, -1, Gravity.CENTER))
        incoming.setVideoURI(uri)
    }

    private fun promotePreviewOverlap(next: Int) {
        if (next !in previewMediaUris.indices || previewOverlapNextIndex != next) return
        previewOverlapLoadGuard.begin()
        val wasSplit = previewOverlapIsSplit
        val overlapDuration = previewOverlapDurationMs.coerceAtLeast(0L)
        if (wasSplit) {
            val oldSourceStart = currentPreviewSourceStartMs
            val speed = playbackSpeed.coerceIn(0.2f, 8f)
            val splitPlan = TransitionPreviewPlanner.plan(
                oldSourceStart, previewOverlapSplitSourceMs, currentPreviewSourceEndMs,
                speed, previewOverlapDurationMs, toolSettings.optString("speed.speed_curve", "None")
            )
            val sourceSpanMs = splitPlan?.sourceSpanMs
                ?: (previewOverlapDurationMs * speed).toLong().coerceAtLeast(1L)
            val transitionStartSourceMs = (previewOverlapSplitSourceMs - sourceSpanMs).coerceAtLeast(oldSourceStart)
            val splitTimelineStart = currentClipTimelineStartMs + TransitionSpeedTimeline.outputDurationMs(
                oldSourceStart, previewOverlapSplitSourceMs, speed, toolSettings.optString("speed.speed_curve", "None")
            )
            currentClipTimelineStartMs = (splitTimelineStart - overlapDuration).coerceAtLeast(0L)
            pendingPreviewSourceStartMs = transitionStartSourceMs
            pendingPreviewSeekMs = previewOverlapSplitSourceMs
            currentPreviewSourceStartMs = transitionStartSourceMs
            currentPreviewSourceEndMs = clipTrimFor(currentPreviewIndex).endMs.toLong()
            playhead = currentClipTimelineStartMs + overlapDuration
        } else {
            currentPreviewIndex = next
            val previousDuration = clipDurationMs(next - 1)
            currentClipTimelineStartMs += (previousDuration - overlapDuration).coerceAtLeast(0L)
            val trim = clipTrimFor(next)
            val sourceOffset = TransitionSpeedTimeline.sourceOffsetMsForOutputMs(
                trim.startMs.toLong(), trim.endMs.toLong(), playbackSpeed,
                toolSettings.optString("speed.speed_curve", "None"), overlapDuration
            )
            pendingPreviewSourceStartMs = trim.startMs.toLong()
            pendingPreviewSeekMs = (trim.startMs.toLong() + sourceOffset)
                .coerceIn(trim.startMs.toLong(), (trim.endMs - 1).coerceAtLeast(trim.startMs).toLong())
            currentPreviewSourceStartMs = trim.startMs.toLong()
            currentPreviewSourceEndMs = trim.endMs.toLong()
            playhead = currentClipTimelineStartMs + overlapDuration
        }
        releasePreviewOverlapResources()
        if (flashOverlay != null) flashOverlay?.alpha = 0f
        displayPreviewMedia(currentPreviewIndex, previewPlaying)
        timeLabel?.text = clock(playhead)
        timelineScrubber?.progress = playhead.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        seekAudioPlayersToPlayhead()
    }

    private fun advancePreviewMedia() {
        if (!previewPlayerLifecycle.isPlaybackAllowed() || !previewPlaying) return
        playbackHandler.removeCallbacks(playbackTicker)
        val next = currentPreviewIndex + 1
        if (next >= previewMediaUris.size) {
            previewPlaying = false
            pauseVideoPreview()
            overlayVideoView?.pause()
            previewOverlapVideoView?.pause()
            audioPlayer?.pause()
            voicePlayer?.pause()
            splitPreviewAudioPlayer?.pause()
            playButton?.text = "▶"
            playButton?.contentDescription = "Play preview"
            playhead = (currentClipTimelineStartMs + clipDurationMs(currentPreviewIndex)).coerceAtLeast(0L)
            timeLabel?.text = clock(playhead)
            timelineScrubber?.progress = playhead.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
            announce("Preview finished. Press Play to replay from the beginning.")
            return
        }
        if ((previewOverlapVideoView != null || previewOverlapImageView != null) && previewOverlapNextIndex == next) {
            promotePreviewOverlap(next)
            return
        }
        val completedDuration = clipDurationMs(currentPreviewIndex)
        currentClipTimelineStartMs += completedDuration
        playhead = currentClipTimelineStartMs
        currentPreviewIndex = next
        displayPreviewMedia(currentPreviewIndex, true)
    }

    private fun startPreviewAudio() {
        if (!previewPlayerLifecycle.isPlaybackAllowed()) return
        seekAudioPlayersToPlayhead()
        splitPreviewAudioPlayer?.let { player ->
            runCatching {
                val gain = if (audioMuted) 0f else (toolSettings.optInt("audio.clip_volume", 100) / 100f * audioNormalizationGain(splitPreviewAudioUri)).coerceIn(0f, 1f)
                player.setVolume(gain, gain)
                if (splitPreviewAudioPrepared && isVideoPreviewPlaying() && !player.isPlaying) player.start()
            }
        }
        audioPlayer?.let { player ->
            val gain = if (audioMuted) 0f else (audioVolume * audioNormalizationGain(audioUri)).coerceIn(0f, 1f)
            runCatching { player.setVolume(gain, gain) }
            syncAudioPlayer(player, audioStartMs, false)
        }
        voicePlayer?.let { player ->
            val gain = if (audioMuted) 0f else (voiceVolume * audioNormalizationGain(voiceUri)).coerceIn(0f, 1f)
            runCatching { player.setVolume(gain, gain) }
            syncAudioPlayer(player, voiceStartMs, true)
        }
    }

    private fun togglePlayback() {
        if (previewMediaUris.isEmpty()) {
            announce("No playable media was found in this project.")
            return
        }
        if (previewPlaying) {
            previewPlaying = false
            pauseVideoPreview()
            overlayVideoView?.pause()
            previewOverlapVideoView?.pause()
            audioPlayer?.pause()
            voicePlayer?.pause()
            splitPreviewAudioPlayer?.pause()
            playbackHandler.removeCallbacks(playbackTicker)
        } else {
            val totalDuration = previewMediaUris.indices.sumOf { clipDurationMs(it) }
            // Transition overlaps shorten the composed timeline. At the final clip,
            // compare against its actual timeline end instead of the raw sum of clips.
            val currentClipEnd = currentClipTimelineStartMs +
                clipDurationMs(currentPreviewIndex).coerceAtLeast(0L)
            val reachedFinalClipEnd = currentPreviewIndex == previewMediaUris.lastIndex &&
                playhead >= currentClipEnd
            val replayFromStart = totalDuration > 0L &&
                (playhead >= totalDuration || reachedFinalClipEnd)
            if (replayFromStart) {
                currentPreviewIndex = 0
                currentClipTimelineStartMs = 0L
                playhead = 0L
                timeLabel?.text = clock(0L)
                timelineScrubber?.progress = 0
                applyInterpolatedTransform()
                applyFadeEffect()
            }
            previewPlaying = true
            if (replayFromStart) {
                displayPreviewMedia(0, true)
            } else {
                overlayVideoView?.start()
                previewOverlapVideoView?.start()
                if (imagePreviewView != null) {
                    imagePreviewBaseTime = playhead
                    imagePreviewStartedAt = android.os.SystemClock.elapsedRealtime()
                    startPreviewAudio()
                } else if (!isVideoPreviewPlaying()) {
                    if (exoPlayer?.currentMediaItem != null || videoView != null) {
                        startVideoPreview()
                        startPreviewAudio()
                    } else {
                        displayPreviewMedia(currentPreviewIndex, true)
                    }
                }
            }
            playbackHandler.post(playbackTicker)
        }
        playButton?.text = if (previewPlaying) "Ⅱ" else "▶"
        playButton?.contentDescription = if (previewPlaying) "Pause preview" else "Play preview"
        announce(if (previewPlaying) "Preview playing" else "Preview paused")
    }

    private fun transformAt(
        timeMs: Long,
        clipId: String? = currentKeyframeClipId(),
        clipTimelineOffsetMs: Long = currentClipTimelineStartMs
    ): Frame {
        val legacyFrames = frames.filter { it.clipId.isBlank() }
        val scopedFrames = if (clipId.isNullOrBlank()) emptyList() else frames
            .filter { it.clipId == clipId }
            .map { it.copy(time = clipTimelineOffsetMs + it.time) }
        val applicableFrames = legacyFrames + scopedFrames
        val fallback = Frame(timeMs, scale, xPos, yPos, rotation, opacity, selectedEasing, clipId.orEmpty())
        val interpolated = KeyframeInterpolator.at(
            applicableFrames.map { frame ->
                KeyframeInterpolator.Point(
                    frame.time, frame.zoom, frame.x, frame.y, frame.rotation, frame.opacity, frame.easing
                )
            },
            timeMs
        ) ?: return fallback
        return Frame(
            interpolated.timeMs, interpolated.zoom, interpolated.x, interpolated.y,
            interpolated.rotation, interpolated.opacity, interpolated.easing, clipId.orEmpty()
        )
    }

    private fun applyFadeEffect() {
        if (!::preview.isInitialized) return
        val target = canvasContainer ?: preview
        if (fxPreset == "Flash") {
            target.alpha = opacity / 100f
            flashOverlay?.alpha = if (((playhead / 250L) % 8L) == 0L) 0.38f else 0f
            return
        }
        flashOverlay?.alpha = 0f
        if (fxPreset != "Fade" || trimEndMs <= trimStartMs) {
            target.alpha = opacity / 100f
            return
        }
        val fadeMs = 500f
        val fromStart = ((playhead - trimStartMs) / fadeMs).coerceIn(0f, 1f)
        val toEnd = ((trimEndMs - playhead) / fadeMs).coerceIn(0f, 1f)
        target.alpha = (opacity / 100f) * minOf(fromStart, toEnd)
    }

    private fun applyInterpolatedTransform() {
        refreshKeyframePreviewCacheIfNeeded()
        val interpolated = KeyframeInterpolator.atSorted(
            keyframePreviewCachePoints,
            playhead
        ) ?: run {
            applyTransform()
            return
        }
        scale = interpolated.zoom
        xPos = interpolated.x
        yPos = interpolated.y
        rotation = interpolated.rotation
        opacity = interpolated.opacity
        applyTransform()
    }

    private fun currentAutoMotionTransform(): AutoMotionProfile.Transform {
        val mediaIndex = currentPreviewIndex
        val motionMap = toolSettings.optJSONObject("edit.auto_motion_segments")
            ?: return AutoMotionProfile.Transform(1f, 0f, 0f, 0f)
        val uri = previewMediaUris.getOrNull(mediaIndex)
            ?: return AutoMotionProfile.Transform(1f, 0f, 0f, 0f)
        val isVideo = resolvedMediaMimeType(uri).startsWith("video/")
        val sourceTime = if (isVideo) {
            currentVideoPositionMs() ?: currentPreviewSourceStartMs
        } else {
            (playhead - currentClipTimelineStartMs).coerceAtLeast(0L)
        }
        val candidates = motionMap.keys().asSequence().mapNotNull { key ->
            if (!key.startsWith("segment:$mediaIndex:")) return@mapNotNull null
            val start = key.substringAfterLast(':').toLongOrNull() ?: return@mapNotNull null
            val value = motionMap.optJSONObject(key) ?: return@mapNotNull null
            Triple(start, value.optLong("clipDurationMs", Long.MAX_VALUE).coerceAtLeast(1L), value)
        }.toList()
        val previewMotionRanges = candidates.map { (sceneStart, sceneDuration, _) ->
            AutoMotionProfile.SceneRange(sceneStart, sceneStart + sceneDuration)
        }
        val selectedPreviewRange = AutoMotionProfile.sceneRangeAt(previewMotionRanges, sourceTime)
        val selected = selectedPreviewRange?.let { selectedRange ->
            candidates.firstOrNull { it.first == selectedRange.startMs }
        } ?: candidates.filter { it.first <= sourceTime }.maxByOrNull { it.first }
            ?: return AutoMotionProfile.Transform(1f, 0f, 0f, 0f)
        val progress = AutoMotionProfile.progressAtSourceTime(sourceTime, selected.first, selected.second)
        val style = selected.third.optString("style", "Static")
        val intensity = selected.third.optDouble("intensity", 0.55).toFloat().coerceIn(0f, 1f)
        return AutoMotionProfile.evaluate(style, progress, intensity)
    }

    private fun applyTransform() {
        val target: View = imagePreviewView ?: exoPlayerView ?: videoView ?: return
        val motion = currentAutoMotionTransform()
        val transform = toolSettings.optString("edit.transform", "None")
        val reframeScale = if (toolSettings.optBoolean("edit.center_reframe", false)) 1.12f else 1f
        val autoReframe = toolSettings.optBoolean("ratio.auto_reframe_all", false)
        val track = if (autoReframe) readAutoReframeTrack(previewMediaUris.getOrNull(currentPreviewIndex)?.toString().orEmpty()) else null
        val sourceTime = currentVideoPositionMs() ?: currentPreviewSourceStartMs
        val subject = track?.second?.let { AutoReframeTracker.at(it, sourceTime) }
        val parts = aspectRatio.split(":")
        val targetRatio = if (parts.size == 2) (parts[0].toFloatOrNull() ?: 9f) / (parts[1].toFloatOrNull() ?: 16f) else 9f / 16f
        val crop = if (autoReframe && track != null) AutoReframeTracker.cropForSubject(subject, track.first, targetRatio) else null
        if (autoReframe) {
            val fillScale = crop?.scale ?: 1f
            val viewWidth = target.width.coerceAtLeast(1).toFloat()
            val viewHeight = target.height.coerceAtLeast(1).toFloat()
            val viewScale = (if (imagePreviewView != null) 1f else fillScale) * motion.scale
            target.scaleX = viewScale * (if (transform == "Flip H" || transform == "Mirror") -1f else 1f)
            target.scaleY = viewScale * (if (transform == "Flip V") -1f else 1f)
            target.translationX = dp(xPos).toFloat() + ((crop?.translateX ?: 0f) + motion.x) * viewWidth / 2f
            target.translationY = dp(yPos).toFloat() + ((crop?.translateY ?: 0f) + motion.y) * viewHeight / 2f
        } else {
            target.scaleX = scale / 100f * reframeScale * motion.scale * (if (transform == "Flip H" || transform == "Mirror") -1f else 1f)
            target.scaleY = scale / 100f * reframeScale * motion.scale * (if (transform == "Flip V") -1f else 1f)
            target.translationX = dp(xPos).toFloat() + motion.x * target.width.coerceAtLeast(1) / 2f
            target.translationY = dp(yPos).toFloat() + motion.y * target.height.coerceAtLeast(1) / 2f
        }
        target.rotation = rotation.toFloat() + motion.rotation
        target.alpha = opacity / 100f
        imagePreviewView?.scaleType = when {
            autoReframe && subject != null -> ImageView.ScaleType.CENTER_CROP
            autoReframe -> ImageView.ScaleType.FIT_CENTER
            toolSettings.optString("edit.crop", "Fit") == "Fill" -> ImageView.ScaleType.CENTER_CROP
            toolSettings.optString("edit.crop", "Fit") == "Center" -> ImageView.ScaleType.CENTER
            else -> ImageView.ScaleType.FIT_CENTER
        }
    }
    private fun autoReframeTrackKey(raw: String) = "ratio.auto_reframe.track." + raw.hashCode()

    private fun readAutoReframeTrack(raw: String): Pair<Float, List<AutoReframeTracker.Point>>? {
        if (raw.isBlank()) return null
        val data = toolSettings.optJSONObject(autoReframeTrackKey(raw)) ?: return null
        val sourceRatio = data.optDouble("sourceRatio", 0.0).toFloat()
        if (!sourceRatio.isFinite() || sourceRatio <= 0f) return null
        val array = data.optJSONArray("points") ?: JSONArray()
        val points = (0 until array.length()).mapNotNull { index ->
            val point = array.optJSONObject(index) ?: return@mapNotNull null
            AutoReframeTracker.Point(point.optLong("timeMs", 0L), point.optDouble("x", 0.5).toFloat().coerceIn(0f, 1f), point.optDouble("y", 0.5).toFloat().coerceIn(0f, 1f))
        }.sortedBy { it.timeMs }
        return sourceRatio to points
    }

    private fun runAutoReframe() {
        if (previewMediaUris.size > 100) {
            AlertDialog.Builder(this)
                .setTitle("Auto Reframe clip limit")
                .setMessage("Auto Reframe supports up to 100 clips in one run. Reduce the selection and try again.")
                .setPositiveButton("OK", null)
                .show()
            announce("Auto Reframe supports up to 100 clips per run.")
            return
        }
        if (!hasMemoryHeadroom("Auto Reframe")) return
        if (!HeavyProcessingPolicy.mayStartAnotherOperation(
                autoReframeThread != null || autoKeyframeThread != null, activeDenoiseTransformer != null, activeTransformer != null,
                activeAutoMotion, activeAutoTransitions, audioNormalizationInProgress, backgroundRemovalInProgress
            )) {
            announce("Another media processing operation is already running.")
            return
        }
        if (previewMediaUris.isEmpty()) { announce("Import clips before running Auto Reframe."); return }
        pausePreviewForHeavyProcessing()
        val clips = previewMediaUris.toList()
        val dialog = ProgressDialog(this).apply {
            setTitle("Auto Reframe · Subject Tracking")
            setMessage("Preparing person detection...")
            setProgressStyle(ProgressDialog.STYLE_HORIZONTAL)
            max = 100
            progress = 0
            setCancelable(true)
            setCanceledOnTouchOutside(false)
            setOnCancelListener { autoReframeThread?.interrupt() }
            show()
        }
        autoReframeDialog = dialog
        autoReframeThread = Thread {
            val results = mutableListOf<Pair<String, AutoReframeAnalyzer.Result>>()
            var failure: Throwable? = null
            try {
                clips.forEachIndexed { index, uri ->
                    check(!Thread.currentThread().isInterrupted) { "Auto Reframe cancelled." }
                    val duration = mediaDurationMs(uri)
                    val trim = clipTrimFor(index, duration)
                    val analysis = AutoReframeAnalyzer.analyze(this, uri, selfieSegmenter, trim.startMs.toLong(), trim.endMs.toLong()) { local ->
                        val overall = ((index * 100 + local) / clips.size).coerceIn(0, 100)
                        runOnUiThread {
                            if (dialog.isShowing) {
                                dialog.progress = overall
                                dialog.setMessage("Analyzing clip ${index + 1} of ${clips.size} · $overall%")
                            }
                        }
                    }
                    results.add(uri.toString() to analysis)
                }
            } catch (error: Throwable) { failure = error }
            runOnUiThread {
                autoReframeThread = null
                dialog.dismiss()
                autoReframeDialog = null
                if (isFinishing || isDestroyed) return@runOnUiThread
                if (failure != null) {
                    val error = failure!!
                    if (error is InterruptedException || error is java.util.concurrent.CancellationException) announce("Auto Reframe analysis cancelled.")
                    else {
                        AlertDialog.Builder(this).setTitle("Auto Reframe failed").setMessage(error.message ?: "Person detection could not finish.").setPositiveButton("OK", null).show()
                        announce("Auto Reframe could not finish.")
                    }
                    return@runOnUiThread
                }
                saveSnapshot()
                results.forEach { (raw, analysis) ->
                    val points = JSONArray()
                    analysis.points.forEach { point -> points.put(JSONObject().put("timeMs", point.timeMs).put("x", point.x).put("y", point.y)) }
                    toolSettings.put(autoReframeTrackKey(raw), JSONObject().put("sourceRatio", analysis.sourceRatio).put("detectedSubject", analysis.detectedSubject).put("points", points))
                }
                toolSettings.put("ratio.auto_reframe_all", true)
                toolSettings.put("edit.center_reframe", false)
                scale = 100; xPos = 0; yPos = 0; rotation = 0; frames.clear(); invalidateKeyframePreviewCache()
                applyTransform()
                saveDraft()
                val detected = results.count { it.second.detectedSubject }
                announce("Auto Reframe completed. People detected in $detected of ${results.size} clips.")
                openTool("Ratio")
            }
        }.also { it.name = "VCS-Auto-Reframe"; it.start() }
    }

    private fun createHistorySnapshot(name:String) {
        val history=toolSettings.optJSONArray("pro.history") ?: JSONArray()
        val snapshot=projectJson()
        snapshot.optJSONObject("toolSettings")?.remove("pro.history")
        history.put(JSONObject().put("name",name.take(64)).put("createdAt",System.currentTimeMillis()).put("project",snapshot))
        while(history.length()>12) history.remove(0)
        saveSnapshot()
        toolSettings.put("pro.history",history)
        saveDraft()
        announce("Project snapshot saved: "+name)
    }
    private fun restoreHistorySnapshot(index:Int) {
        val history=toolSettings.optJSONArray("pro.history") ?: return
        val item=history.optJSONObject(index) ?: return
        val snapshot=item.optJSONObject("project") ?: return
        val retainedHistory=JSONArray(history.toString())
        saveSnapshot()
        restoreProjectJson(JSONObject(snapshot.toString()))
        toolSettings.put("pro.history",retainedHistory)
        saveDraft()
        render()
        announce("Restored project snapshot: "+item.optString("name","Snapshot"))
    }
    private fun runProjectHealthCheck():String {
        val lines=mutableListOf<String>()
        var readable=0
        var missing=0
        previewMediaUris.forEachIndexed { index, uri ->
            val ok=runCatching { contentResolver.openFileDescriptor(uri,"r")?.use { true } ?: false }.getOrDefault(false)
            if(ok) readable++ else missing++
            lines.add("Media ${index+1}: "+if(ok)"Accessible" else "Missing or permission denied")
        }
        val storageManager = getSystemService(android.os.storage.StorageManager::class.java)
        val freeBytes = runCatching { storageManager.getAllocatableBytes(storageManager.getUuidForPath(filesDir)) }.getOrDefault(filesDir.usableSpace)
        val freeMb=freeBytes/(1024L*1024L)
        val hasAvc=runCatching {
            android.media.MediaCodecList(android.media.MediaCodecList.ALL_CODECS).codecInfos.any { info ->
                info.isEncoder && info.supportedTypes.any { it.equals("video/avc",true) }
            }
        }.getOrDefault(false)
        lines.add(0,"Media files: $readable accessible, $missing unavailable")
        lines.add("App storage free: $freeMb MB")
        lines.add("H.264 encoder: "+if(hasAvc)"Available" else "Not detected")
        lines.add("Project clips: ${previewMediaUris.size}")
        lines.add("Export readiness: "+if(previewMediaUris.isNotEmpty() && missing==0 && freeMb>=256 && hasAvc)"Basic checks passed" else "Review the issues above before export")
        return lines.joinToString("\n")
    }

    private fun state()=State(previewMediaUris.map { it.toString() }, previewClipIds.toList(), currentPreviewIndex, scale,xPos,yPos,rotation,opacity,playhead,selectedEasing,frames.toList(),trimStartMs,trimEndMs,playbackSpeed,audioVolume,audioMuted,audioUri,overlayUri,textOverlay,textSizeSp,aspectRatio,filterPreset,fxPreset,brightness,contrast,saturation,splitMarkers.toList(),voiceUri,exportResolution,voiceVolume,clipTrims.toMap(),clipSplits.mapValues { it.value.toList() },toolSettings.toString(),audioStartMs,voiceStartMs)
    private fun updateHistoryButtons(){
        undoButton?.apply { isEnabled=undo.isNotEmpty(); alpha=if(isEnabled)1f else 0.38f; contentDescription=if(isEnabled)"Undo last edit" else "Undo unavailable. No edits to undo" }
        redoButton?.apply { isEnabled=redo.isNotEmpty(); alpha=if(isEnabled)1f else 0.38f; contentDescription=if(isEnabled)"Redo edit" else "Redo unavailable. No edits to redo" }
    }
    private fun saveSnapshot(){undo.addLast(state());if(undo.size>40)undo.removeFirst();redo.clear();updateHistoryButtons()}
    private fun restore(s:State){previewMediaUris=s.mediaUris.map { Uri.parse(it) };previewClipIds.clear();previewClipIds.addAll(ClipInstanceIdentity.restoreIds(s.mediaUris,s.clipIds,s.mediaUris));savedMediaOrder=previewMediaUris.map{it.toString()};currentPreviewIndex=s.selectedClipIndex.coerceIn(0,(previewMediaUris.size-1).coerceAtLeast(0));scale=s.zoom;xPos=s.x;yPos=s.y;rotation=s.rotation;opacity=s.opacity;playhead=s.time;selectedEasing=s.easing;frames.clear();frames.addAll(s.frames);invalidateKeyframePreviewCache();trimStartMs=s.trimStart;trimEndMs=s.trimEnd;playbackSpeed=s.speed;audioVolume=s.volume;audioMuted=s.muted;audioUri=s.audio;voiceUri=s.voice;audioStartMs=s.audioStartMs;voiceStartMs=s.voiceStartMs;exportResolution=s.resolution;voiceVolume=s.voiceVol;audioUri?.let { prepareAudioTrack(Uri.parse(it), false) } ?: run { audioPlayer?.release();audioPlayer=null };voiceUri?.let { prepareAudioTrack(Uri.parse(it), true) } ?: run { voicePlayer?.release();voicePlayer=null };overlayUri=s.overlay;textOverlay=s.text;textSizeSp=s.textSize;aspectRatio=s.ratio;filterPreset=s.filter;fxPreset=s.fx;brightness=s.brightness;contrast=s.contrast;saturation=s.saturation;splitMarkers.clear();splitMarkers.addAll(s.splits);clipTrims.clear();clipTrims.putAll(s.clipTrims);clipSplits.clear();s.clipSplits.forEach { (key, value) -> clipSplits[key] = value.toMutableList() };toolSettings.keys().asSequence().toList().forEach { toolSettings.remove(it) };runCatching { val restored=JSONObject(s.settingsJson);restored.keys().forEach { key -> toolSettings.put(key,restored.get(key)) } };if(previewMediaUris.isNotEmpty()){currentClipTimelineStartMs=(0 until currentPreviewIndex).sumOf{clipDurationMs(it)};displayPreviewMedia(currentPreviewIndex,false)};saveDraft();render()}
    private fun undoEdit(){if(undo.isNotEmpty()){redo.addLast(state());restore(undo.removeLast())};updateHistoryButtons()}
    private fun redoEdit(){if(redo.isNotEmpty()){undo.addLast(state());restore(redo.removeLast())};updateHistoryButtons()}
    private fun projectJson():JSONObject{
        val trims=JSONObject().apply{clipTrims.forEach{(key,value)->put(key,JSONObject().put("startMs",value.startMs).put("endMs",value.endMs))}}
        val splits=JSONObject().apply{clipSplits.forEach{(key,value)->put(key,JSONArray(value))}}
        val keyframes=JSONArray().apply{frames.forEach{put(JSONObject().put("timeMs",it.time).put("zoom",it.zoom).put("x",it.x).put("y",it.y).put("rotation",it.rotation) .put("opacity",it.opacity).put("easing",it.easing).put("clipId",it.clipId).put("origin",it.origin))}}
        return JSONObject().put("schemaVersion",3).put("playheadMs",playhead).put("selectedClipIndex",currentPreviewIndex).put("mediaOrder",JSONArray(previewMediaUris.map{it.toString()})).put("clipInstanceIds",JSONArray(previewClipIds)).put("keyframes",keyframes).put("trimStartMs",trimStartMs).put("trimEndMs",trimEndMs).put("scale",scale).put("x",xPos).put("y",yPos).put("rotation",rotation).put("opacity",opacity).put("selectedEasing",selectedEasing).put("splitMarkers",JSONArray(splitMarkers)).put("clipTrims",trims).put("clipSplits",splits).put("audio",JSONObject().put("musicUri",audioUri).put("voiceUri",voiceUri).put("musicVolume",audioVolume).put("voiceVolume",voiceVolume).put("musicStartMs",audioStartMs).put("voiceStartMs",voiceStartMs).put("muted",audioMuted)).put("overlayUri",overlayUri).put("text",JSONObject().put("content",textOverlay).put("sizeSp",textSizeSp).put("captions",toolSettings.optJSONArray("text.captions")?:JSONArray()).put("srt",toolSettings.optString("text.srt",""))).put("filter",filterPreset).put("fx",fxPreset).put("adjust",JSONObject().put("brightness",brightness).put("contrast",contrast).put("saturation",saturation)).put("ratio",aspectRatio).put("speed",playbackSpeed).put("exportResolution",exportResolution).put("toolSettings",JSONObject(toolSettings.toString()))
    }
    private fun saveDraft(){
        val a=JSONArray()
        frames.forEach{a.put(JSONObject().put("timeMs",it.time).put("scale",it.zoom).put("posX",it.x).put("posY",it.y).put("rotation",it.rotation).put("opacity",it.opacity).put("easing",it.easing).put("clipId",it.clipId).put("origin",it.origin))}
        draftPreferences().edit().putString("keyframes",a.toString()).putLong("playhead",playhead).putInt("scale",scale).putInt("x",xPos).putInt("y",yPos).putInt("rotation",rotation).putInt("opacity",opacity).putString("selectedEasing",selectedEasing).putInt("trimStartMs",trimStartMs).putInt("trimEndMs",trimEndMs).putFloat("playbackSpeed",playbackSpeed).putFloat("audioVolume",audioVolume).putBoolean("audioMuted",audioMuted).putString("audioUri",audioUri).putString("voiceUri",voiceUri).putString("exportResolution",exportResolution).putFloat("voiceVolume",voiceVolume).putLong("audioStartMs",audioStartMs).putLong("voiceStartMs",voiceStartMs).putString("overlayUri",overlayUri).putString("textOverlay",textOverlay).putInt("textSizeSp",textSizeSp).putString("aspectRatio",aspectRatio).putString("filterPreset",filterPreset).putString("fxPreset",fxPreset).putInt("brightness",brightness).putInt("contrast",contrast).putInt("saturation",saturation) .putString("splitMarkers",JSONArray(splitMarkers).toString()).putString("clipTrims",JSONObject().apply { clipTrims.forEach { (key, trim) -> put(key, JSONObject().put("start", trim.startMs).put("end", trim.endMs)) } }.toString()).putString("mediaOrder",JSONArray(previewMediaUris.map { it.toString() }).toString()).putString("clipInstanceIds",JSONArray(previewClipIds).toString()).putString("clipSplits",JSONObject().apply { clipSplits.forEach { (key, points) -> put(key, JSONArray(points)) } }.toString()).putString("toolSettings",toolSettings.toString()).putString("projectJson",projectJson().toString()).apply()
        val projectId = intent.getStringExtra(EXTRA_PROJECT_ID)
        if (!projectId.isNullOrBlank()) runCatching {
            ProjectStore(File(filesDir, "projects.json")).updateEditorState(projectId, projectJson().toString())
        }
    }
    private fun draftPreferences() = getSharedPreferences("vcs_editor_draft_"+(intent.getStringExtra(EXTRA_PROJECT_ID) ?: "unsaved"), MODE_PRIVATE)
    private fun loadDraft(){
        val p=draftPreferences()
        val projectId = intent.getStringExtra(EXTRA_PROJECT_ID)
        if (!projectId.isNullOrBlank()) {
            val stored = runCatching { ProjectStore(File(filesDir, "projects.json")).get(projectId)?.editorStateJson }.getOrNull()
            if (!stored.isNullOrBlank()) p.edit().putString("projectJson", stored).apply()
        }
        playhead=p.getLong("playhead",0);scale=p.getInt("scale",100);xPos=p.getInt("x",0);yPos=p.getInt("y",0);rotation=p.getInt("rotation",0);opacity=p.getInt("opacity",100);selectedEasing=p.getString("selectedEasing","Linear") ?: "Linear"
        trimStartMs=p.getInt("trimStartMs",0);trimEndMs=p.getInt("trimEndMs",0);playbackSpeed=p.getFloat("playbackSpeed",1f);audioVolume=p.getFloat("audioVolume",1f);audioMuted=p.getBoolean("audioMuted",false);audioUri=p.getString("audioUri",null);voiceUri=p.getString("voiceUri",null);exportResolution=p.getString("exportResolution","1080p") ?: "1080p";voiceVolume=p.getFloat("voiceVolume",1f);overlayUri=p.getString("overlayUri",null);textOverlay=p.getString("textOverlay","") ?: "";textSizeSp=p.getInt("textSizeSp",22);aspectRatio=p.getString("aspectRatio","9:16") ?: "9:16";filterPreset=p.getString("filterPreset","Original") ?: "Original";fxPreset=p.getString("fxPreset","None") ?: "None";brightness=p.getInt("brightness",0);contrast=p.getInt("contrast",100);saturation=p.getInt("saturation",100)
        runCatching { val a=JSONArray(p.getString("splitMarkers","[]")); for(i in 0 until a.length()) splitMarkers.add(a.getLong(i)) }
        runCatching { val o=JSONObject(p.getString("clipTrims","{}")); val keys=o.keys(); while(keys.hasNext()){val key=keys.next();val item=o.getJSONObject(key);clipTrims[key]=ClipTrim(item.optInt("start",0),item.optInt("end",0))} }
        runCatching { val a=JSONArray(p.getString("mediaOrder","[]")); savedMediaOrder=(0 until a.length()).map { a.getString(it) } };runCatching { val a=JSONArray(p.getString("clipInstanceIds","[]"));previewClipIds.clear();for(i in 0 until a.length())previewClipIds.add(a.getString(i)) }
        runCatching { val o=JSONObject(p.getString("clipSplits","{}")); val keys=o.keys(); while(keys.hasNext()){val key=keys.next();val a=o.getJSONArray(key);clipSplits[key]=MutableList(a.length()){a.getLong(it)}} };runCatching { val o=JSONObject(p.getString("toolSettings","{}"));o.keys().forEach { key -> toolSettings.put(key,o.get(key)) } }
        runCatching { restoreProjectJson(JSONObject(p.getString("projectJson","{}"))) }
        audioUri?.let { prepareAudioTrack(Uri.parse(it), false) }
        voiceUri?.let { prepareAudioTrack(Uri.parse(it), true) }
        if (frames.isEmpty()) runCatching{val a=JSONArray(p.getString("keyframes","[]"));for(i in 0 until a.length()){val o=a.getJSONObject(i);frames.add(Frame(o.getLong("timeMs"),o.getInt("scale"),o.getInt("posX"),o.getInt("posY"),o.getInt("rotation"),o.getInt("opacity"),o.optString("easing","Linear"),o.optString("clipId",""),o.optString("origin","manual")))};invalidateKeyframePreviewCache()}
    }
    private fun restoreProjectJson(project: JSONObject) {
        if (project.optInt("schemaVersion", 0) == 0) return
        playhead = project.optLong("playheadMs", playhead)
        scale = project.optInt("scale", scale); xPos = project.optInt("x", xPos); yPos = project.optInt("y", yPos)
        rotation = project.optInt("rotation", rotation); opacity = project.optInt("opacity", opacity)
        selectedEasing = project.optString("selectedEasing", selectedEasing)
        trimStartMs = project.optInt("trimStartMs", trimStartMs); trimEndMs = project.optInt("trimEndMs", trimEndMs)
        currentPreviewIndex = project.optInt("selectedClipIndex", currentPreviewIndex).coerceAtLeast(0)
        project.optJSONArray("mediaOrder")?.let { order ->
            val uris = (0 until order.length()).mapNotNull { runCatching { Uri.parse(order.getString(it)) }.getOrNull() }
            if (uris.isNotEmpty()) { previewMediaUris = uris; savedMediaOrder = uris.map { it.toString() }; val storedIds=project.optJSONArray("clipInstanceIds")?.let { ids -> (0 until ids.length()).map { ids.optString(it) } }.orEmpty();previewClipIds.clear();previewClipIds.addAll(ClipInstanceIdentity.restoreIds(uris.map { it.toString() },storedIds,uris.map { it.toString() }));currentPreviewIndex = currentPreviewIndex.coerceAtMost(uris.lastIndex) }
        }
        splitMarkers.clear()
        project.optJSONArray("splitMarkers")?.let { a -> for (i in 0 until a.length()) splitMarkers.add(a.optLong(i)) }
        frames.clear()
        project.optJSONArray("keyframes")?.let { a -> for (i in 0 until a.length()) { val o=a.getJSONObject(i); frames.add(Frame(o.optLong("timeMs"),o.optInt("zoom",o.optInt("scale",100)),o.optInt("x"),o.optInt("y"),o.optInt("rotation"),o.optInt("opacity",100),o.optString("easing","Linear"),o.optString("clipId",""),o.optString("origin","manual"))) } }
        invalidateKeyframePreviewCache()
        clipTrims.clear()
        project.optJSONObject("clipTrims")?.let { o -> val keys=o.keys(); while(keys.hasNext()){val key=keys.next();val v=o.getJSONObject(key);clipTrims[key]=ClipTrim(v.optInt("startMs",v.optInt("start")),v.optInt("endMs",v.optInt("end")))} }
        clipSplits.clear()
        project.optJSONObject("clipSplits")?.let { o -> val keys=o.keys(); while(keys.hasNext()){val key=keys.next();val a=o.getJSONArray(key);clipSplits[key]=MutableList(a.length()){a.optLong(it)}} }
        project.optJSONObject("audio")?.let { a ->
            audioUri = a.optString("musicUri", "").takeIf { it.isNotBlank() && it != "null" }
            voiceUri = a.optString("voiceUri", "").takeIf { it.isNotBlank() && it != "null" }
            audioVolume = a.optDouble("musicVolume", audioVolume.toDouble()).toFloat()
            voiceVolume = a.optDouble("voiceVolume", voiceVolume.toDouble()).toFloat()
            audioStartMs = a.optLong("musicStartMs", audioStartMs)
            voiceStartMs = a.optLong("voiceStartMs", voiceStartMs)
            audioMuted = a.optBoolean("muted", audioMuted)
        }
        overlayUri = project.optString("overlayUri", "").takeIf { it.isNotBlank() && it != "null" }
        project.optJSONObject("text")?.let { t ->
            textOverlay = t.optString("content", textOverlay)
            textSizeSp = t.optInt("sizeSp", textSizeSp)
            t.optJSONArray("captions")?.let { toolSettings.put("text.captions", it) }
            if (t.has("srt")) toolSettings.put("text.srt", t.optString("srt"))
        }
        filterPreset = project.optString("filter", filterPreset)
        fxPreset = project.optString("fx", fxPreset)
        project.optJSONObject("adjust")?.let { a -> brightness=a.optInt("brightness",brightness);contrast=a.optInt("contrast",contrast);saturation=a.optInt("saturation",saturation) }
        aspectRatio = project.optString("ratio", aspectRatio)
        playbackSpeed = project.optDouble("speed", playbackSpeed.toDouble()).toFloat()
        exportResolution = project.optString("exportResolution", exportResolution)
        project.optJSONObject("toolSettings")?.let { saved ->
            val existingKeys = mutableListOf<String>()
            val existingIterator = toolSettings.keys()
            while (existingIterator.hasNext()) existingKeys.add(existingIterator.next())
            existingKeys.forEach { key -> toolSettings.remove(key) }
            val savedIterator = saved.keys()
            while (savedIterator.hasNext()) { val key = savedIterator.next(); toolSettings.put(key, saved.get(key)) }
        }
    }

    private fun appThemeTextColor(original: Int): Int =
        if (getSharedPreferences("vcs_settings", MODE_PRIVATE).getString("theme.mode", "Dark") == "Light") {
            when (original) { Color.WHITE -> Color.BLACK; Color.LTGRAY -> 0xff555555.toInt(); else -> original }
        } else original

    private fun decodeBitmapBounded(uri: Uri, maxEdge: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val options = BitmapFactory.Options().apply {
            inSampleSize = BitmapDecodeSizing.inSampleSize(bounds.outWidth, bounds.outHeight, maxEdge.coerceAtLeast(1))
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
    }

    private fun appThemeDrawable(): android.graphics.drawable.Drawable {
        val prefs = getSharedPreferences("vcs_settings", MODE_PRIVATE)
        val slot = prefs.getInt("theme.active_slot", -1)
        val raw = if (prefs.getString("theme.mode", "Dark") == "Custom" && slot in 0..4) prefs.getString("theme.slot.$slot", null) else null
        val bitmap = raw?.let { value -> runCatching { decodeBitmapBounded(Uri.parse(value), 1024) }.getOrNull() }
        return if (bitmap != null) android.graphics.drawable.BitmapDrawable(resources, bitmap).also { it.alpha = 150 } else android.graphics.drawable.ColorDrawable(bg)
    }

    private fun button(text:String,desc:String,click:()->Unit)=Button(this).apply{
        this.text=text;contentDescription=desc;isAllCaps=false;textSize=11f;minHeight=dp(48);minWidth=dp(48);setTextColor(appThemeTextColor(Color.WHITE));background=shape(tile)
        setOnClickListener{if(getSharedPreferences("vcs_settings",MODE_PRIVATE).getBoolean("accessibility.haptics",true))performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);click()}
    }
    private fun label(text:String,size:Int,color:Int)=TextView(this).apply{this.text=text;textSize=size.toFloat();setTextColor(appThemeTextColor(color));contentDescription=text}
    private fun shape(color:Int)=GradientDrawable().apply{setColor(color);cornerRadius=dp(7).toFloat()}
    private fun lp(w:Int,h:Int)=LinearLayout.LayoutParams(w,h)
    private fun dp(v:Int)=(v*resources.displayMetrics.density).toInt()
    private fun clock(ms:Long)=String.format(java.util.Locale.US,"%02d:%02d.%03d",ms/60000,(ms/1000)%60,ms%1000)
    private fun announce(s:String){if(getSharedPreferences("vcs_settings",MODE_PRIVATE).getBoolean("accessibility.announcements",true))root.announceForAccessibility(s)}
    override fun onResume() {
        super.onResume()
        previewPlayerLifecycle.onResume()
    }

    override fun onPause() {
        if (isVoiceRecording) stopVoiceRecording(false)
        previewPlayerLifecycle.onPause()
        saveDraft()
        super.onPause()
    }

    override fun onStop() {
        previewPlayerLifecycle.onStop()
        super.onStop()
    }
    override fun onDestroy() {
        editorAsyncGuard.begin()
        backgroundRemovalGuard.begin()
        previewLoadGuard.begin()
        previewOverlapLoadGuard.begin()
        autoReframeThread?.interrupt()
        autoReframeThread = null
        autoKeyframeThread?.interrupt()
        autoKeyframeThread = null
        autoReframeDialog?.setOnCancelListener(null)
        autoReframeDialog?.dismiss()
        autoReframeDialog = null
        autoTransitionsDialog?.dismiss()
        autoTransitionsDialog = null
        autoMotionDialog?.dismiss()
        autoMotionDialog = null
        activeAutoTransitions = false
        activeAutoMotion = false
        backgroundRemovalInProgress = false
        pendingExportAfterBackgroundRemoval = false
        if (isVoiceRecording) stopVoiceRecording(false)
        activeDenoiseCancellationGuard?.cancel()
        runCatching { activeDenoiseTransformer?.cancel() }
        activeDenoiseTransformer = null
        activeDenoiseOutput?.delete()
        activeDenoiseOutput = null
        activeDenoiseCancellationGuard = null
        denoiseProgressHandler.removeCallbacksAndMessages(null)
        denoiseDialog?.dismiss()
        denoiseDialog = null
        normalizationDialog?.dismiss()
        normalizationDialog = null
        exportDialog?.dismiss()
        exportDialog = null
        previewPlayerLifecycle.onDestroy()
        runCatching { voiceRecorder?.release() }
        voiceRecorder = null
        speechRecognizer?.destroy()
        speechRecognizer = null
        recordingHandler.removeCallbacksAndMessages(null)
        playbackHandler.removeCallbacksAndMessages(null)
        exportProgressHandler.removeCallbacksAndMessages(null)
        shakeAnimator?.cancel()
        animationPreviewAnimator?.cancel()
        animationPreviewAnimator = null
        if (selfieSegmenterLazy.isInitialized()) runCatching { selfieSegmenter.close() }
        backgroundRemovedBitmap?.recycle()
        backgroundRemovedBitmap = null
        super.onDestroy()
    }
    override fun onBackPressed(){if(sheet!=null)closeSheet()else{saveDraft();super.onBackPressed()}}
}