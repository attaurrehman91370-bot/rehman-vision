package com.personal.aivideostudio

import android.app.Activity
import android.animation.ObjectAnimator
import kotlin.random.Random
import android.Manifest
import android.content.pm.PackageManager
import android.media.MediaRecorder
import android.media.audiofx.NoiseSuppressor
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
import com.personal.aivideostudio.data.ProjectStore
import com.personal.aivideostudio.data.DraftDatabase
import android.graphics.Matrix
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Typeface
import android.content.ContentValues
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import androidx.media3.common.C
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.audio.SpeedProvider
import androidx.media3.common.audio.ChannelMixingAudioProcessor
import androidx.media3.common.audio.ChannelMixingMatrix
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.AlphaScale
import androidx.media3.effect.Contrast
import androidx.media3.effect.GaussianBlur
import androidx.media3.effect.GaussianBlurWithFrameOverlaid
import androidx.media3.effect.FrameDropEffect
import androidx.media3.effect.HslAdjustment
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.OverlaySettings
import androidx.media3.effect.MatrixTransformation
import androidx.media3.effect.Presentation
import androidx.media3.effect.RgbFilter
import androidx.media3.effect.SpeedChangeEffect
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Composition
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.VideoEncoderSettings
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.Executors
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
import android.view.ViewGroup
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

private class FadeEnvelopeProcessor(
    private val fadeInMs: Long,
    private val fadeOutMs: Long,
    private val totalDurationMs: Long,
    private val duckIntervals: List<Pair<Long, Long>> = emptyList(),
    private val duckFactor: Float = 0.28f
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
            val gain = audioEnvelopeGain(timeMs, fadeInMs, fadeOutMs, totalDurationMs, duckIntervals, duckFactor)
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
    private var imagePreviewView: ImageView? = null
    private var processedPreviewView: ImageView? = null
    private var previewFrameGeneration = 0
    private var previewFrameDecodePending = false
    private var previewFrameRetriever: MediaMetadataRetriever? = null
    private var previewFrameRetrieverUri: String? = null
    private var previewBlendOverlayBitmap: Bitmap? = null
    private var previewBlendOverlayStamp: String? = null
    private val previewFrameExecutor = Executors.newSingleThreadExecutor()
    private var videoPlayer: MediaPlayer? = null
    private var audioPlayer: MediaPlayer? = null
    private var voicePlayer: MediaPlayer? = null
    private var sfxPlayer: MediaPlayer? = null
    private var voiceUri: String? = null
    private var sfxUri: String? = null
    private var audioTargetTrack = "Music"
    private var flashOverlay: View? = null
    private var audioUri: String? = null
    private var overlayUri: String? = null
    private var backgroundRemovalUri: String? = null
    private var backgroundRemovedBitmap: Bitmap? = null
    private var backgroundRemovalInProgress = false
    private val backgroundRemovalExecutor = Executors.newSingleThreadExecutor()
    private var pendingExportAfterBackgroundRemoval = false
    private val selfieSegmenterLazy = lazy {
        Segmentation.getClient(SelfieSegmenterOptions.Builder().setDetectorMode(SelfieSegmenterOptions.SINGLE_IMAGE_MODE).build())
    }
    private val selfieSegmenter by selfieSegmenterLazy
    private var overlayVideoView: VideoView? = null
    private var shakeAnimator: ObjectAnimator? = null
    private var textOverlay = ""
    private var textSizeSp = 22
    private var trimStartMs = 0
    private var trimEndMs = 0
    private var playbackSpeed = 1f
    private var audioVolume = 1f
    private var voiceVolume = 1f
    private var sfxVolume = 1f
    private var audioStartMs = 0L
    private var voiceStartMs = 0L
    private var sfxStartMs = 0L
    private var voiceDurationMs = 0L
    private var sfxDurationMs = 0L
    private var voiceRecordingStartMs = 0L
    private var audioMuted = false
    private var aspectRatio = "9:16"
    private var exportResolution = "1080p"
    private var exportFrameRate = 30
    private var exportQuality = "High"
    private var exportCodec = "H.264 Compatible"
    private var preferSoftwareEncoder = false
    @Volatile private var isExporting = false
    private var exportStartedAtMs = 0L
    private var lastAnnouncedExportMilestone = 0
    private var storageWarningConfirmed = false
    private val draftWriteHandler = Handler(Looper.getMainLooper())
    private val draftWriteExecutor = Executors.newSingleThreadExecutor()
    private val draftDatabase by lazy { DraftDatabase(applicationContext) }
    private var filterPreset = "Original"
    private var fxPreset = "None"
    private var brightness = 0
    private var contrast = 100
    private var saturation = 100
    private val splitMarkers = mutableListOf<Long>()
    private var activeTransformer: Transformer? = null
    private var exportDialog: ProgressDialog? = null
    private var exportProgressBar: ProgressBar? = null
    private var exportProgressLabel: TextView? = null
    private var exportPreviewBitmap: Bitmap? = null
    private val exportProgressHandler = Handler(Looper.getMainLooper())
    private var lastExportProgressAtMs = 0L
    private var lastExportProgressValue = -1
    private var exportStallAlertShown = false
    private var pendingSafeRetry = false
    private val exportProgressTask = object : Runnable {
        override fun run() {
            try {
                val transformer = activeTransformer ?: return
                val holder = ProgressHolder()
                val value = if (transformer.getProgress(holder) == Transformer.PROGRESS_STATE_AVAILABLE) holder.progress.coerceIn(0, 100) else 0
                val now = System.currentTimeMillis()
                if (value != lastExportProgressValue) {
                    lastExportProgressValue = value
                    lastExportProgressAtMs = now
                } else if (!exportStallAlertShown && lastExportProgressAtMs > 0L && now - lastExportProgressAtMs >= 45_000L) {
                    exportStallAlertShown = true
                    announce("Export stalled. Cancel or retry safe mode.")
                    AlertDialog.Builder(this@EditorActivity)
                        .setTitle("Export stalled")
                        .setMessage("Export progress has not changed for 45 seconds.")
                        .setNegativeButton("Cancel export") { _, _ -> pendingSafeRetry = false; ExportCoordinator.requestCancel(); activeTransformer?.cancel() }
                        .setPositiveButton("Retry Safe Mode (720p)") { _, _ -> pendingSafeRetry = true; ExportCoordinator.requestCancel(); activeTransformer?.cancel() }
                        .setCancelable(false)
                        .show().also { it.window?.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(0xff0c0c0f.toInt())) }
                }
                exportDialog?.progress = value
                exportProgressBar?.progress = value
                exportProgressLabel?.text = "Rendering MP4 · $value% · ETA ${exportEta(value)}"
                exportDialog?.setMessage("Rendering MP4 · $value% · ETA ${exportEta(value)}")
                val milestone = when { value >= 90 -> 90; value >= 75 -> 75; value >= 50 -> 50; value >= 25 -> 25; else -> 0 }
                if (milestone > lastAnnouncedExportMilestone) { lastAnnouncedExportMilestone = milestone; announce("Export $milestone percent") }
                exportProgressHandler.postDelayed(this, 500L)
            } catch (failure: Throwable) {
                runCatching { ExportDiagnostics.write(this@EditorActivity, "EXPORT PROGRESS WATCHDOG", failure) }
                pendingSafeRetry = false
                runCatching { ExportCoordinator.requestCancel(); activeTransformer?.cancel() }
                announce("Export progress monitor failed. Export cancellation requested.")
            }
        }
    }
    private var playButton: Button? = null
    private var timeLabel: TextView? = null
    private var timelineStatusLabel: TextView? = null
    private var timelineProgressBar: ProgressBar? = null
    private var timelineTotalDurationMs = 1L
    private val playbackHandler = Handler(Looper.getMainLooper())
    private var audioFocusRequest: android.media.AudioFocusRequest? = null
    private var noisyReceiverRegistered = false
    private val audioFocusListener = android.media.AudioManager.OnAudioFocusChangeListener { change ->
        when (change) {
            android.media.AudioManager.AUDIOFOCUS_LOSS,
            android.media.AudioManager.AUDIOFOCUS_LOSS_TRANSIENT,
            android.media.AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> pausePreviewForAudioInterruption("Audio focus was interrupted.")
            android.media.AudioManager.AUDIOFOCUS_GAIN -> announce("Audio focus restored. Press Play to resume preview.")
        }
    }
    private val noisyReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(context: android.content.Context?, intent: android.content.Intent?) {
            if (intent?.action == android.media.AudioManager.ACTION_AUDIO_BECOMING_NOISY) {
                pausePreviewForAudioInterruption("Headphones were disconnected. Preview paused.")
            }
        }
    }
    private var previewMediaUris: List<Uri> = emptyList()
    private var savedMediaOrder: List<String> = emptyList()
    private var currentPreviewIndex = 0
    private var previewPlaying = false
    private var imagePreviewStartedAt = 0L
    private var imagePreviewBaseTime = 0L
    private var currentClipTimelineStartMs = 0L
    private var currentPreviewSourceStartMs = 0L
    private var currentPreviewSourceEndMs = 0L
    private val clipTrims = mutableMapOf<String, ClipTrim>()
    private val clipSplits = mutableMapOf<String, MutableList<Long>>()
    private val mediaDurationCache = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private val exportAudioTrackCache = java.util.concurrent.ConcurrentHashMap<String, Boolean>()
    private val exportMetadataExecutor = Executors.newSingleThreadExecutor()
    private var exportMetadataReady = false
    private var exportMetadataPreparing = false
    private var exportPreparationDialog: ProgressDialog? = null
    private val imagePreviewDurationMs = 5000L
    private val playbackTicker = object : Runnable {
        override fun run() {
            if (!previewPlaying) return
            val video = videoView
            if (processedPreviewView != null) {
                val elapsedTimeline = (android.os.SystemClock.elapsedRealtime() - imagePreviewStartedAt).coerceAtLeast(0L)
                if (elapsedTimeline >= clipDurationMs(currentPreviewIndex)) { advancePreviewMedia(); return }
                playhead = imagePreviewBaseTime + elapsedTimeline
                requestProcessedPreviewFrame(processedPreviewSourceTimeMs())
            } else if (video?.isPlaying == true) {
                val firstVideo = previewMediaUris.take(currentPreviewIndex).none { contentResolver.getType(it)?.startsWith("video/") == true }
                if (firstVideo && trimEndMs > trimStartMs && video.currentPosition >= trimEndMs) {
                    video.pause()
                    advancePreviewMedia()
                    return
                }
                playhead = currentClipTimelineStartMs + ((video.currentPosition - currentPreviewSourceStartMs).coerceAtLeast(0) / playbackSpeed.coerceIn(0.2f, 8f)).toLong()
            } else if (imagePreviewView != null) {
                playhead = imagePreviewBaseTime + (android.os.SystemClock.elapsedRealtime() - imagePreviewStartedAt)
                if (playhead >= imagePreviewBaseTime + clipDurationMs(currentPreviewIndex)) {
                    advancePreviewMedia()
                    return
                }
            } else {
                previewPlaying = false
                return
            }
            timeLabel?.text = clock(playhead)
            updateTimelinePlaybackIndicator()
            applyAudioEnvelope()
            applyTrackVolumes()
            applyInterpolatedTransform()
            applyFadeEffect()
            playbackHandler.postDelayed(this, 200L)
        }
    }
    private var screen = "editor"
    private var playhead = 0L
    private var scale = 100
    private var xPos = 0
    private var yPos = 0
    private var rotation = 0
    private var opacity = 100
    private var step = 1
    private var sheet: View? = null
    private var sheetTrigger: View? = null
    private var activeToolName: String = ""
    private var sheetTriggerLabel: String = ""
    private var voiceRecorder: MediaRecorder? = null
    private var recordingNoiseSuppressor: NoiseSuppressor? = null
    private var voiceRecordingFile: File? = null
    private var isVoiceRecording = false
    private var recordingMeter: ProgressBar? = null
    private var speechRecognizer: SpeechRecognizer? = null
    private val recordingHandler = Handler(Looper.getMainLooper())
    private var recordingMeterTask: Runnable? = null
    private var voiceCountdownTask: Runnable? = null
    private val toolSettings = JSONObject()
    private var selectedEasing = "Linear"
    private val frames = mutableListOf<Frame>()
    private val undo = ArrayDeque<State>()
    private val redo = ArrayDeque<State>()
    private val tracks = listOf("Main Video", "Overlay / PiP", "Voiceover", "Music", "SFX", "Text / Captions")
    data class Frame(val time: Long, val zoom: Int, val x: Int, val y: Int, val rotation: Int, val opacity: Int, val easing: String)
    data class ClipTrim(val startMs: Int, val endMs: Int)
    data class State(val zoom: Int, val x: Int, val y: Int, val rotation: Int, val opacity: Int, val time: Long, val easing: String, val frames: List<Frame>, val trimStart: Int, val trimEnd: Int, val speed: Float, val volume: Float, val muted: Boolean, val audio: String?, val overlay: String?, val text: String, val textSize: Int, val ratio: String, val filter: String, val fx: String, val brightness: Int, val contrast: Int, val saturation: Int, val splits: List<Long>, val voice: String?, val resolution: String, val voiceVol: Float, val clipTrims: Map<String, ClipTrim>, val clipSplits: Map<String, List<Long>>, val settingsJson: String, val audioStartMs: Long, val voiceStartMs: Long, val sfx: String?, val sfxVol: Float, val sfxStartMs: Long)
    companion object { const val EXTRA_PROJECT_ID = "project_id"; const val EXTRA_PROJECT_TITLE = "project_title"; const val EXTRA_MEDIA_URIS = "media_uris"; private const val REQUEST_AUDIO = 4101; private const val REQUEST_OVERLAY = 4102; private const val REQUEST_VOICE = 4103; private const val REQUEST_REPLACE = 4105; private const val REQUEST_CANVAS = 4106; private const val REQUEST_SFX = 4107 }
    private val bg: Int get() = when (getSharedPreferences("vcs_settings", MODE_PRIVATE).getString("theme.mode", "Dark")) { "Black" -> Color.BLACK; "Light" -> 0xfff5f5f5.toInt(); else -> 0xff0c0c0f.toInt() }
    private val tile: Int get() = if (getSharedPreferences("vcs_settings", MODE_PRIVATE).getString("theme.mode", "Dark") == "Light") 0xffe5e5e5.toInt() else 0xff17171c.toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ExportDiagnostics.install(this)
        val previousProcessFailureDetected = ExportDiagnostics.capturePreviousProcessExit(this)
        window.statusBarColor = bg
        window.navigationBarColor = bg
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }
        loadDraft()
        cleanupIncompleteExports()
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = appThemeDrawable()
            setPadding(dp(8), dp(6), dp(8), dp(6))
        }
        setContentView(root)
        registerAudioInterruptionReceiver()
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, ins ->
            val b = ins.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(dp(8)+b.left, dp(6)+b.top, dp(8)+b.right, dp(6)+b.bottom)
            ins
        }
        render()
        if (previousProcessFailureDetected) {
            root.post {
                if (!isFinishing && !isDestroyed) {
                    showExportErrorSheet(
                        "Previous app failure detected",
                        "Android recorded an earlier app crash, native failure, ANR or low-memory exit. The system details were added to export_crash_log.txt."
                    )
                }
            }
        }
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
        root.contentDescription = getString(com.personal.aivideostudio.R.string.app_name)
        root.gravity = Gravity.CENTER
        root.addView(label(getString(com.personal.aivideostudio.R.string.home_title), 24, Color.WHITE), lp(-1, dp(64)))
        root.addView(label("Create and edit videos", 14, Color.LTGRAY), lp(-1, dp(48)))
        root.addView(button("New Project", "Open video editor") {
            screen = "editor"
            render()
        }, lp(-1, dp(52)))
        root.addView(button("Settings", "Open settings") {
            screen = "settings"
            render()
        }, lp(-1, dp(52)))
        root.addView(label("Vision Craft Studio", 11, Color.GRAY), lp(-1, dp(48)))
    }

    private fun renderSettings() {
        root.contentDescription = "Vision Craft Studio settings"
        root.gravity = Gravity.TOP
        root.addView(label("Settings", 22, Color.WHITE), lp(-1, dp(58)))
        root.addView(label("App settings will be added in the settings stage.", 14, Color.LTGRAY), lp(-1, dp(60)))
        root.addView(button("Back to Home", "Return to home screen") {
            screen = "home"
            render()
        }, lp(-1, dp(52)))
    }

    private fun renderEditor() {
        root.contentDescription = "Vision Craft Studio editor"
        root.gravity = Gravity.TOP
        val editorFrame = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        val base = LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setBackgroundColor(Color.BLACK) }
        base.addView(topBar(), lp(-1, dp(48)))
        preview = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
            contentDescription = "Video preview for " + (intent.getStringExtra(EXTRA_PROJECT_TITLE) ?: "new project") + ". Playback and editing preview."
            canvasContainer = FrameLayout(this@EditorActivity).apply { setBackgroundColor(Color.BLACK) }
            addView(canvasContainer, FrameLayout.LayoutParams(-1,-1,Gravity.CENTER))
            if (!attachMediaPreview()) canvasContainer?.addView(label("VIDEO PREVIEW  •  9:16",13,Color.LTGRAY).apply { gravity=Gravity.CENTER })
            addPreviewOverlays()
            addOnLayoutChangeListener { _,_,_,_,_,_,_,_,_ -> applyAspectRatio() }
        }
        base.addView(preview, LinearLayout.LayoutParams(-1,0,4f))
        base.addView(playback(),lp(-1,dp(48)))
        base.addView(timeline(),LinearLayout.LayoutParams(-1,0,3.2f))
        base.addView(toolbar(),lp(-1,dp(52)))
        base.importantForAccessibility=if(sheet!=null)View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS else View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
        editorFrame.addView(base,FrameLayout.LayoutParams(-1,-1))
        sheet?.importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_YES
        sheet?.let { panel ->
            val overlayParams=FrameLayout.LayoutParams(-1,dp(320),Gravity.BOTTOM)
            editorFrame.addView(panel,overlayParams)
            editorFrame.post { if(panel.parent===editorFrame){val h=(editorFrame.height*0.46f).toInt().coerceAtLeast(dp(220));panel.layoutParams=FrameLayout.LayoutParams(-1,h,Gravity.BOTTOM)} }
        }
        root.addView(editorFrame,lp(-1,-1))
        applyTransform()
        applyFadeEffect()
    }

    private fun topBar() = LinearLayout(this).apply {
        gravity=Gravity.CENTER_VERTICAL
        addView(button("↑", "Open export settings") { showExportSettings() }.apply { background = GradientDrawable().apply { setColor(Color.WHITE); shape = GradientDrawable.OVAL }; setTextColor(Color.BLACK); textSize = 18f; minWidth = dp(48); minHeight = dp(48) }, LinearLayout.LayoutParams(0,dp(48),1f))
        addView(button("$exportResolution · ${exportFrameRate}fps ▾","Open export settings") { showExportSettings() }.apply { background = GradientDrawable().apply { setColor(0xff17171c.toInt()); cornerRadius = dp(22).toFloat() } }, LinearLayout.LayoutParams(0,dp(48),2f))
        addView(button("✕","Save draft and close editor") { saveDraft(); announce("Draft saved."); finish() }, LinearLayout.LayoutParams(0,dp(48),1f))
    }
    private fun playback() = LinearLayout(this).apply {
        gravity=Gravity.CENTER_VERTICAL; setBackgroundColor(bg)
        timeLabel=label(clock(playhead),12,Color.WHITE)
        addView(timeLabel,LinearLayout.LayoutParams(0,-1,1f))
        addView(button("−1s","Move playhead back one second"){ move(-1000) },lp(dp(48),dp(48)))
        playButton=button(if(videoView?.isPlaying == true) "Ⅱ" else "▶",if(videoView?.isPlaying == true) "Pause preview" else "Play preview"){ togglePlayback() }
        addView(playButton,lp(dp(48),dp(48)))
        addView(button("+1s","Move playhead forward one second"){ move(1000) },lp(dp(48),dp(48)))
        addView(button("↶","Undo"){ undoEdit() },lp(dp(48),dp(48)))
        addView(button("↷","Redo"){ redoEdit() },lp(dp(48),dp(48)))
    }
    private fun timeline() = LinearLayout(this).apply {
        orientation=LinearLayout.VERTICAL; setBackgroundColor(bg)
        addView(label("TIMELINE   −1s   −0.1s   +0.1s   +1s",11,Color.LTGRAY).apply { setPadding(dp(6),dp(5),0,dp(4)) },lp(-1,dp(28)))
        val scroll=HorizontalScrollView(this@EditorActivity).apply { isHorizontalScrollBarEnabled=true }
        val rows=LinearLayout(this@EditorActivity).apply { orientation=LinearLayout.VERTICAL }
        val visibleTrackIndices = buildList {
            add(0)
            if (overlayUri != null) add(1)
            if (voiceUri != null) add(2)
            if (audioUri != null) add(3)
            if (sfxUri != null) add(4)
            if (textOverlay.isNotBlank()) add(5)
        }
        visibleTrackIndices.forEachIndexed { visibleIndex, i ->
            val name = tracks[i]
            val row=LinearLayout(this@EditorActivity).apply { gravity=Gravity.CENTER_VERTICAL; setPadding(dp(4),dp(2),dp(4),dp(2)); setBackgroundColor(if(visibleIndex%2==0) tile else bg) }
            row.addView(label(name,10,Color.WHITE),lp(dp(112),dp(48)))
            val clipTitle = when (i) {
                0 -> intent.getStringArrayListExtra(EXTRA_MEDIA_URIS).orEmpty().count { raw -> (contentResolver.getType(Uri.parse(raw)) ?: "").let { it.startsWith("video/") || it.startsWith("image/") } }.let { if (it > 0) "$it source clips ◆" else "Add video" }
                1 -> if (overlayUri != null) "Overlay image ◆" else "Add overlay"
                2 -> if (voiceUri != null) "Voiceover ◆" else "Add voiceover"
                3 -> if (audioUri != null) "Music ◆" else "Add music"
                4 -> if (sfxUri != null) "SFX ◆" else "Add SFX"
                else -> if (textOverlay.isNotBlank()) "Text ◆" else "Add text"
            }
            val clip=button(clipTitle,name+" track. "+clipTitle) {
                when(i) {
                    0 -> openTool("Edit")
                    1 -> openTool("Overlay")
                    2 -> { audioTargetTrack = "Voiceover"; openTool("Audio") }
                    3 -> { audioTargetTrack = "Music"; openTool("Audio") }
                    4 -> { audioTargetTrack = "SFX"; openTool("Audio") }
                    5 -> openTool("Text")
                }
            }
            clip.background=shape(when(i){2->0xff3b4cca.toInt();3->0xff4c1d95.toInt();4,5->0xff0f766e.toInt();else->0xff303038.toInt()})
            if (i == 0 && previewMediaUris.isNotEmpty()) {
                val clipButtons = LinearLayout(this@EditorActivity).apply { gravity = Gravity.CENTER_VERTICAL }
                previewMediaUris.forEachIndexed { clipIndex, _ ->
                    val uri = previewMediaUris[clipIndex]
                    val isImage = (contentResolver.getType(uri) ?: "").startsWith("image/")
                    val durationSeconds = (clipDurationMs(clipIndex) / 1000f).coerceAtLeast(0.1f)
                    val segmentWidth = (durationSeconds * 32f).toInt().coerceIn(dp(88), dp(260))
                    val chip = button(
                        (if (isImage) "Photo " else "Video ") + (clipIndex + 1) + " · " + String.format(java.util.Locale.US, "%.1fs", durationSeconds) + if (clipIndex == currentPreviewIndex) " ✓" else "",
                        (if (isImage) "Photo" else "Video") + " clip " + (clipIndex + 1) + ", duration " + String.format(java.util.Locale.US, "%.1f seconds", durationSeconds) + ". Select clip."
                    ) { selectPreviewClip(clipIndex) }
                    chip.background = shape(if (clipIndex == currentPreviewIndex) 0xff315b45.toInt() else 0xff303038.toInt())
                    chip.setPadding(dp(4), 0, dp(4), 0)
                    clipButtons.addView(chip, lp(segmentWidth, dp(48)))
                }
                row.addView(HorizontalScrollView(this@EditorActivity).apply { isHorizontalScrollBarEnabled = false; addView(clipButtons) }, LinearLayout.LayoutParams(0, dp(48), 1f))
            } else {
                row.addView(clip,lp(dp(220),dp(48)))
            }
            rows.addView(row,lp(-1,dp(48)))
            if (i == 0 && frames.isNotEmpty()) rows.addView(keyframeTimelineRow(), lp(-1, dp(48)))
        }
        scroll.addView(rows)
        addView(scroll,LinearLayout.LayoutParams(-1,0,1f))
        timelineTotalDurationMs = previewMediaUris.indices.sumOf { clipDurationMs(it) }.coerceAtLeast(1L)
        timelineProgressBar = ProgressBar(this@EditorActivity, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 1000
            progress = ((playhead.coerceAtLeast(0L) * 1000L) / timelineTotalDurationMs).toInt().coerceIn(0, 1000)
            contentDescription = "Timeline playback position"
        }
        addView(timelineProgressBar, lp(-1, dp(8)))
        val activeSplitCount = previewMediaUris.getOrNull(currentPreviewIndex)?.toString()?.let { clipSplits[it]?.size } ?: splitMarkers.size
        timelineStatusLabel = label("PLAYHEAD  ${clock(playhead)}   ·   ${frames.size} keyframes   ·   $activeSplitCount splits",10,Color.LTGRAY).apply {
            contentDescription = "Timeline playhead at ${clock(playhead)}. ${frames.size} keyframes. $activeSplitCount split markers."
            setPadding(dp(6), dp(2), dp(4), dp(2))
        }
        addView(timelineStatusLabel,lp(-1,dp(25)))
    }
    private fun updateTimelinePlaybackIndicator() {
        val duration = timelineTotalDurationMs.coerceAtLeast(1L)
        val progress = ((playhead.coerceAtLeast(0L).coerceAtMost(duration) * 1000L) / duration).toInt().coerceIn(0, 1000)
        timelineProgressBar?.progress = progress
        timelineProgressBar?.contentDescription = "Timeline playback position " + (progress / 10f) + " percent"
        timelineStatusLabel?.let { status ->
            status.text = "PLAYHEAD  " + clock(playhead)
            status.contentDescription = "Timeline playhead at " + clock(playhead)
        }
    }

    private fun keyframeTimelineRow() = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(4), dp(2), dp(4), dp(2))
        setBackgroundColor(0xff111116.toInt())
        addView(label("KEYFRAMES", 10, Color.LTGRAY), lp(dp(112), dp(48)))
        val markerStrip = LinearLayout(this@EditorActivity).apply { gravity = Gravity.CENTER_VERTICAL }
        frames.sortedBy { it.time }.forEachIndexed { index, frame ->
            val marker = button("◇ " + clock(frame.time), "Keyframe " + (index + 1) + " at " + clock(frame.time) + ". Select to move playhead") {
                val delta = frame.time - playhead
                move(delta)
                scale = frame.zoom; xPos = frame.x; yPos = frame.y
                this@EditorActivity.rotation = frame.rotation; opacity = frame.opacity
                applyTransform()
                announce("Keyframe " + (index + 1) + " at " + clock(frame.time))
            }.apply {
                minWidth = dp(72)
                minHeight = dp(48)
                contentDescription = "Keyframe " + (index + 1) + ", " + clock(frame.time)
                isSelected = frame.time == playhead
            }
            markerStrip.addView(marker, lp(dp(82), dp(48)))
        }
        addView(HorizontalScrollView(this@EditorActivity).apply {
            isHorizontalScrollBarEnabled = true
            addView(markerStrip)
            contentDescription = "Keyframe timeline. " + frames.size + " keyframes. Swipe horizontally to browse."
        }, LinearLayout.LayoutParams(0, dp(48), 1f))
    }

    private fun toolbar() = HorizontalScrollView(this).apply {
        isHorizontalScrollBarEnabled=false
        addView(LinearLayout(this@EditorActivity).apply {
            gravity=Gravity.CENTER_VERTICAL
            listOf("Edit","Split","Keyframe ◇","Audio","Text","Overlay","FX","Filter","Adjust","Ratio","Speed").forEach { name ->
                addView(button(name,"$name tool") {
                    when(name) { "Split" -> openTool("Split"); "Keyframe ◇" -> openSheet(); "Audio" -> { audioTargetTrack = "Music"; openTool("Audio") }; else -> openTool(name) }
                },lp(dp(if(name=="Keyframe ◇") 100 else 72),dp(48)))
            }
        })
    }


    private fun openTool(name: String) {
        sheet?.let { (it.parent as? ViewGroup)?.removeView(it) }
        sheet = null
        val editorFrame = root.getChildAt(0) as? FrameLayout
        editorFrame?.getChildAt(0)?.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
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
                val selectedUri = previewMediaUris.getOrNull(currentPreviewIndex)?.toString()
                val duration = (selectedUri?.let { mediaDurationMs(Uri.parse(it)) } ?: firstVideoDurationMs().toLong()).coerceIn(1L, Int.MAX_VALUE.toLong()).toInt()
                val firstVideoIndex = previewMediaUris.indexOfFirst { contentResolver.getType(it)?.startsWith("video/") == true }
                val savedTrim = selectedUri?.let { clipTrims[it] }
                if (savedTrim != null) {
                    trimStartMs = savedTrim.startMs
                    trimEndMs = savedTrim.endMs
                } else if (currentPreviewIndex == firstVideoIndex) {
                    trimStartMs = trimStartMs.coerceIn(0, duration)
                    trimEndMs = trimEndMs.takeIf { it > 0 }?.coerceIn(trimStartMs + 1, duration) ?: duration
                    selectedUri?.let { key -> clipTrims[key] = ClipTrim(trimStartMs, trimEndMs) }
                } else {
                    trimStartMs = 0
                    trimEndMs = duration
                }
                panel.addView(label("Editing clip ${currentPreviewIndex + 1} of ${previewMediaUris.size}",12,Color.LTGRAY))
                toolSettings.put("edit.trim_start",trimStartMs);toolSettings.put("edit.trim_end",trimEndMs)
                panel.addView(numericStepper("Trim Start","edit.trim_start",trimStartMs,0,(duration-100).coerceAtLeast(0)," ms",listOf(100,500,1000)))
                panel.addView(numericStepper("Trim End","edit.trim_end",trimEndMs,(trimStartMs+100).coerceAtMost(duration),duration," ms",listOf(100,500,1000)))
                panel.addView(button("Reset Trim", "Reset selected clip trim points") {
                    saveSnapshot()
                    trimStartMs = 0
                    trimEndMs = duration
                    selectedUri?.let { key -> clipTrims[key] = ClipTrim(0, duration) }
                    currentPreviewSourceStartMs = 0L
                    currentPreviewSourceEndMs = duration.toLong()
                    videoView?.seekTo(0)
                    saveDraft();openTool("Edit")
                }, lp(-1,dp(48)))
                panel.addView(label("Trim is saved separately for each selected clip and applied during export.",11,Color.LTGRAY))
            }
            "Split" -> {
                val selectedUri = previewMediaUris.getOrNull(currentPreviewIndex)?.toString()
                val selectedSplits = selectedUri?.let { clipSplits.getOrPut(it) { mutableListOf() } } ?: splitMarkers
                val localPlayhead = currentPreviewSourceStartMs + ((playhead - currentClipTimelineStartMs).coerceAtLeast(0) * playbackSpeed.coerceIn(0.2f,8f)).toLong()
                panel.addView(label("Clip ${currentPreviewIndex + 1} · Playhead: " + clock(playhead),12,Color.WHITE))
                panel.addView(button("Add Split Here","Add split marker to selected clip at playhead") {
                    if (selectedUri == null || contentResolver.getType(Uri.parse(selectedUri))?.startsWith("video/") != true) {
                        announce("Split is available for video clips only.")
                        return@button
                    }
                    saveSnapshot()
                    if (selectedSplits.none { kotlin.math.abs(it-localPlayhead)<80 }) selectedSplits.add(localPlayhead)
                    selectedSplits.sort();saveDraft();announce("Split marker added to selected clip");openTool("Split")
                },lp(-1,dp(48)))
                panel.addView(button("Remove Nearest Split","Remove closest split from selected clip") {
                    if (selectedUri == null || contentResolver.getType(Uri.parse(selectedUri))?.startsWith("video/") != true) {
                        announce("Split is available for video clips only.")
                        return@button
                    }
                    val n=selectedSplits.minByOrNull { kotlin.math.abs(it-localPlayhead) }
                    if(n!=null){saveSnapshot();selectedSplits.remove(n);saveDraft();openTool("Split")}else announce("No split markers on this clip")
                },lp(-1,dp(48)))
                panel.addView(label("Split markers: " + selectedSplits.joinToString { clock(it) },11,Color.LTGRAY))
                panel.addView(label("Split markers are stored per clip and applied during export.",11,Color.LTGRAY))
            }
            "Audio" -> {
                val selectedUri = when (audioTargetTrack) { "Voiceover" -> voiceUri; "SFX" -> sfxUri; else -> audioUri }
                val trackTitle = audioTargetTrack
                val request = when (trackTitle) { "Voiceover" -> REQUEST_VOICE; "SFX" -> REQUEST_SFX; else -> REQUEST_AUDIO }
                panel.addView(button("Choose $trackTitle Audio", "Choose audio for the $trackTitle track") {
                    chooseFile("audio/*", request)
                },lp(-1,dp(48)))
                panel.addView(label("$trackTitle: " + (selectedUri?.substringAfterLast('/') ?: "Not selected"),11,Color.LTGRAY))
                panel.addView(button("Remove This Audio Track","Remove selected $trackTitle track") {
                    saveSnapshot()
                    when (trackTitle) {
                        "Voiceover" -> { voiceUri=null;voiceStartMs=0L;voiceDurationMs=0L;voicePlayer?.release();voicePlayer=null }
                        "SFX" -> { sfxUri=null;sfxStartMs=0L;sfxDurationMs=0L;sfxPlayer?.release();sfxPlayer=null }
                        else -> { audioUri=null;audioStartMs=0L;audioPlayer?.release();audioPlayer=null }
                    }
                    saveDraft();openTool("Audio")
                },lp(-1,dp(48)))
                listOf("Music", "Voiceover", "SFX").forEach { track ->
                    panel.addView(button(if (audioTargetTrack == track) "✓ $track" else track, "Edit $track track") {
                        audioTargetTrack = track
                        openTool("Audio")
                    },lp(-1,dp(48)))
                }
                panel.addView(label("Music, Voiceover and SFX are independent timeline tracks.",11,Color.LTGRAY))
            }
            "Text" -> {
                val input=EditText(this).apply { setText(textOverlay);hint="Enter title or caption";setTextColor(Color.WHITE);setHintTextColor(Color.GRAY);minLines=2;contentDescription="Text overlay content" }
                panel.addView(input,lp(-1,dp(82)))
                panel.addView(button("Apply Text","Apply caption to preview") { saveSnapshot();textOverlay=input.text.toString();saveDraft();updatePreviewOverlays();announce("Text overlay updated") },lp(-1,dp(48)))
                panel.addView(button("Clear Text","Remove text overlay") { saveSnapshot();textOverlay="";saveDraft();updatePreviewOverlays();openTool("Text") },lp(-1,dp(48)))
            }
            "Overlay" -> {
                panel.addView(button("Choose Photo / Video Overlay","Choose media for PiP overlay track") { chooseFile("*/*",REQUEST_OVERLAY) },lp(-1,dp(48)))
                panel.addView(label("Image: " + (overlayUri?.substringAfterLast('/') ?: "Not selected"),11,Color.LTGRAY))
                panel.addView(button("Remove Overlay","Remove overlay image") { saveSnapshot();overlayUri=null;saveDraft();updatePreviewOverlays();openTool("Overlay") },lp(-1,dp(48)))
            }
            "Adjust" -> {
            }
            "Speed" -> {
            }
        }
        addProControls(name, panel)
        sheet=ScrollView(this).apply {
            isFillViewport=true
            isFocusable=true
            isFocusableInTouchMode=true
            descendantFocusability=ViewGroup.FOCUS_AFTER_DESCENDANTS
            importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_YES
            addView(panel)
        }
        attachSheetToEditor()
        sheet?.let { ViewCompat.setAccessibilityPaneTitle(it, "$name tool controls") }
        val header = panel.getChildAt(0) as? ViewGroup
        val firstControl = header?.getChildAt(0) ?: panel.getChildAt(0)
        firstControl?.post {
            firstControl.requestFocus()
            firstControl.sendAccessibilityEvent(android.view.accessibility.AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED)
        }
        panel.announceForAccessibility("$name controls opened. Swipe right to read the available functions.")
    }

    private fun settingKey(tool:String,name:String)=tool.lowercase().replace(" ","_")+"."+name.lowercase().replace(" ","_").replace("/","_")
    private fun putSetting(key:String,value:Any){
        saveSnapshot()
        toolSettings.put(key,value)
        when(key){
            "ratio.aspect_ratio" -> aspectRatio = value as? String ?: aspectRatio
            "ratio.canvas_background" -> applyCanvasBackground()
            "speed.speed" -> { playbackSpeed = ((value as? Int ?: 100) / 100f).coerceIn(0.2f,8f); runCatching { videoPlayer?.playbackParams = PlaybackParams().setSpeed(playbackSpeed.coerceIn(0.2f,8f)) } }
            "speed.speed_preset" -> { playbackSpeed = (value as? String)?.removeSuffix("x")?.toFloatOrNull() ?: playbackSpeed;runCatching{videoPlayer?.playbackParams=PlaybackParams().setSpeed(playbackSpeed.coerceIn(0.2f,8f))} }
            "filter.filter" -> filterPreset = when(value as? String){ "None" -> "Original"; "B&W" -> "Mono"; "Vintage" -> "Sepia"; "Cinematic" -> "Warm"; "Teal & Orange" -> "Cool"; "Vivid" -> "Warm"; else -> value as? String ?: filterPreset }
            "fx.video_fx" -> fxPreset = value as? String ?: fxPreset
            "overlay.opacity" -> opacity = (value as? Int ?: opacity).coerceIn(0,100)
            "text.text_size" -> textSizeSp = (value as? Int ?: textSizeSp).coerceIn(8,120)
            "text.font" -> toolSettings.put("text.direction", if ((value as? String) == "Noto Nastaliq Urdu") "RTL" else "LTR")
            "text.direction","text.alignment","text.outline","text.shadow","text.glow","text.background_opacity","text.corner_radius" -> Unit
            "audio.volume" -> { audioVolume=(value as? Int ?: 100).coerceIn(0,200)/100f;applyTrackVolumes() }
            "audio.voiceover_volume" -> { voiceVolume=(value as? Int ?: 100).coerceIn(0,200)/100f;applyTrackVolumes() }
            "audio.sfx_volume" -> { sfxVolume=(value as? Int ?: 100).coerceIn(0,200)/100f;applyTrackVolumes() }
            "audio.mute" -> { audioMuted = value as? Boolean ?: audioMuted;applyTrackVolumes() }
            "audio.auto_ducking" -> applyTrackVolumes()
            "audio.pitch" -> {val factor=Math.pow(2.0,(value as? Int ?: 0)/12.0).toFloat();runCatching{audioPlayer?.playbackParams=PlaybackParams().setPitch(factor)};runCatching{voicePlayer?.playbackParams=PlaybackParams().setPitch(factor)};runCatching{sfxPlayer?.playbackParams=PlaybackParams().setPitch(factor)}}
            "adjust.brightness" -> brightness = value as? Int ?: brightness
            "adjust.contrast" -> contrast = value as? Int ?: contrast
            "adjust.saturation" -> saturation = value as? Int ?: saturation
            "adjust.exposure" -> brightness = ((value as? Int ?: 0)+toolSettings.optInt("adjust.brightness",0)).coerceIn(-100,100)
            "adjust.vignette" -> { if((value as? Int ?: 0)>0)fxPreset="Vignette" else if(fxPreset=="Vignette")fxPreset="None" }
            "adjust.fade" -> { if((value as? Int ?: 0)>0)fxPreset="Fade" else if(fxPreset=="Fade")fxPreset="None" }
            "edit.transform" -> applyClipTransform(value as? String ?: "None")
            "edit.trim_start" -> {trimStartMs=(value as? Int ?: trimStartMs).coerceIn(0,(trimEndMs-100).coerceAtLeast(0));previewMediaUris.getOrNull(currentPreviewIndex)?.toString()?.let{clipTrims[it]=ClipTrim(trimStartMs,trimEndMs)};currentPreviewSourceStartMs=trimStartMs.toLong();videoView?.seekTo(trimStartMs)}
            "edit.trim_end" -> {trimEndMs=(value as? Int ?: trimEndMs).coerceAtLeast(trimStartMs+100);previewMediaUris.getOrNull(currentPreviewIndex)?.toString()?.let{clipTrims[it]=ClipTrim(trimStartMs,trimEndMs)};currentPreviewSourceEndMs=trimEndMs.toLong();if((videoView?.currentPosition?:0)>=trimEndMs)videoView?.seekTo((trimEndMs-1).coerceAtLeast(trimStartMs))}
            "edit.crop" -> { imagePreviewView?.scaleType=when(value as? String){"Fill"->ImageView.ScaleType.CENTER_CROP;"Center"->ImageView.ScaleType.CENTER;else->ImageView.ScaleType.FIT_CENTER} }
        }
        saveDraft()
        if (key == "edit.reverse_clip" || key == "overlay.blend_mode") {
            displayPreviewMedia(currentPreviewIndex, previewPlaying)
        } else {
            if (key.startsWith("overlay.")) {
                previewBlendOverlayStamp = null
                previewBlendOverlayBitmap?.let { if (!it.isRecycled) it.recycle() }
                previewBlendOverlayBitmap = null
            }
            updatePreviewOverlays()
            if (processedPreviewView != null) requestProcessedPreviewFrame(processedPreviewSourceTimeMs())
        }
    }
    private fun previewTransition(name:String){
        val view=canvasContainer?:return
        val duration=(toolSettings.optInt("fx.transition_duration",5)*100L).coerceIn(100L,3000L)
        view.animate().cancel();view.alpha=1f;view.translationX=0f;view.scaleX=1f;view.scaleY=1f
        when(name){
            "Fade","Dissolve"->{view.alpha=0f;view.animate().alpha(1f).setDuration(duration).start()}
            "Slide"->{view.translationX=dp(80).toFloat();view.animate().translationX(0f).setDuration(duration).start()}
            "Zoom"->{view.scaleX=.7f;view.scaleY=.7f;view.animate().scaleX(1f).scaleY(1f).setDuration(duration).start()}
            "Flash"->{flashOverlay?.alpha=1f;flashOverlay?.animate()?.alpha(0f)?.setDuration(duration)?.start()}
        }
    }
    private fun applyAudioEnvelope(){
        val duration = currentPreviewSourceEndMs.coerceAtLeast(0L)
        val localTime = (playhead - audioStartMs).coerceAtLeast(0L)
        val fadeIn = (toolSettings.optInt("audio.fade_in", 0) * 1000L).coerceAtLeast(0L)
        val fadeOut = (toolSettings.optInt("audio.fade_out", 0) * 1000L).coerceAtLeast(0L)
        var factor = 1f
        if (fadeIn > 0L && localTime < fadeIn) factor = (localTime.toFloat() / fadeIn).coerceIn(0f, 1f)
        if (fadeOut > 0L && duration > 0L && localTime > duration - fadeOut) {
            factor = minOf(factor, ((duration - localTime).toFloat() / fadeOut).coerceIn(0f, 1f))
        }
        val voiceActive = !voiceUri.isNullOrBlank() && playhead >= voiceStartMs &&
            (voiceDurationMs <= 0L || playhead < voiceStartMs + voiceDurationMs)
        val duck = toolSettings.optBoolean("audio.auto_ducking", false) && voiceActive
        val volume = if (audioMuted) 0f else (audioVolume * factor * (if (duck) 0.28f else 1f)).coerceIn(0f, 1f)
        audioPlayer?.setVolume(volume, volume)
    }
    private fun syncAudioPlayer(player: MediaPlayer?, startOffsetMs: Long, isVoice: Boolean) {
        if (player == null) return
        runCatching {
            val localPosition = playhead - startOffsetMs
            if (!previewPlaying || localPosition < 0L) {
                if (player.isPlaying) player.pause()
                return
            }
            val duration = player.duration.coerceAtLeast(0)
            val targetPosition = if (player.isLooping && duration > 0) (localPosition % duration).toInt() else localPosition.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
            if (!player.isLooping && duration > 0 && targetPosition >= duration) {
                if (player.isPlaying) player.pause()
                return
            }
            if (!player.isPlaying) {
                player.seekTo(targetPosition)
                player.start()
            } else if (kotlin.math.abs(player.currentPosition - targetPosition) > 600) {
                player.seekTo(targetPosition)
            }
        }
    }

    private fun applyTrackVolumes(){
        val voiceActive = !voiceUri.isNullOrBlank() && playhead >= voiceStartMs && (voiceDurationMs <= 0L || playhead < voiceStartMs + voiceDurationMs)
        val duck = toolSettings.optBoolean("audio.auto_ducking", false) && voiceActive
        val music = if (audioMuted) 0f else audioVolume * (if (duck) 0.28f else 1f)
        val voice = if (audioMuted) 0f else voiceVolume
        val sfx = if (audioMuted) 0f else sfxVolume
        audioPlayer?.setVolume(music.coerceIn(0f, 1f), music.coerceIn(0f, 1f))
        voicePlayer?.setVolume(voice.coerceIn(0f, 1f), voice.coerceIn(0f, 1f))
        sfxPlayer?.setVolume(sfx.coerceIn(0f, 1f), sfx.coerceIn(0f, 1f))
        videoView?.setOnPreparedListener { it.setVolume(if (audioMuted) 0f else 1f, if (audioMuted) 0f else 1f) }
        syncAudioPlayer(audioPlayer, audioStartMs, false)
        syncAudioPlayer(voicePlayer, voiceStartMs, true)
        syncAudioPlayer(sfxPlayer, sfxStartMs, true)
    }
    private fun applyClipTransform(value:String){
        when(value){"Rotate 90°"->rotation=(rotation+90)%360;"Rotate 180°"->rotation=(rotation+180)%360;"None"->rotation=0}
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
    private fun buildCanvasBarsOverlay(uri: Uri, outputRatio: Float, outputWidth: Int, outputHeight: Int): BitmapOverlay? {
        val backgroundName = toolSettings.optString("ratio.canvas_background", "Black")
        if (backgroundName.startsWith("Blur ")) return null
        var sourceRatio = outputRatio
        runCatching {
            if (contentResolver.getType(uri)?.startsWith("video/") == true) {
                MediaMetadataRetriever().let { retriever ->
                    try {
                        retriever.setDataSource(this, uri)
                        val w = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toFloatOrNull() ?: 0f
                        val h = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toFloatOrNull() ?: 0f
                        if (w > 0f && h > 0f) sourceRatio = w / h
                    } finally { retriever.release() }
                }
            } else {
                val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
                if (options.outWidth > 0 && options.outHeight > 0) sourceRatio = options.outWidth.toFloat() / options.outHeight.toFloat()
            }
        }
        if (kotlin.math.abs(sourceRatio - outputRatio) < 0.005f) return null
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
            val custom = raw.takeIf { it.isNotBlank() }?.let { value -> runCatching { contentResolver.openInputStream(Uri.parse(value))?.use { BitmapFactory.decodeStream(it) } }.getOrNull() }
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
        val settings = OverlaySettings.Builder().setScale(1f, 1f).setOverlayFrameAnchor(0.5f, 0.5f).build()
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
            "Custom Image"->{val raw=toolSettings.optString("ratio.custom_background","");if(raw.isNotBlank()){val bitmap=runCatching{contentResolver.openInputStream(Uri.parse(raw))?.use{android.graphics.BitmapFactory.decodeStream(it)}}.getOrNull();if(bitmap!=null)target.background=android.graphics.drawable.BitmapDrawable(resources,bitmap)}}
            else->target.setBackgroundColor(Color.BLACK)
        }
    }
    private fun numericStepper(title:String,key:String,initial:Int,min:Int,max:Int,unit:String,pills:List<Int>):View{
        val box=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(0,dp(4),0,dp(4))}
        fun display(v:Int)=if(key=="speed.speed")String.format(java.util.Locale.US,"%.1fx",v/100f) else v.toString()+unit
        fun parse(raw:String):Int?=raw.toFloatOrNull()?.let{if(key=="speed.speed")(it*100f).toInt() else it.toInt()}
        box.addView(label(title,12,Color.WHITE),lp(-1,dp(24)));val usesDefaultStep=activeToolName in setOf("Keyframe","Keyframes","Adjust","Audio","Filter");val preferredStep=if(usesDefaultStep)getSharedPreferences("vcs_settings",MODE_PRIVATE).getString("accessibility.step_size","5%")?.removeSuffix("%")?.toIntOrNull() ?: 5 else pills.first();var stepSize=pills.minByOrNull { kotlin.math.abs(it-preferredStep) } ?: pills.first()
        val row=LinearLayout(this).apply{gravity=Gravity.CENTER_VERTICAL}
        lateinit var readout:Button
        readout=button(display(toolSettings.optInt(key,initial)),title+" exact value. Tap to enter"){
            val field=EditText(this).apply{inputType=InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_SIGNED or InputType.TYPE_NUMBER_FLAG_DECIMAL;setText(if(key=="speed.speed")String.format(java.util.Locale.US,"%.1f",toolSettings.optInt(key,initial)/100f) else toolSettings.optInt(key,initial).toString());selectAll()}
            AlertDialog.Builder(this).setTitle("Set "+title).setView(field).setNegativeButton("Cancel",null).setPositiveButton("Apply"){_,_->parse(field.text.toString())?.let{v->val n=v.coerceIn(min,max);putSetting(key,n);readout.text=display(n);readout.contentDescription=title+" "+display(n);announce(title+" "+display(n))}}.show()
        }
        fun update(delta:Int){val n=(toolSettings.optInt(key,initial)+delta).coerceIn(min,max);putSetting(key,n);readout.text=display(n);readout.contentDescription=title+" "+display(n);announce(title+" "+display(n))}
        row.addView(button("+","Increase "+title){update(stepSize)},lp(dp(56),dp(52)));row.addView(readout,LinearLayout.LayoutParams(0,dp(52),1f));row.addView(button("−","Decrease "+title){update(-stepSize)},lp(dp(56),dp(52)))
        box.addView(row,lp(-1,dp(54)));val steps=LinearLayout(this).apply{gravity=Gravity.CENTER_VERTICAL};steps.addView(label("Step",10,Color.LTGRAY),lp(dp(48),dp(48)))
        pills.forEach{amount->steps.addView(button(if(amount==stepSize)"✓ "+amount else amount.toString(),"Set step "+amount){stepSize=amount;for(i in 1 until steps.childCount)(steps.getChildAt(i) as Button).text=if(pills[i-1]==stepSize)"✓ "+stepSize else pills[i-1].toString();announce(title+" step "+amount)},LinearLayout.LayoutParams(0,dp(48),1f))}
        box.addView(steps,lp(-1,dp(50)));return box
    }
    private fun choiceControl(title:String,key:String,options:List<String>):View{
        val group=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;contentDescription=title+" options"};group.addView(label(title,12,Color.WHITE).apply{contentDescription=title+" options";isFocusable=true;importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_YES},lp(-1,dp(28)));val row=LinearLayout(this).apply{gravity=Gravity.CENTER_VERTICAL}
        options.forEach{v->
            val selected = toolSettings.optString(key,options.first()) == v
            val optionButton = button(if(selected)"✓ "+v else v,"Choose "+title+" "+v){putSetting(key,v);if(key=="audio.quick_sfx")generateSfx(v);if(key=="fx.transition")previewTransition(v);announce(title+" "+v+" selected");openTool(activeToolName)}.apply {
                contentDescription = "$title: $v${if(selected) ", selected" else ""}"
                isSelected = selected
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
            }
            row.addView(optionButton, LinearLayout.LayoutParams(0,dp(48),1f))
        }
        group.addView(HorizontalScrollView(this).apply{isHorizontalScrollBarEnabled=false;addView(row)},lp(-1,dp(52)));return group
    }
    private fun toggleControl(title:String,key:String):View{val on=toolSettings.optBoolean(key,false);return button((if(on)"ON " else "OFF ")+title,"Toggle "+title){putSetting(key,!toolSettings.optBoolean(key,false));openTool(activeToolName);announce(title+" toggled")}.apply{minHeight=dp(48)}}
    private fun resetToolSettings(tool:String){
        saveSnapshot();val prefix=tool.lowercase().replace(" ","_")+".";toolSettings.keys().asSequence().filter{it.startsWith(prefix)}.toList().forEach{toolSettings.remove(it)}
        when(tool){
            "Edit"->{scale=100;xPos=0;yPos=0;rotation=0;opacity=100;trimStartMs=0;trimEndMs=0;previewMediaUris.getOrNull(currentPreviewIndex)?.toString()?.let{clipTrims.remove(it)};toolSettings.remove("edit.transform")}
            "Split"->{previewMediaUris.getOrNull(currentPreviewIndex)?.toString()?.let{clipSplits.remove(it)};splitMarkers.clear()}
            "Audio"->{audioVolume=1f;voiceVolume=1f;sfxVolume=1f;audioMuted=false;applyTrackVolumes()}
            "Text"->{textSizeSp=22;toolSettings.remove("text.captions");toolSettings.remove("text.srt")}
            "Overlay"->opacity=100
            "FX"->fxPreset="None"
            "Filter"->filterPreset="Original"
            "Adjust"->{brightness=0;contrast=100;saturation=100}
            "Ratio"->aspectRatio="9:16"
            "Speed"->{playbackSpeed=1f;runCatching{videoPlayer?.playbackParams=PlaybackParams().setSpeed(1f)}}
        }
        saveDraft();updatePreviewOverlays();announce(tool+" settings reset")
    }
    private fun addProControls(name:String,panel:LinearLayout){
        fun num(t:String,d:Int,lo:Int,hi:Int,u:String,steps:List<Int>){panel.addView(numericStepper(t,settingKey(name,t),d,lo,hi,u,steps))}
        fun pick(t:String,vararg values:String){panel.addView(choiceControl(t,settingKey(name,t),values.toList()))}
        fun toggle(t:String){panel.addView(toggleControl(t,settingKey(name,t)))}
        when(name){
            "Edit"->{panel.addView(button("Keyframe ◇","Open Step 5 keyframe controls"){openSheet()},lp(-1,dp(48)));pick("Animation In","None","Fade","Slide","Zoom","Pop","Typewriter");pick("Animation Out","None","Fade","Slide","Zoom","Pop");pick("Animation Combo","None","Fade + Zoom","Slide + Fade","Pop + Fade");num("Animation Duration",500,0,5000,"ms",listOf(100,250,500));pick("Transform","None","Rotate 90°","Rotate 180°","Flip H","Flip V","Mirror");toggle("Reverse Clip");panel.addView(label("Reverse playback is shown in the live preview and export. Original clip audio is removed in reverse mode.",11,Color.LTGRAY));panel.addView(button("Move Clip Left","Move clip earlier"){movePreviewClip(currentPreviewIndex,-1)},lp(-1,dp(48)));panel.addView(button("Move Clip Right","Move clip later"){movePreviewClip(currentPreviewIndex,1)},lp(-1,dp(48)));panel.addView(button("Replace Clip","Replace selected timeline clip"){chooseFile("*/*",REQUEST_REPLACE)},lp(-1,dp(48)));panel.addView(button("Duplicate Clip","Duplicate selected clip"){if(previewMediaUris.isNotEmpty()){saveSnapshot();val a=previewMediaUris.toMutableList();a.add(currentPreviewIndex+1,a[currentPreviewIndex]);previewMediaUris=a;savedMediaOrder=a.map{it.toString()};currentPreviewIndex++;saveDraft();render();announce("Clip duplicated.")}},lp(-1,dp(48)));panel.addView(button("Freeze Frame","Create a still image from current video frame"){freezeCurrentFrame()},lp(-1,dp(48)));panel.addView(button("Extract Audio","Extract selected video audio to SFX track"){extractSelectedAudio()},lp(-1,dp(48)));panel.addView(button("Delete Clip","Delete selected timeline clip"){deleteSelectedClip()},lp(-1,dp(48)));pick("Crop","Fit","Fill","Center")}
            "Audio"->{
                val volumeTitle = when(audioTargetTrack){"Voiceover"->"Voiceover Volume";"SFX"->"SFX Volume";else->"Volume"}
                val volumeDefault = when(audioTargetTrack){"Voiceover"->(voiceVolume*100).toInt();"SFX"->(sfxVolume*100).toInt();else->(audioVolume*100).toInt()}
                num(volumeTitle,volumeDefault,0,200,"%",listOf(1,5,10));num("Fade In",0,0,30,"s",listOf(1,5,10));num("Fade Out",0,0,30,"s",listOf(1,5,10));num("Pitch",0,-12,12,"st",listOf(1,2,4));toggle("Mute");toggle("Auto Ducking");toggle("Noise Reduction");panel.addView(button(if(isVoiceRecording) "Stop and Save Voiceover" else "Record Voiceover","Record voiceover with countdown and microphone level meter"){if(isVoiceRecording)stopVoiceRecording() else requestVoiceRecording()},lp(-1,dp(48)));panel.addView(ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal).also{recordingMeter=it;it.max=32767;it.progress=0},lp(-1,dp(18)));panel.addView(label(if(isVoiceRecording)"Recording voiceover…" else "Microphone level appears while recording",11,Color.LTGRAY));pick("Quick SFX","Whoosh","Pop","Boom","Click","Ambient")
            }
            "Text"->{num("Text Size",22,8,120,"sp",listOf(1,5,10));num("Letter Spacing",0,-20,100,"",listOf(1,5,10));num("Line Spacing",100,50,300,"%",listOf(1,5,10));num("Outline",0,0,20,"px",listOf(1,2,5));num("Shadow",0,0,30,"px",listOf(1,2,5));num("Glow",0,0,30,"px",listOf(1,2,5));num("Background Opacity",0,0,100,"%",listOf(1,5,10));num("Corner Radius",0,0,60,"dp",listOf(1,5,10));pick("Font","Noto Sans","Noto Nastaliq Urdu","System");pick("Text Color","White","Yellow","Cyan","Green","Red");pick("Direction","RTL","LTR");pick("Alignment","Start","Center","End");pick("Animation In","None","Fade","Slide","Typewriter","Pop");pick("Animation Out","None","Fade","Slide","Pop");pick("Animation Loop","None","Fade","Pulse");num("Animation Duration",500,100,5000,"ms",listOf(100,250,500));panel.addView(button("Auto Captions (Urdu)","Recognize Urdu speech and add editable captions"){startAutoCaptions()},lp(-1,dp(48)));panel.addView(button("Edit Caption Text","Edit current caption text"){editCaptionText()},lp(-1,dp(48)));panel.addView(button("Export Captions as SRT","Show SRT captions"){saveCaptionsAsSrt()},lp(-1,dp(48)))}
            "Overlay"->{num("Opacity",100,0,100,"%",listOf(1,5,10));num("Mask Feather",0,0,100,"px",listOf(1,5,10));pick("Blend Mode","Normal","Screen","Overlay","Multiply");panel.addView(label("Screen, Overlay and Multiply are composited in the live video preview and export. Video PiP remains normal.",11,Color.LTGRAY));pick("Mask","None","Circle","Rectangle","Linear");toggle("Remove Background");toggle("Chroma Key");pick("Sticker","None","Star","Heart","Fire","Sparkle")}
            "FX"->{pick("Video FX","None","Neon Glow","Blur","Glitch","Shake","Grain","Light Leak","Fade","Flash","Vignette");pick("Transition","None","Fade","Dissolve","Slide","Zoom","Flash");num("Transition Duration",5,1,30,"×0.1s",listOf(1,2,5))}
            "Filter"->{pick("Filter","None","Cinematic","Warm","Cool","Vintage","Teal & Orange","B&W","Vivid");num("Intensity",100,0,100,"%",listOf(1,5,10))}
            "Adjust"->{listOf("Brightness","Contrast","Saturation","Exposure","Temperature","Tint","Highlights","Shadows","Sharpen","Vignette","Fade").forEach{num(it,if(it=="Contrast"||it=="Saturation")100 else 0,-100,200,"",listOf(1,5,10))}}
            "Ratio"->{pick("Aspect Ratio","9:16","16:9","1:1","4:5","4:3","21:9");pick("Canvas Background","Blur Low","Blur Medium","Blur High","Black","White","Navy","Purple","Gray","Green","Gradient 1","Gradient 2","Custom Image");panel.addView(button("Choose Background Image","Choose canvas image"){chooseFile("image/*",REQUEST_CANVAS)},lp(-1,dp(48)))}
            "Speed"->{pick("Speed Preset","0.25x","0.5x","1x","1.5x","2x","4x");num("Speed",100,20,800,"",listOf(10,50,100));pick("Speed Curve","None","Montage","Hero","Jump Cut")}
        }
    }


    private fun projectMediaFile(prefix:String,extension:String):File{val dir=File(filesDir,"project-media").apply{mkdirs()};return File(dir,"$prefix-${System.currentTimeMillis()}.$extension")}
    private fun deleteSelectedClip(){
        if(previewMediaUris.size<=1){announce("At least one source clip must remain.");return}
        saveSnapshot();val a=previewMediaUris.toMutableList();a.removeAt(currentPreviewIndex);previewMediaUris=a;currentPreviewIndex=currentPreviewIndex.coerceAtMost(a.lastIndex);savedMediaOrder=a.map{it.toString()};saveDraft();render();announce("Clip deleted.")
    }
    private fun freezeCurrentFrame(){
        val uri=previewMediaUris.getOrNull(currentPreviewIndex)?:return
        runCatching{
            val retriever=MediaMetadataRetriever()
            val bitmap=try{retriever.setDataSource(this,uri);retriever.getFrameAtTime((videoView?.currentPosition?:0).toLong()*1000,MediaMetadataRetriever.OPTION_CLOSEST_SYNC)}finally{retriever.release()}
            if(bitmap==null){announce("Could not capture this frame.");return}
            val file=projectMediaFile("freeze-frame","jpg")
            FileOutputStream(file).use{bitmap.compress(Bitmap.CompressFormat.JPEG,94,it)}
            saveSnapshot();val frozen=FileProvider.getUriForFile(this,"${packageName}.fileprovider",file);val a=previewMediaUris.toMutableList();a.add(currentPreviewIndex+1,frozen);previewMediaUris=a;savedMediaOrder=a.map{it.toString()};currentPreviewIndex++;saveDraft();render();announce("Freeze frame inserted as a still clip.")
        }.onFailure{announce("Freeze frame failed: "+(it.message?:"unknown error"))}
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
            while(true){buffer.clear();val size=ex.readSampleData(buffer,0);if(size<0)break;info.offset=0;info.size=size;info.presentationTimeUs=ex.sampleTime;info.flags=ex.sampleFlags;muxer!!.writeSampleData(track,buffer,info);ex.advance()}
            muxer!!.stop();saveSnapshot();audioTargetTrack="SFX";sfxStartMs=playhead;sfxUri=FileProvider.getUriForFile(this,"${packageName}.fileprovider",file).toString();prepareAudioTrack(Uri.parse(sfxUri),"SFX");saveDraft();announce("Audio extracted to SFX track.")
        }.onFailure{announce("Audio extraction failed: "+(it.message?:"unknown error"))}
        runCatching{muxer?.release()};runCatching{extractor?.release()}
    }
    private fun generateSfx(name:String){
        val rate=44100;val seconds=when(name){"Ambient"->2.5;"Whoosh"->1.2;"Boom"->1.4;else->0.45};val count=(rate*seconds).toInt()
        val file=projectMediaFile("sfx-${name.lowercase()}","wav")
        runCatching{FileOutputStream(file).use{out->
            fun le16(v:Int){out.write(v and 255);out.write((v shr 8) and 255)}
            fun le32(v:Int){le16(v and 65535);le16(v ushr 16)}
            out.write("RIFF".toByteArray());le32(36+count*2);out.write("WAVEfmt ".toByteArray());le32(16);le16(1);le16(1);le32(rate);le32(rate*2);le16(2);le16(16);out.write("data".toByteArray());le32(count*2)
            for(i in 0 until count){val t=i.toDouble()/rate;val p=t/seconds;val envelope=when(name){"Click"->if(p<0.12)exp(-p*45)else 0.0;"Pop"->exp(-p*13);"Boom"->exp(-p*4);"Whoosh"->sin(PI*p).coerceAtLeast(0.0)*0.8;else->0.18+0.08*sin(2*PI*0.7*t)};val freq:Double=when(name){"Boom"->65.0+30.0*exp(-p*4);"Whoosh"->350.0+1500.0*p;"Ambient"->180.0;"Click"->1800.0;"Pop"->700.0+400.0*exp(-p*8);else->500.0};val sample=(sin(2.0*PI*freq*t)*envelope*22000.0).toInt().coerceIn(-32768,32767);le16(sample and 65535)}
        };saveSnapshot();audioTargetTrack="SFX";sfxStartMs=playhead;sfxUri=FileProvider.getUriForFile(this,"${packageName}.fileprovider",file).toString();prepareAudioTrack(Uri.parse(sfxUri),"SFX");saveDraft();announce(name+" sound effect added to SFX track.")}.onFailure{announce("Could not generate sound effect: "+(it.message?:"unknown error"))}
    }
    private fun requestVoiceRecording(){
        audioTargetTrack = "Voiceover"
        if (isVoiceRecording || voiceCountdownTask != null) return
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 8104)
            return
        }
        startVoiceCountdown()
    }
    private fun cancelVoiceCountdown(){
        voiceCountdownTask?.let { recordingHandler.removeCallbacks(it) }
        voiceCountdownTask = null
    }
    private fun startVoiceCountdown(){
        if (isFinishing || isDestroyed || isVoiceRecording || voiceCountdownTask != null) return
        var count = 3
        lateinit var task: Runnable
        task = object : Runnable {
            override fun run(){
                if (isFinishing || isDestroyed) { voiceCountdownTask = null; return }
                if (count > 0) {
                    announce(count.toString())
                    count--
                    recordingHandler.postDelayed(this, 1000L)
                } else {
                    voiceCountdownTask = null
                    startVoiceRecorder()
                }
            }
        }
        voiceCountdownTask = task
        task.run()
    }
    private fun startVoiceRecorder(){
        if (isFinishing || isDestroyed || isVoiceRecording) return
        this@EditorActivity.window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        saveSnapshot()
        voiceRecordingStartMs = playhead
        val file = projectMediaFile("voiceover", "m4a")
        var recorder: MediaRecorder? = null
        try {
            recorder = MediaRecorder()
            recorder.setAudioSource(if (toolSettings.optBoolean("audio.noise_reduction", false)) MediaRecorder.AudioSource.VOICE_RECOGNITION else MediaRecorder.AudioSource.MIC)
            recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            recorder.setAudioEncodingBitRate(128000)
            recorder.setAudioSamplingRate(44100)
            recorder.setOutputFile(file.absolutePath)
            recorder.prepare()
            recorder.start()
            voiceRecorder = recorder
            voiceRecordingFile = file
            isVoiceRecording = true
            announce("Recording started")
            recordingMeterTask = object : Runnable {
                override fun run(){
                    recordingMeter?.progress = runCatching { voiceRecorder?.maxAmplitude ?: 0 }.getOrDefault(0).coerceIn(0, 32767)
                    if (isVoiceRecording) recordingHandler.postDelayed(this, 120L)
                }
            }
            recordingMeterTask?.run()
            openTool("Audio")
        } catch (error: Exception) {
            runCatching { recorder?.reset() }
            runCatching { recorder?.release() }
            if (voiceRecorder === recorder) voiceRecorder = null
            voiceRecordingFile = null
            isVoiceRecording = false
            announce("Could not start voice recording: " + (error.message ?: "unknown error"))
        }
    }
    private fun stopVoiceRecording(refreshSheet:Boolean=true){
        val file=voiceRecordingFile;runCatching{voiceRecorder?.stop()}.onFailure{announce("Recording was too short or could not be saved.")};runCatching{recordingNoiseSuppressor?.release()};recordingNoiseSuppressor=null;runCatching{voiceRecorder?.release()};voiceRecorder=null;isVoiceRecording=false;if(!isExporting)this@EditorActivity.window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);recordingMeterTask?.let{recordingHandler.removeCallbacks(it)}
        if(file!=null&&file.exists()&&file.length()>1024)runCatching{audioTargetTrack="Voiceover";voiceStartMs=voiceRecordingStartMs;voiceUri=FileProvider.getUriForFile(this,"${packageName}.fileprovider",file).toString();prepareAudioTrack(Uri.parse(voiceUri),true);saveDraft();announce("Voiceover saved to Voiceover track.")}.onFailure{announce("Voiceover could not be added to timeline.")}else announce("No usable recording was created.")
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
            .firstOrNull { contentResolver.getType(Uri.parse(it))?.startsWith("video/") == true }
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
                override fun onProgressChanged(seek:SeekBar?,value:Int,fromUser:Boolean){if(fromUser){val v=min+value;readout.text=title+": "+displayValue(v);change(v)}}
                override fun onStartTrackingTouch(seek:SeekBar?){saveSnapshot()}
                override fun onStopTrackingTouch(seek:SeekBar?){saveDraft()}
            })
        },lp(-1,dp(48)))
        return box
    }

    private fun prepareAudioTrack(uri: Uri, isVoice: Boolean) = prepareAudioTrack(uri, if (isVoice) "Voiceover" else "Music")

    private fun prepareAudioTrack(uri: Uri, track: String) {
        val isVoice = track == "Voiceover"
        val isSfx = track == "SFX"
        if (isVoice) voiceDurationMs = 0L
        if (isSfx) sfxDurationMs = 0L
        runCatching {
            val player = MediaPlayer().apply {
                setDataSource(this@EditorActivity, uri)
                isLooping = track == "Music"
                setOnPreparedListener { mp ->
                    if (isVoice) voiceDurationMs = mp.duration.toLong().coerceAtLeast(0L)
                    if (isSfx) sfxDurationMs = mp.duration.toLong().coerceAtLeast(0L)
                    val voiceActive = !voiceUri.isNullOrBlank() && playhead >= voiceStartMs && (voiceDurationMs <= 0L || playhead < voiceStartMs + voiceDurationMs)
                    val duck = track == "Music" && toolSettings.optBoolean("audio.auto_ducking", false) && voiceActive
                    val volume = if (audioMuted) 0f else when (track) {
                        "Voiceover" -> voiceVolume
                        "SFX" -> sfxVolume
                        else -> audioVolume * (if (duck) 0.28f else 1f)
                    }.coerceIn(0f, 1f)
                    mp.setVolume(volume, volume)
                    val pitch = toolSettings.optInt("audio.pitch", 0)
                    runCatching { mp.playbackParams = PlaybackParams().setPitch(Math.pow(2.0, pitch / 12.0).toFloat()) }
                    val startOffset = when (track) { "Voiceover" -> voiceStartMs; "SFX" -> sfxStartMs; else -> audioStartMs }
                    syncAudioPlayer(mp, startOffset, track != "Music")
                }
                setOnErrorListener { _, _, _ ->
                    announce("$track audio could not be played.")
                    true
                }
                prepareAsync()
            }
            when (track) {
                "Voiceover" -> { voicePlayer?.release(); voicePlayer = player }
                "SFX" -> { sfxPlayer?.release(); sfxPlayer = player }
                else -> { audioPlayer?.release(); audioPlayer = player }
            }
        }.onFailure { announce("$track audio could not be opened.") }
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
        if (backgroundRemovalInProgress || isFinishing || isDestroyed) return
        backgroundRemovalInProgress = true
        announce("AI background removal started")
        try {
            backgroundRemovalExecutor.execute {
                val source = runCatching {
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    contentResolver.openInputStream(Uri.parse(rawUri))?.use { BitmapFactory.decodeStream(it, null, bounds) }
                    var sample = 1
                    while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 1280) sample *= 2
                    contentResolver.openInputStream(Uri.parse(rawUri))?.use {
                        BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
                    }
                }.getOrNull()
                runOnUiThread {
                    if (isFinishing || isDestroyed) {
                        source?.recycle()
                        return@runOnUiThread
                    }
                    if (source == null) {
                        backgroundRemovalInProgress = false
                        pendingExportAfterBackgroundRemoval = false
                        announce("Could not read the overlay image for background removal")
                        return@runOnUiThread
                    }
                    selfieSegmenter.process(InputImage.fromBitmap(source, 0))
                        .addOnSuccessListener { mask ->
                            if (backgroundRemovalExecutor.isShutdown) {
                                source.recycle()
                                return@addOnSuccessListener
                            }
                            runCatching {
                                backgroundRemovalExecutor.execute {
                                    val processed = runCatching {
                                        val maskBuffer = mask.buffer.duplicate().order(ByteOrder.nativeOrder())
                                        val maskWidth = mask.width.coerceAtLeast(1)
                                        val maskHeight = mask.height.coerceAtLeast(1)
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
                                    }.getOrNull()
                                    source.recycle()
                                    runOnUiThread {
                                        if (isFinishing || isDestroyed) {
                                            processed?.recycle()
                                            return@runOnUiThread
                                        }
                                        backgroundRemovalInProgress = false
                                        if (processed == null) {
                                            pendingExportAfterBackgroundRemoval = false
                                            announce("Background removal failed while processing the image")
                                            return@runOnUiThread
                                        }
                                        backgroundRemovedBitmap?.takeIf { it !== processed }?.recycle()
                                        backgroundRemovedBitmap = processed
                                        backgroundRemovalUri = rawUri
                                        updatePreviewOverlays()
                                        announce("AI background removal completed")
                                        if (pendingExportAfterBackgroundRemoval) {
                                            pendingExportAfterBackgroundRemoval = false
                                            exportProject()
                                        }
                                    }
                                }
                            }.onFailure { error ->
                                source.recycle()
                                backgroundRemovalInProgress = false
                                pendingExportAfterBackgroundRemoval = false
                                announce("Background removal failed: " + (error.message ?: "unknown error"))
                            }
                        }
                        .addOnFailureListener { error ->
                            source.recycle()
                            backgroundRemovalInProgress = false
                            pendingExportAfterBackgroundRemoval = false
                            announce("Background removal failed: " + (error.message ?: "unknown error"))
                        }
                }
            }
        } catch (error: Exception) {
            backgroundRemovalInProgress = false
            pendingExportAfterBackgroundRemoval = false
            announce("Background removal failed: " + (error.message ?: "unknown error"))
        }
    }

    private fun addPreviewOverlays() {
        flashOverlay = null
        shakeAnimator?.cancel();shakeAnimator=null
        if(fxPreset=="Shake"&&canvasContainer!=null){shakeAnimator=ObjectAnimator.ofFloat(canvasContainer,View.TRANSLATION_X,-dp(4).toFloat(),dp(4).toFloat()).apply{duration=90;repeatMode=android.animation.ValueAnimator.REVERSE;repeatCount=android.animation.ValueAnimator.INFINITE;start()}}
        if(Build.VERSION.SDK_INT>=31){val bgBlur=when(toolSettings.optString("ratio.canvas_background","")){"Blur Low"->3f;"Blur Medium"->7f;"Blur High"->12f;else->0f};val radius=if(fxPreset=="Blur")maxOf(7f,bgBlur)else bgBlur;canvasContainer?.setRenderEffect(if(radius>0f)RenderEffect.createBlurEffect(radius,radius,Shader.TileMode.CLAMP)else null)}
        overlayUri?.let { raw ->
            val overlayType=contentResolver.getType(Uri.parse(raw))?: ""
            if(overlayType.startsWith("video/")){
                val pip=VideoView(this).apply{setVideoURI(Uri.parse(raw));alpha=toolSettings.optInt("overlay.opacity",100).coerceIn(0,100)/100f;setOnPreparedListener{it.isLooping=true;it.setVolume(0f,0f);start()};contentDescription="Picture in picture video overlay"}
                overlayVideoView=pip;(canvasContainer?:preview).addView(pip,FrameLayout.LayoutParams(dp(140),dp(140),Gravity.TOP or Gravity.END))
            }else{
            val removeBg = toolSettings.optBoolean("overlay.remove_background", false)
            val bitmap = if (removeBg && backgroundRemovalUri == raw) backgroundRemovedBitmap else runCatching { contentResolver.openInputStream(Uri.parse(raw))?.use { android.graphics.BitmapFactory.decodeStream(it,null,android.graphics.BitmapFactory.Options().apply{inSampleSize=4}) } }.getOrNull()
            if (removeBg && backgroundRemovedBitmap == null) ensureBackgroundRemoved(raw)
            if(bitmap!=null && !(processedPreviewView != null && toolSettings.optString("overlay.blend_mode","Normal") != "Normal")) (canvasContainer ?: preview).addView(ImageView(this).apply {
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
            textDirection=if(toolSettings.optString("text.direction","LTR")=="RTL") View.TEXT_DIRECTION_RTL else View.TEXT_DIRECTION_LTR
            layoutDirection=if(toolSettings.optString("text.direction","LTR")=="RTL") View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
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
        val tint=when(filterPreset){"Warm"->Color.argb((34*intensity/100).coerceAtLeast(0),255,136,0);"Cool"->Color.argb(34*intensity/100,0,102,255);"Mono"->Color.argb(51*intensity/100,0,0,0);"Sepia"->Color.argb(51*intensity/100,165,106,50);else->Color.TRANSPARENT}
        (canvasContainer ?: preview).addView(View(this).apply { setBackgroundColor(tint);alpha=if(fxPreset=="Warm Glow") .12f else 1f;isClickable=false },FrameLayout.LayoutParams(-1,-1))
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
            override fun onDraw(canvas: Canvas) {
                val radius = maxOf(width, height) * 0.72f
                paint.shader = RadialGradient(
                    width / 2f, height / 2f, radius,
                    intArrayOf(0x00000000, 0x99000000.toInt()),
                    floatArrayOf(0.52f, 1f), Shader.TileMode.CLAMP
                )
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
        canvasContainer?.layoutParams = FrameLayout.LayoutParams(canvasW, canvasH, Gravity.CENTER)
    }

    private fun updatePreviewOverlays() {
        if(!::preview.isInitialized)return
        val target = canvasContainer ?: preview
        target.removeAllViews()
        overlayVideoView?.stopPlayback();overlayVideoView=null
        videoView?.let { (it.parent as? ViewGroup)?.removeView(it);target.addView(it,FrameLayout.LayoutParams(-1,-1)) }
        if (processedPreviewView != null) target.addView(processedPreviewView, FrameLayout.LayoutParams(-1, -1))
        else if (videoView == null) imagePreviewView?.let { target.addView(it, FrameLayout.LayoutParams(-1, -1)) }
        addPreviewOverlays()
        applyAspectRatio()
        preview.contentDescription="Video preview. Ratio "+aspectRatio+". Filter "+filterPreset+". Effect "+fxPreset
    }

    private fun hasAudioTrack(uri: Uri): Boolean {
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(this, uri, null)
            (0 until extractor.trackCount).any { index ->
                extractor.getTrackFormat(index).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            }
        } catch (_: Exception) {
            false
        } finally {
            runCatching { extractor.release() }
        }
    }

    private fun createSilenceWav(durationMs: Long): File {
        val safeDuration = durationMs.coerceIn(1L, 6L * 60L * 60L * 1000L)
        val directory = File(filesDir, "exports").apply { mkdirs() }
        val file = File(directory, "silence-${safeDuration}.wav")
        if (file.exists() && file.length() > 44L) return file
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
        file.outputStream().buffered().use { out ->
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
        return file
    }

    private fun appendProcessedVideoFrames(
        uri: Uri,
        startMs: Long,
        endMs: Long,
        reverse: Boolean,
        blendMode: String,
        overlay: Bitmap?,
        overlayOpacity: Int,
        frameEffects: List<Effect>,
        playbackSpeed: Float,
        output: MutableList<EditedMediaItem>
    ) {
        val retriever = MediaMetadataRetriever()
        val frameDirectory = File(cacheDir, "processed_export_frames").apply { mkdirs() }
        try {
            retriever.setDataSource(this, uri)
            val stepMs = 100L
            val frameTimes = mutableListOf<Long>()
            var time = startMs
            while (time < endMs) {
                frameTimes.add(time)
                time += stepMs
            }
            if (frameTimes.isEmpty()) frameTimes.add(startMs)
            if (reverse) frameTimes.reverse()
            val blend = when (blendMode) {
                "Screen" -> PorterDuff.Mode.SCREEN
                "Overlay" -> PorterDuff.Mode.OVERLAY
                "Multiply" -> PorterDuff.Mode.MULTIPLY
                else -> null
            }
            frameTimes.forEachIndexed { index, timestamp ->
                val frame = retriever.getFrameAtTime(timestamp * 1000L, MediaMetadataRetriever.OPTION_CLOSEST)
                    ?: throw IllegalStateException("Could not decode a video frame for reverse/blend export.")
                try {
                    if (overlay != null && blend != null) {
                        val targetWidth = (frame.width * 0.45f).toInt().coerceAtLeast(1)
                        val targetHeight = (frame.height * 0.45f).toInt().coerceAtLeast(1)
                        val overlayBitmap = Bitmap.createScaledBitmap(overlay, targetWidth, targetHeight, true)
                        try {
                            val centerX = frame.width * 0.65f
                            val centerY = frame.height * 0.65f
                            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                alpha = overlayOpacity.coerceIn(0, 100) * 255 / 100
                                xfermode = PorterDuffXfermode(blend)
                            }
                            Canvas(frame).drawBitmap(overlayBitmap, centerX - targetWidth / 2f, centerY - targetHeight / 2f, paint)
                            paint.xfermode = null
                        } finally {
                            if (overlayBitmap !== overlay) overlayBitmap.recycle()
                        }
                    }
                    val frameFile = File(frameDirectory, "clip_${uri.hashCode()}_${startMs}_${endMs}_frame_${index.toString().padStart(6, '0')}.jpg")
                    FileOutputStream(frameFile).use { stream ->
                        if (!frame.compress(Bitmap.CompressFormat.JPEG, 88, stream)) {
                            throw IllegalStateException("Could not write a processed video frame.")
                        }
                    }
                    val frameDurationMs = (stepMs / playbackSpeed.coerceIn(0.2f, 8f)).toLong().coerceAtLeast(1L)
                    val imageItem = MediaItem.Builder()
                        .setUri(Uri.fromFile(frameFile))
                        .setImageDurationMs(frameDurationMs)
                        .build()
                    output.add(
                        EditedMediaItem.Builder(imageItem)
                            .setFrameRate(exportFrameRate)
                            .setRemoveAudio(true)
                            .setEffects(Effects(emptyList(), frameEffects))
                            .build()
                    )
                } finally {
                    frame.recycle()
                }
            }
        } finally {
            retriever.release()
        }
    }

    private fun cleanupIncompleteExports() {
        if (ExportCoordinator.transformer != null) return
        runCatching { File(cacheDir, "processed_export_frames").deleteRecursively() }
        runCatching { File(filesDir, "exports").listFiles()?.filter { it.isFile }?.forEach { it.delete() } }
        if (Build.VERSION.SDK_INT >= 29) runCatching {
            val collection = MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            val projection = arrayOf(MediaStore.Video.Media._ID)
            val selection = "${MediaStore.Video.Media.IS_PENDING}=1 AND ${MediaStore.Video.Media.RELATIVE_PATH}=?"
            contentResolver.query(collection, projection, selection, arrayOf("Movies/VisionCraftStudio/"), null)?.use { cursor ->
                val idColumn = cursor.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
                while (cursor.moveToNext()) contentResolver.delete(Uri.withAppendedPath(collection, cursor.getLong(idColumn).toString()), null, null)
            }
        }
    }

    private fun showExportSettings() {
        if (isExporting || activeTransformer != null || ExportCoordinator.isExporting || ExportCoordinator.transformer != null) { announce("An export is already running."); return }
        val panel = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(12), dp(20), dp(12)); setBackgroundColor(Color.BLACK) }
        val summary = TextView(this).apply { setTextColor(Color.WHITE); textSize = 13f; contentDescription = "Estimated MP4 file size and encoding summary" }
        fun estimateBytes(): Long {
            val sources = previewMediaUris.ifEmpty { intent.getStringArrayListExtra(EXTRA_MEDIA_URIS).orEmpty().map { Uri.parse(it) } }
            val firstVideoIndex = sources.indexOfFirst { (contentResolver.getType(it) ?: "").startsWith("video/") }
            val speed = playbackSpeed.coerceIn(0.2f, 8f)
            val durations = sources.mapIndexed { index, uri ->
                val fullDuration = mediaDurationMs(uri).coerceAtLeast(1L)
                val trim = clipTrims[uri.toString()]
                val start = (trim?.startMs?.toLong() ?: if (index == firstVideoIndex) trimStartMs.toLong() else 0L)
                    .coerceIn(0L, fullDuration - 1L)
                val requestedEnd = trim?.endMs?.takeIf { it > 0 }?.toLong()
                    ?: if (index == firstVideoIndex && trimEndMs > start) trimEndMs.toLong() else fullDuration
                val end = requestedEnd.coerceIn(start + 1L, fullDuration)
                ((end - start) / speed).toLong().coerceAtLeast(1L)
            }
            return ExportSizing.estimatedOutputBytes(ExportSizing.totalDurationMs(durations), exportBitrate())
        }
        fun refreshSummary() { val bytes = estimateBytes(); summary.text = "Estimated size: ${String.format(java.util.Locale.US, "%.1f", bytes / 1048576f)} MB\\nMP4 · $exportCodec · AAC audio · ${String.format(java.util.Locale.US, "%.1f", exportBitrate() / 1_000_000f)} Mbps · $exportFrameRate fps · $exportQuality" }
        fun optionRow(title: String, values: List<String>, selected: () -> String, choose: (String) -> Unit) {
            panel.addView(TextView(this).apply { text = title; setTextColor(Color.LTGRAY); textSize = 13f; setPadding(0, dp(10), 0, dp(4)) })
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            values.forEach { value -> row.addView(Button(this@EditorActivity).apply { text = if (selected() == value) "✓ $value" else value; isAllCaps = false; minHeight = dp(48); minWidth = dp(48); contentDescription = "$title: $value"; setTextColor(Color.WHITE); setBackgroundColor(if (selected() == value) 0xff303039.toInt() else 0xff17171c.toInt()); setOnClickListener { choose(value); for (i in 0 until row.childCount) (row.getChildAt(i) as Button).text = if (values[i] == selected()) "✓ ${values[i]}" else values[i]; refreshSummary() } }, LinearLayout.LayoutParams(0, dp(48), 1f)) }
            panel.addView(row)
        }
        var settingsDialog: AlertDialog? = null
        optionRow("Resolution", listOf("720p", "1080p", "4K"), { exportResolution }) { exportResolution = it; exportBitrateOverride = 0; preferSoftwareEncoder = false }
        optionRow("Frame rate", listOf("24fps", "30fps", "60fps"), { "${exportFrameRate}fps" }) { exportFrameRate = it.removeSuffix("fps").toInt(); exportBitrateOverride = 0; preferSoftwareEncoder = false }
        optionRow("Quality", listOf("Standard", "High", "Max"), { exportQuality }) { exportQuality = it; exportBitrateOverride = 0; preferSoftwareEncoder = false }
        optionRow("Codec", listOf("H.264 Compatible", "H.265/HEVC"), { exportCodec }) { exportCodec = it; exportBitrateOverride = 0; preferSoftwareEncoder = false }
        val bitrateRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val bitrateValue = TextView(this).apply { textSize = 15f; setTextColor(Color.WHITE); gravity = Gravity.CENTER; contentDescription = "Custom bitrate" }
        fun refreshBitrateLabel() {
            val mbps = exportBitrate() / 1_000_000f
            bitrateValue.text = String.format(java.util.Locale.US, "%.1f Mbps", mbps)
            bitrateValue.contentDescription = "Bitrate ${String.format(java.util.Locale.US, "%.1f", mbps)} megabits per second"
        }
        bitrateRow.addView(button("+1 Mbps", "Increase export bitrate by one megabit per second") {
            exportBitrateOverride = (exportBitrate() + 1_000_000).coerceAtMost(50_000_000)
            refreshBitrateLabel(); refreshSummary(); announce(bitrateValue.contentDescription.toString())
        }, LinearLayout.LayoutParams(0, dp(52), 1f))
        bitrateRow.addView(bitrateValue, LinearLayout.LayoutParams(0, dp(52), 1f))
        bitrateRow.addView(button("−1 Mbps", "Decrease export bitrate by one megabit per second") {
            exportBitrateOverride = (exportBitrate() - 1_000_000).coerceAtLeast(1_000_000)
            refreshBitrateLabel(); refreshSummary(); announce(bitrateValue.contentDescription.toString())
        }, LinearLayout.LayoutParams(0, dp(52), 1f))
        panel.addView(label("Custom bitrate", 13, Color.LTGRAY), lp(-1, dp(32)))
        panel.addView(bitrateRow, lp(-1, dp(52)))
        refreshBitrateLabel()
        refreshSummary(); panel.addView(summary, lp(-1, dp(72)))
        panel.addView(label("Advanced", 13, Color.LTGRAY), lp(-1, dp(48)))
        panel.addView(button("Test Export (2s)", "Run a two-second H.264 encoder self-test on this device") {
            settingsDialog?.dismiss()
            runEncoderSelfTest()
        }, lp(-1, dp(52)))
        panel.addView(button("Share last crash log", "Share the most recent app or export crash diagnostic") {
            shareExportDiagnostic()
        }, lp(-1, dp(48)))
        val dialog = AlertDialog.Builder(this).setTitle("Export settings").setView(panel).setNegativeButton("Cancel", null).setPositiveButton("Export", null).create()
        settingsDialog = dialog
        dialog.setOnShowListener { dialog.window?.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.BLACK)); dialog.getButton(AlertDialog.BUTTON_POSITIVE).apply { setTextColor(Color.BLACK); setBackgroundColor(Color.WHITE); minHeight = dp(48); contentDescription = "Start video export"; setOnClickListener { saveDraft(); dialog.dismiss(); exportProject() } }; dialog.getButton(AlertDialog.BUTTON_NEGATIVE).apply { setTextColor(Color.WHITE); minHeight = dp(48) } }
        dialog.show()
    }
    private fun exportBitrate(): Int {
        if (exportBitrateOverride > 0) return exportBitrateOverride
        val base = when (exportResolution) {
            "720p" -> when (exportQuality) { "Standard" -> 3_500_000; "High" -> 6_500_000; else -> 10_000_000 }
            "4K" -> when (exportQuality) { "Standard" -> 20_000_000; "High" -> 35_000_000; else -> 50_000_000 }
            else -> when (exportQuality) { "Standard" -> 6_000_000; "High" -> 12_000_000; else -> 18_000_000 }
        }
        return if (exportResolution == "1080p" && exportFrameRate == 60) (base * 1.35f).toInt() else base
    }
    private fun exportEta(progress: Int): String { if (progress <= 0 || exportStartedAtMs <= 0L) return "calculating ETA"; val elapsed = System.currentTimeMillis() - exportStartedAtMs; val remaining = (elapsed.toDouble() * (100 - progress) / progress).toLong().coerceAtLeast(0L); return "${remaining / 60000}m ${(remaining / 1000) % 60}s remaining" }
    private fun shareExportDiagnostic() {
        val file = ExportDiagnostics.lastLog(this)
        if (!file.exists() || file.length() == 0L) {
            Toast.makeText(this, "No crash diagnostic has been recorded yet.", Toast.LENGTH_LONG).show()
            return
        }
        runCatching {
            val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, "Vision Craft Studio crash diagnostic")
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(send, "Share crash diagnostic"))
        }.onFailure {
            Toast.makeText(this, it.message ?: "Could not share crash log.", Toast.LENGTH_LONG).show()
        }
    }

    private fun runEncoderSelfTest() {
        if (isExporting || activeTransformer != null || ExportCoordinator.isExporting) {
            announce("An export is already running.")
            return
        }
        if (!ExportCoordinator.tryBegin()) return
        val testImage = File(cacheDir, "vcs-encoder-self-test.png")
        val output = File(filesDir, "exports/encoder-self-test.mp4")
        try {
            check(Looper.myLooper() == Looper.getMainLooper()) { "Media3 self-test must run on the main looper." }
            output.parentFile?.mkdirs()
            val bitmap = Bitmap.createBitmap(320, 568, Bitmap.Config.ARGB_8888)
            try {
                Canvas(bitmap).drawColor(Color.BLACK)
                testImage.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            } finally { bitmap.recycle() }
            output.delete()
            val imageItem = MediaItem.Builder()
                .setUri(Uri.fromFile(testImage))
                .setImageDurationMs(2_000L)
                .build()
            val editedItem = EditedMediaItem.Builder(imageItem)
                .setFrameRate(30)
                .setRemoveAudio(true)
                .build()
            val composition = Composition.Builder(EditedMediaItemSequence.Builder(editedItem).build()).build()
            val progress = ProgressDialog(this).apply {
                setTitle("Encoder self-test")
                setMessage("Rendering a 2-second test clip…")
                setProgressStyle(ProgressDialog.STYLE_SPINNER)
                setCancelable(false)
                setButton(android.content.DialogInterface.BUTTON_NEGATIVE, "Cancel") { _, _ ->
                    ExportCoordinator.requestCancel()
                    activeTransformer?.cancel()
                    setMessage("Cancelling encoder test…")
                }
                show()
            }
            ExportDiagnostics.setExportContext(this, "Export settings: encoder self-test, 320x568, 30fps, H.264, duration=2000ms")
            releasePreviewDecodersForExport()
            val listener = object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                    try {
                        val valid = output.exists() && output.length() > 0L
                        activeTransformer = null
                        ExportCoordinator.finish()
                        ExportService.finish(applicationContext)
                        restorePreviewDecodersAfterExport()
                        progress.dismiss()
                        testImage.delete()
                        output.delete()
                        if (valid) {
                            announce("Encoder self-test passed.")
                            AlertDialog.Builder(this@EditorActivity).setTitle("Encoder test passed")
                                .setMessage("The device completed a 2-second H.264 test export.")
                                .setPositiveButton("OK", null).show()
                        } else {
                            val failure = IllegalStateException("Encoder self-test completed without a non-empty MP4 file.")
                            ExportDiagnostics.write(this@EditorActivity, "ENCODER SELF-TEST OUTPUT", failure)
                            showExportErrorSheet("Encoder test failed", failure.message ?: "Empty test output.")
                        }
                    } catch (failure: Throwable) {
                        runCatching { ExportDiagnostics.write(this@EditorActivity, "ENCODER SELF-TEST CALLBACK", failure) }
                        activeTransformer = null; ExportCoordinator.finish(); ExportService.finish(applicationContext)
                        restorePreviewDecodersAfterExport(); progress.dismiss(); testImage.delete(); output.delete()
                        showExportErrorSheet("Encoder test failed", failure.message ?: failure.javaClass.simpleName)
                    }
                }
                override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                    try {
                        val wasCancelled = ExportCoordinator.cancellationRequested
                        runCatching { ExportDiagnostics.write(this@EditorActivity, "ENCODER SELF-TEST", exportException) }
                        activeTransformer = null; ExportCoordinator.finish(); ExportService.finish(applicationContext)
                        restorePreviewDecodersAfterExport(); progress.dismiss(); testImage.delete(); output.delete()
                        if (wasCancelled) announce("Encoder self-test cancelled.")
                        else showExportErrorSheet("Encoder test failed", userFacingExportFailure(exportException))
                    } catch (failure: Throwable) {
                        runCatching { ExportDiagnostics.write(this@EditorActivity, "ENCODER SELF-TEST ERROR CALLBACK", failure) }
                        activeTransformer = null; ExportCoordinator.finish(); ExportService.finish(applicationContext)
                        restorePreviewDecodersAfterExport()
                        showExportErrorSheet("Encoder test error handler failed", userFacingExportFailure(failure))
                    }
                }
            }
            val transformer = Transformer.Builder(this)
                .setVideoMimeType(MimeTypes.VIDEO_H264)
                .setAudioMimeType(MimeTypes.AUDIO_AAC)
                .addListener(listener)
                .build()
            activeTransformer = transformer
            ExportCoordinator.transformer = transformer
            ExportService.start(this)
            transformer.start(composition, output.absolutePath)
        } catch (failure: Throwable) {
            runCatching { ExportDiagnostics.write(this, "ENCODER SELF-TEST START", failure) }
            activeTransformer = null; ExportCoordinator.finish(); ExportService.finish(applicationContext)
            restorePreviewDecodersAfterExport(); testImage.delete(); output.delete()
            showExportErrorSheet("Encoder test could not start", userFacingExportFailure(failure))
        }
    }

    private fun showExportLog() {
        val file = ExportDiagnostics.lastLog(this)
        val content = runCatching { if (file.exists()) file.readText() else "No export diagnostic log is available." }
            .getOrElse { "Could not read export log: ${it.message}" }
        val textView = TextView(this).apply {
            text = content; textSize = 12f; setTextColor(Color.WHITE); setPadding(dp(12), dp(12), dp(12), dp(12)); setTextIsSelectable(true)
        }
        val scroll = ScrollView(this).apply { addView(textView); isFillViewport = true }
        AlertDialog.Builder(this).setTitle("Export Error Log").setView(scroll)
            .setPositiveButton("Close", null).show()
            .window?.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(0xff000000.toInt()))
    }

    private fun copyExportLog() {
        val file = ExportDiagnostics.lastLog(this)
        val content = runCatching { if (file.exists()) file.readText() else "No export diagnostic log is available." }.getOrElse { it.toString() }
        val clipboard = getSystemService(android.content.ClipboardManager::class.java)
        clipboard?.setPrimaryClip(android.content.ClipData.newPlainText("Vision Craft Studio export log", content))
        announce("Export error log copied to clipboard.")
        Toast.makeText(this, "Export log copied.", Toast.LENGTH_SHORT).show()
    }

    private fun userFacingExportFailure(error: Throwable): String {
        val raw = error.message.orEmpty()
        val detail = raw.take(350)
        return when {
            error is OutOfMemoryError -> "Not enough memory to prepare or encode this project. Close other apps, then retry at 720p Safe Mode."
            error is SecurityException -> "A selected clip or audio file is no longer accessible. Re-import that media and try again."
            raw.contains("no space", true) || raw.contains("storage", true) ->
                "Not enough free storage to finish the export. Free space and retry. Details: ${detail}"
            raw.contains("decoder", true) || raw.contains("decode", true) ->
                "The device could not decode one of the selected clips. Re-import or replace the affected clip. Details: ${detail}"
            raw.contains("codec", true) || raw.contains("encoder", true) ->
                "The device video encoder could not process the selected settings. Retry with H.264 Safe Mode. Details: ${detail}"
            raw.isNotBlank() -> detail
            else -> "Export failed (${error.javaClass.simpleName}). Open or copy the error log for details."
        }
    }

    private fun showExportErrorSheet(title: String, reason: String) {
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(12))
            setBackgroundColor(Color.BLACK)
        }
        panel.addView(TextView(this).apply {
            text = reason; textSize = 14f; setTextColor(Color.WHITE); contentDescription = reason
        }, lp(-1, -2))
        val dialog = AlertDialog.Builder(this).setTitle(title).setView(panel).setNegativeButton("Close", null).create()
        panel.addView(button("Retry 1080p · 30fps · H.264 (8 Mbps)", "Retry export using 1080p, 30 frames per second and 8 megabits per second") {
            dialog.dismiss()
            exportResolution = "1080p"; exportFrameRate = 30; exportQuality = "Standard"; exportCodec = "H.264 Compatible"; exportBitrateOverride = 8_000_000; preferSoftwareEncoder = false
            saveDraft(); exportProject()
        }, lp(-1, dp(52)))
        panel.addView(button("Retry Safe Mode · 720p · 4 Mbps", "Retry export using 720p, 30 frames per second, 4 megabits per second and prefer software H.264 encoder when available") {
            dialog.dismiss()
            exportResolution = "720p"; exportFrameRate = 30; exportQuality = "Standard"; exportCodec = "H.264 Compatible"; exportBitrateOverride = 4_000_000; preferSoftwareEncoder = true
            saveDraft(); exportProject()
        }, lp(-1, dp(52)))
        panel.addView(button("View Error Log", "View the full export diagnostic log") { showExportLog() }, lp(-1, dp(52)))
        panel.addView(button("Copy Log to Clipboard", "Copy the full export diagnostic log") { copyExportLog() }, lp(-1, dp(52)))
        dialog.setOnShowListener { dialog.window?.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.BLACK)) }
        dialog.show()
        dialog.window?.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.BLACK))
        announce(reason)
    }

    private var exportBitrateOverride = 0
    private var previewDecodersReleasedForExport = false

    private fun releasePreviewDecodersForExport() {
        abandonPreviewAudioFocus()
        previewPlaying = false
        playbackHandler.removeCallbacks(playbackTicker)
        videoView?.let { runCatching { it.pause(); it.stopPlayback() } }
        videoView = null
        videoPlayer?.let { runCatching { it.stop(); it.release() } }
        videoPlayer = null
        overlayVideoView?.let { runCatching { it.pause(); it.stopPlayback() } }
        overlayVideoView = null
        audioPlayer?.let { runCatching { it.stop(); it.release() } }
        audioPlayer = null
        voicePlayer?.let { runCatching { it.stop(); it.release() } }
        voicePlayer = null
        sfxPlayer?.let { runCatching { it.stop(); it.release() } }
        sfxPlayer = null
        previewDecodersReleasedForExport = true
    }

    private fun restorePreviewDecodersAfterExport() {
        if (!previewDecodersReleasedForExport) return
        previewDecodersReleasedForExport = false
        if (isFinishing || isDestroyed || previewMediaUris.isEmpty()) return
        runCatching { displayPreviewMedia(currentPreviewIndex.coerceIn(0, previewMediaUris.lastIndex), false) }
        audioUri?.let { runCatching { prepareAudioTrack(Uri.parse(it), "Music") } }
        voiceUri?.let { runCatching { prepareAudioTrack(Uri.parse(it), "Voiceover") } }
        sfxUri?.let { runCatching { prepareAudioTrack(Uri.parse(it), "SFX") } }
    }

    private fun dismissExportPreparationDialog() {
        runCatching { exportPreparationDialog?.dismiss() }
        exportPreparationDialog = null
    }

    private fun exportProject() {
        try {
        if (!exportMetadataReady) {
            if (exportMetadataPreparing) {
                announce("Export preparation is already running.")
                return
            }
            val rawUris = if (previewMediaUris.isNotEmpty()) previewMediaUris.map { it.toString() }
                else intent.getStringArrayListExtra(EXTRA_MEDIA_URIS).orEmpty()
            exportMetadataPreparing = true
            exportAudioTrackCache.clear()
            val preparingDialog = ProgressDialog(this).apply {
                setTitle("Preparing export")
                setMessage("Checking selected clips and reading media information…")
                setProgressStyle(ProgressDialog.STYLE_SPINNER)
                setCancelable(false)
                show()
            }
            exportPreparationDialog = preparingDialog
            ExportDiagnostics.setExportContext(this, 
                "Export settings: preflight, resolution=$exportResolution, fps=$exportFrameRate, codec=$exportCodec, bitrate=${exportBitrate()}, clipCount=${rawUris.size}"
            )
            exportMetadataExecutor.execute {
                val durations = mutableMapOf<String, Long>()
                val audioTracks = mutableMapOf<String, Boolean>()
                var failure: Throwable? = null
                try {
                    rawUris.forEachIndexed { index, raw ->
                        val uri = Uri.parse(raw)
                        val type = contentResolver.getType(uri) ?: throw IllegalStateException("Clip ${index + 1} has no readable media type.")
                        if (!type.startsWith("video/") && !type.startsWith("image/")) {
                            throw IllegalStateException("Clip ${index + 1} is not a supported video or image.")
                        }
                        contentResolver.openAssetFileDescriptor(uri, "r")?.use { descriptor ->
                            if (descriptor.length == 0L) throw IllegalStateException("Clip ${index + 1} is empty.")
                        } ?: throw IllegalStateException("Clip ${index + 1} is no longer accessible.")
                        durations[raw] = mediaDurationMs(uri)
                        if (type.startsWith("video/")) audioTracks[raw] = hasAudioTrack(uri)
                    }
                    listOfNotNull(audioUri, voiceUri, sfxUri).distinct().forEach { raw ->
                        val audioContentUri = Uri.parse(raw)
                        contentResolver.openAssetFileDescriptor(audioContentUri, "r")?.use { }
                            ?: throw SecurityException("Selected audio file is no longer accessible.")
                        audioTracks[raw] = hasAudioTrack(audioContentUri)
                    }
                    overlayUri?.let { raw ->
                        val uri = Uri.parse(raw)
                        if ((contentResolver.getType(uri) ?: "").startsWith("video/")) {
                            contentResolver.openAssetFileDescriptor(uri, "r")?.use { }
                                ?: throw IllegalStateException("Video overlay is no longer accessible.")
                            durations[raw] = mediaDurationMs(uri)
                        }
                    }
                } catch (problem: Throwable) {
                    failure = problem
                }
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    exportMetadataPreparing = false
                    if (failure != null) {
                        dismissExportPreparationDialog()
                        runCatching { ExportDiagnostics.write(this, "EXPORT MEDIA PREFLIGHT", failure!!) }
                        showExportErrorSheet("Export preflight failed", userFacingExportFailure(failure!!))
                        return@runOnUiThread
                    }
                    mediaDurationCache.putAll(durations)
                    exportAudioTrackCache.putAll(audioTracks)
                    exportMetadataReady = true
                    exportProject()
                }
            }
            return
        }
            exportProjectInternal()
        } catch (error: Throwable) {
            runCatching { ExportDiagnostics.write(this, "EXPORT PREPARATION", error) }
            exportMetadataPreparing = false
            runCatching { exportPreparationDialog?.dismiss() }
            exportPreparationDialog = null
            isExporting = false
            runCatching { activeTransformer?.cancel() }
            activeTransformer = null
            ExportCoordinator.finish()
            restorePreviewDecodersAfterExport()
            window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            ExportService.finish(applicationContext)
            exportProgressHandler.removeCallbacks(exportProgressTask)
            runCatching { exportDialog?.dismiss() }
            exportDialog = null
            exportProgressBar = null
            exportProgressLabel = null
            exportPreviewBitmap?.let { if (!it.isRecycled) it.recycle() }
            exportPreviewBitmap = null
            runCatching { cleanupIncompleteExports() }
            showExportErrorSheet("Export could not be prepared", userFacingExportFailure(error))
        }
    }

    private fun exportProjectInternal() {
        if (isExporting || activeTransformer != null) { dismissExportPreparationDialog(); announce("An export is already running."); return }
        val backgroundUri = overlayUri
        if (backgroundUri != null && toolSettings.optBoolean("overlay.remove_background", false) && contentResolver.getType(Uri.parse(backgroundUri))?.startsWith("image/") == true && (backgroundRemovalUri != backgroundUri || backgroundRemovedBitmap == null)) {
            dismissExportPreparationDialog()
            pendingExportAfterBackgroundRemoval = true
            ensureBackgroundRemoved(backgroundUri)
            announce("Export will start after AI background removal finishes")
            return
        }
        exportPreparationDialog?.setMessage("Building video composition and preparing encoder…")
        announce("Building export composition.")
        val uris = if (previewMediaUris.isNotEmpty()) previewMediaUris.map { it.toString() } else intent.getStringArrayListExtra(EXTRA_MEDIA_URIS).orEmpty()
        val mediaSources = uris.filter { raw ->
            val type = contentResolver.getType(Uri.parse(raw)) ?: ""
            type.startsWith("video/") || type.startsWith("image/")
        }
        val sourceVideo = mediaSources.firstOrNull { contentResolver.getType(Uri.parse(it))?.startsWith("video/") == true }
        if (mediaSources.isEmpty()) {
            dismissExportPreparationDialog()
            Toast.makeText(this, "Select at least one video or image before exporting.", Toast.LENGTH_LONG).show()
            announce("No exportable media selected.")
            return
        }
        val firstVideoIndexForEstimate = mediaSources.indexOf(sourceVideo)
        val speedForEstimate = playbackSpeed.coerceIn(0.2f, 8f)
        val estimatedClipDurationsMs = mediaSources.mapIndexed { index, raw ->
            val uri = Uri.parse(raw)
            val sourceDuration = mediaDurationMs(uri).coerceAtLeast(1L)
            val savedTrim = clipTrims[raw]
            val requestedStart = savedTrim?.startMs?.toLong()
                ?: if (index == firstVideoIndexForEstimate) trimStartMs.toLong().coerceAtLeast(0L) else 0L
            val start = requestedStart.coerceIn(0L, sourceDuration - 1L)
            val requestedEnd = savedTrim?.endMs?.takeIf { it > 0 }?.toLong()
                ?: if (index == firstVideoIndexForEstimate && trimEndMs > start) trimEndMs.toLong() else sourceDuration
            val end = requestedEnd.coerceIn(start + 1L, sourceDuration)
            ((end - start) / speedForEstimate).toLong().coerceAtLeast(1L)
        }
        val estimatedDurationMs = ExportSizing.totalDurationMs(estimatedClipDurationsMs)
        val estimatedBytes = ExportSizing.estimatedOutputBytes(estimatedDurationMs, exportBitrate())
        val requiredFreeBytes = if (estimatedBytes > Long.MAX_VALUE / 2L) Long.MAX_VALUE else estimatedBytes * 2L
        val availableBytes = android.os.StatFs(filesDir.absolutePath).availableBytes
        if (!storageWarningConfirmed && availableBytes < requiredFreeBytes) {
            dismissExportPreparationDialog()
            AlertDialog.Builder(this).setTitle("Low storage space").setMessage("Available: ${availableBytes / 1048576L} MB. Required (2x estimate): ${requiredFreeBytes / 1048576L} MB. Estimated export: ${estimatedBytes / 1048576L} MB. Free more space or continue at your own risk.").setNegativeButton("Cancel", null).setPositiveButton("Continue") { _, _ -> storageWarningConfirmed = true; exportProject() }.show()
            return
        }
        if (!ExportCoordinator.tryBegin()) { dismissExportPreparationDialog(); announce("An export is already running."); return }
        exportMetadataReady = false
        ExportDiagnostics.setExportContext(this, 
            "Export settings: resolution=$exportResolution, fps=$exportFrameRate, quality=$exportQuality, codec=$exportCodec, bitrate=${exportBitrate()}, softwareEncoderPreferred=$preferSoftwareEncoder, clips=${mediaSources.size}, estimatedDurationMs=$estimatedDurationMs, estimatedOutputBytes=$estimatedBytes"
        )
        storageWarningConfirmed = false; isExporting = true; exportStartedAtMs = System.currentTimeMillis(); lastAnnouncedExportMilestone = 0
        lastExportProgressAtMs = exportStartedAtMs; lastExportProgressValue = -1; exportStallAlertShown = false; pendingSafeRetry = false
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val outputDirectory = File(filesDir, "exports").apply { mkdirs() }
        outputDirectory.listFiles()?.filter { it.isFile && it.lastModified() < System.currentTimeMillis() - 7L * 24 * 60 * 60 * 1000 }?.forEach { it.delete() }
        val output = File(outputDirectory, "VisionCraft-${System.currentTimeMillis()}.mp4")
        val videoEffects = mutableListOf<Effect>()
        val ratioParts = aspectRatio.split(":")
        val ratio = if (ratioParts.size == 2) (ratioParts[0].toFloatOrNull() ?: 9f) / (ratioParts[1].toFloatOrNull() ?: 16f) else 9f / 16f
        val baseSize = when (exportResolution) { "720p" -> 720; "4K" -> 2160; else -> 1080 }
        val outputDimensions = ExportDimensionCalculator.forAspectRatio(baseSize, ratio)
        val outputWidth = outputDimensions.width
        val outputHeight = outputDimensions.height
        val safeWidth = outputWidth
        val safeHeight = outputHeight
        val selectedVideoMimeType = if (exportCodec == "H.265/HEVC") MimeTypes.VIDEO_H265 else MimeTypes.VIDEO_H264
        val h264Supported = runCatching {
            android.media.MediaCodecList(android.media.MediaCodecList.REGULAR_CODECS).codecInfos.any { codec ->
                codec.isEncoder && codec.supportedTypes.any { it.equals(selectedVideoMimeType, true) } &&
                    runCatching {
                        val caps = codec.getCapabilitiesForType(selectedVideoMimeType).videoCapabilities
                        caps.areSizeAndRateSupported(safeWidth, safeHeight, exportFrameRate.toDouble()) ||
                            caps.areSizeAndRateSupported(safeHeight, safeWidth, exportFrameRate.toDouble())
                    }.getOrDefault(false)
            }
        }.getOrDefault(false)
        if (!h264Supported) {
            val failure = IllegalStateException("No H.264 encoder advertises support for ${safeWidth}x${safeHeight} at ${exportFrameRate}fps.")
            runCatching { ExportDiagnostics.write(this, "EXPORT CODEC PREFLIGHT", failure) }
            isExporting = false; ExportCoordinator.finish()
            dismissExportPreparationDialog()
            window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            AlertDialog.Builder(this).setTitle("Unsupported export preset")
                .setMessage("This device does not report H.264 support for the selected resolution and frame rate.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Retry 720p Safe Mode") { _, _ ->
                    exportResolution = "720p"; exportFrameRate = 30; exportQuality = "Standard"; exportBitrateOverride = 4_000_000; saveDraft(); exportProject()
                }.show()
            announce("Selected export resolution is not supported by this device. Retry 720p Safe Mode.")
            return
        }
        videoEffects.add(Presentation.createForWidthAndHeight(safeWidth, safeHeight, Presentation.LAYOUT_SCALE_TO_FIT))
        videoEffects.add(FrameDropEffect.createDefaultFrameDropEffect(exportFrameRate.toFloat()))
        val sharpenAmount = toolSettings.optInt("adjust.sharpen", 0).coerceIn(0, 100)
        if (sharpenAmount > 0) videoEffects.add(SharpenEffect(sharpenAmount / 100f))
        val filterName = toolSettings.optString("filter.filter", filterPreset)
        val filterStrength = toolSettings.optInt("filter.intensity", 100).coerceIn(0, 100) / 100f
        if (filterName == "B&W" && filterStrength > 0f) videoEffects.add(HslAdjustment.Builder().adjustSaturation(-100f * filterStrength).build())
        if (filterName == "Vivid" && filterStrength > 0f) videoEffects.add(HslAdjustment.Builder().adjustSaturation(35f * filterStrength).build())
        if (fxPreset == "Blur") videoEffects.add(GaussianBlur(12f))
        if (contrast != 100 || saturation != 100 || brightness != 0) {
            videoEffects.add(HslAdjustment.Builder()
                .adjustSaturation((saturation - 100).coerceIn(-100, 100).toFloat())
                .adjustLightness(brightness.coerceIn(-100, 100).toFloat()).build())
            if (contrast != 100) videoEffects.add(Contrast(((contrast - 100) / 100f).coerceIn(-1f, 1f)))
        }

        val overlayBlendMode = toolSettings.optString("overlay.blend_mode", "Normal")
        val overlays = mutableListOf<androidx.media3.effect.TextureOverlay>()
        val stickerText = when (toolSettings.optString("overlay.sticker", "None")) { "Star" -> "⭐"; "Heart" -> "❤️"; "Fire" -> "🔥"; "Sparkle" -> "✨"; else -> "" }
        if (stickerText.isNotEmpty()) {
            val stickerBitmap = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888)
            val stickerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 150f; textAlign = Paint.Align.CENTER; color = Color.WHITE }
            Canvas(stickerBitmap).drawText(stickerText, 128f, 178f, stickerPaint)
            val stickerSettings = OverlaySettings.Builder().setScale(0.18f, 0.18f).setOverlayFrameAnchor(0.08f, 0.08f).build()
            overlays.add(BitmapOverlay.createStaticBitmapOverlay(stickerBitmap, stickerSettings))
        }
        overlayUri?.takeIf { overlayBlendMode == "Normal" }?.let { raw ->
            val bitmap = if (toolSettings.optBoolean("overlay.remove_background", false) && backgroundRemovalUri == raw) backgroundRemovedBitmap else runCatching {
                contentResolver.openInputStream(Uri.parse(raw))?.use {
                    android.graphics.BitmapFactory.decodeStream(it, null, android.graphics.BitmapFactory.Options().apply { inSampleSize = 2 })
                }
            }.getOrNull()
            if (bitmap != null) {
                val processed=applyOverlayMask(if(!toolSettings.optBoolean("overlay.remove_background",false) && toolSettings.optBoolean("overlay.chroma_key",false))applyGreenScreenKey(bitmap) else bitmap)
                val settings = OverlaySettings.Builder().setScale(0.45f, 0.45f).setAlphaScale(toolSettings.optInt("overlay.opacity",100).coerceIn(0,100)/100f).setOverlayFrameAnchor(0.65f, 0.65f).build()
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
                    return OverlaySettings.Builder().setAlphaScale(alpha.coerceIn(0f, 1f)).setScale(scale, scale).setOverlayFrameAnchor(anchorX, anchorY).build()
                }
            })
        }
        val tintIntensity=filterStrength
        val tintColor = when (filterName) {
            "Warm", "Cinematic" -> Color.argb((51*tintIntensity).toInt(),255,136,0)
            "Cool" -> Color.argb((51*tintIntensity).toInt(),0,102,255)
            "Vintage" -> Color.argb((51*tintIntensity).toInt(),165,106,50)
            "Teal & Orange" -> Color.argb((38*tintIntensity).toInt(),0,126,128)
            else -> 0
        }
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
            mediaDurationMs(Uri.parse(raw)).takeIf { it > 0L }
        } ?: videoView?.duration?.takeIf { it > 0 }?.toLong() ?: 5000L
        val firstClipStart = if (sourceVideo != null) trimStartMs.coerceAtLeast(0).toLong() else 0L
        val firstClipEnd = if (sourceVideo != null) {
            trimEndMs.takeIf { it > firstClipStart && (firstVideoDuration <= 0 || it <= firstVideoDuration) }?.toLong()
                ?: firstVideoDuration.takeIf { it > firstClipStart } ?: 0L
        } else 5000L
        if (sourceVideo != null && firstClipEnd <= firstClipStart) {
            isExporting = false; ExportCoordinator.finish(); dismissExportPreparationDialog(); this@EditorActivity.window?.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            Toast.makeText(this, "Trim range is invalid. Check Edit settings.", Toast.LENGTH_LONG).show()
            return
        }
        val opacityBitmap = Bitmap.createBitmap(1080, 1920, Bitmap.Config.RGB_565).also { Canvas(it).drawColor(Color.BLACK) }
        val transitionFlashBitmap = Bitmap.createBitmap(1080,1920,Bitmap.Config.RGB_565).also { Canvas(it).drawColor(Color.WHITE) }
        val fxBitmap = if (fxPreset == "Fade" || fxPreset == "Flash") {
            Bitmap.createBitmap(1080, 1920, Bitmap.Config.RGB_565).also { Canvas(it).drawColor(if (fxPreset == "Fade") Color.BLACK else Color.WHITE) }
        } else null
        val processedFramesDirectory = File(cacheDir, "processed_export_frames").apply {
            if (exists()) deleteRecursively()
            mkdirs()
        }
        val reverseClip = toolSettings.optBoolean("edit.reverse_clip", false)
        val overlayBlendBitmap = if (overlayBlendMode != "Normal") overlayUri?.takeIf {
            (contentResolver.getType(Uri.parse(it)) ?: "").startsWith("image/")
        }?.let { raw ->
            val removeBackground = toolSettings.optBoolean("overlay.remove_background", false)
            val decoded = if (removeBackground && backgroundRemovalUri == raw) backgroundRemovedBitmap else runCatching {
                contentResolver.openInputStream(Uri.parse(raw))?.use {
                    BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = 2 })
                }
            }.getOrNull()
            decoded?.let { source ->
                val keyed = if (!removeBackground && toolSettings.optBoolean("overlay.chroma_key", false)) applyGreenScreenKey(source) else source
                applyOverlayMask(keyed)
            }
        } else null
        val videoItems = mutableListOf<EditedMediaItem>()
        val exportCanvasOverlayCache = mutableMapOf<String, androidx.media3.effect.TextureOverlay?>()
        var videoTotalDurationMs = 0L
        var sequenceOffsetMs = 0L
        mediaSources.forEachIndexed { mediaIndex, raw ->
            val uri = Uri.parse(raw)
            val isVideo = contentResolver.getType(uri)?.startsWith("video/") == true
            val useFramePipeline = isVideo && (reverseClip || (overlayBlendBitmap != null && overlayBlendMode != "Normal"))
            val duration = if (isVideo) mediaDurationMs(uri).coerceAtLeast(1L) else imagePreviewDurationMs
            val savedTrim = clipTrims[raw]
            val isFirstVideo = mediaIndex == mediaSources.indexOf(sourceVideo)
            val clipStart = (savedTrim?.startMs?.toLong() ?: if (isFirstVideo) firstClipStart else 0L).coerceIn(0L, duration.coerceAtLeast(2L) - 1L)
            val defaultEnd = if (isFirstVideo) firstClipEnd else duration.coerceAtLeast(1L)
            val clipEnd = (savedTrim?.endMs?.takeIf { it > 0 }?.toLong() ?: defaultEnd).coerceIn(clipStart + 1L, duration.coerceAtLeast(clipStart + 1L))
            val clipTimelineOffset = sequenceOffsetMs
            val clipSplitPoints = clipSplits[raw] ?: if (raw == sourceVideo) splitMarkers else emptyList()
            val splitPoints = if (isVideo) clipSplitPoints.filter { it > clipStart && it < clipEnd }.distinct().sorted() else emptyList()
            val boundaries = (listOf(clipStart) + splitPoints + listOf(clipEnd)).distinct().sorted()
            val hasSourceAudio = isVideo && exportAudioTrackCache.getOrPut(raw) { hasAudioTrack(uri) }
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
                    mediaBuilder.setImageDurationMs(((segmentEnd - segmentStart) / playbackSpeed.coerceIn(0.2f, 8f)).toLong().coerceIn(500L, imagePreviewDurationMs))
                }
                videoTotalDurationMs += if (isVideo) ((segmentEnd - segmentStart) / playbackSpeed.coerceIn(0.2f, 8f)).toLong() else ((segmentEnd - segmentStart) / playbackSpeed.coerceIn(0.2f, 8f)).toLong()
                val segmentEffects = videoEffects.toMutableList()
                val clipAnimationDuration=toolSettings.optInt("edit.animation_duration",500).toLong().coerceAtLeast(100L)
                val clipDurationMs=(segmentEnd-segmentStart).coerceAtLeast(1L)
                val animationIn=toolSettings.optString("edit.animation_in","None")
                val animationOut=toolSettings.optString("edit.animation_out","None")
                val animationCombo=toolSettings.optString("edit.animation_combo","None")
                val transitionClip=toolSettings.optInt("fx.transition_clip",-1)
                val transitionName=toolSettings.optString("fx.transition","None")
                val transitionDuration=(toolSettings.optInt("fx.transition_duration",5)*100L).coerceIn(100L,3000L)
                val transitionOut=transitionClip==mediaIndex&&segmentIndex==boundaries.size-2
                val transitionIn=transitionClip+1==mediaIndex&&segmentIndex==0
                segmentEffects.add(object : MatrixTransformation {
                    override fun getMatrix(presentationTimeUs: Long): Matrix {
                        val localMs=presentationTimeUs/1000L
                        val values = transformAt(clipTimelineOffset + segmentStart + localMs)
                        val inProgress=(localMs.toFloat()/clipAnimationDuration).coerceIn(0f,1f)
                        val outProgress=((clipDurationMs-localMs).toFloat()/clipAnimationDuration).coerceIn(0f,1f)
                        val comboZoom=animationCombo.contains("Zoom")||animationCombo.contains("Pop")
                        val comboSlide=animationCombo.contains("Slide")
                        val zoomIn=animationIn=="Zoom"||animationIn=="Pop"||comboZoom
                        val zoomOut=animationOut=="Zoom"||animationOut=="Pop"
                        val slideIn=animationIn=="Slide"||comboSlide
                        val slideOut=animationOut=="Slide"
                        val zoomFactor=when{zoomIn&&localMs<clipAnimationDuration->0.55f+0.45f*inProgress;zoomOut&&localMs>clipDurationMs-clipAnimationDuration->0.55f+0.45f*outProgress;else->1f}
                        var slideOffset=when{slideIn&&localMs<clipAnimationDuration->(1f-inProgress)*0.35f;slideOut&&localMs>clipDurationMs-clipAnimationDuration->-(1f-outProgress)*0.35f;else->0f}
                        var transitionScale=1f
                        val shakeOffset = if (fxPreset == "Shake") kotlin.math.sin(localMs / 38f) * 0.025f else 0f
                        if(transitionName=="Slide"&&transitionIn&&localMs<transitionDuration)slideOffset+=(1f-localMs.toFloat()/transitionDuration).coerceIn(0f,1f)*0.45f
                        if(transitionName=="Slide"&&transitionOut&&localMs>clipDurationMs-transitionDuration)slideOffset-=(1f-(clipDurationMs-localMs).toFloat()/transitionDuration).coerceIn(0f,1f)*0.45f
                        if(transitionName=="Zoom"&&transitionIn&&localMs<transitionDuration)transitionScale=0.65f+0.35f*(localMs.toFloat()/transitionDuration).coerceIn(0f,1f)
                        if(transitionName=="Zoom"&&transitionOut&&localMs>clipDurationMs-transitionDuration)transitionScale=0.65f+0.35f*((clipDurationMs-localMs).toFloat()/transitionDuration).coerceIn(0f,1f)
                        val transform=toolSettings.optString("edit.transform","None")
                        return Matrix().apply {
                            setScale(values.zoom.coerceIn(10,500)/100f*zoomFactor*transitionScale*(if(transform=="Flip H"||transform=="Mirror")-1f else 1f),values.zoom.coerceIn(10,500)/100f*zoomFactor*transitionScale*(if(transform=="Flip V")-1f else 1f))
                            postRotate(values.rotation.toFloat())
                            postTranslate(values.x/100f+slideOffset+shakeOffset,-values.y/100f)
                        }
                    }
                })
                val canvasBackground = toolSettings.optString("ratio.canvas_background", "Black")
                if (canvasBackground.startsWith("Blur ")) {
                    val sigma = when (canvasBackground) { "Blur Low" -> 5f; "Blur Medium" -> 10f; else -> 16f }
                    val sourceRatio = runCatching {
                        if (isVideo) MediaMetadataRetriever().let { retriever -> try { retriever.setDataSource(this, uri); val w = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toFloatOrNull() ?: 9f; val h = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toFloatOrNull() ?: 16f; w / h } finally { retriever.release() } }
                        else BitmapFactory.Options().let { options -> options.inJustDecodeBounds = true; contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }; if (options.outWidth > 0 && options.outHeight > 0) options.outWidth.toFloat() / options.outHeight else ratio }
                    }.getOrDefault(ratio)
                    val sharpX = if (sourceRatio < ratio) sourceRatio / ratio else 1f
                    val sharpY = if (sourceRatio > ratio) ratio / sourceRatio else 1f
                    segmentEffects.add(GaussianBlurWithFrameOverlaid(sigma, sharpX.coerceIn(0.05f,1f), sharpY.coerceIn(0.05f,1f)))
                } else {
                    if (!exportCanvasOverlayCache.containsKey(raw)) {
                        exportCanvasOverlayCache[raw] = buildCanvasBarsOverlay(uri, ratio, outputWidth, outputHeight)
                    }
                    exportCanvasOverlayCache[raw]?.let { segmentEffects.add(OverlayEffect(listOf(it))) }
                }
                if (overlays.isNotEmpty()) segmentEffects.add(OverlayEffect(overlays))
                segmentEffects.add(OverlayEffect(listOf(object : BitmapOverlay() {
                    override fun getBitmap(presentationTimeUs: Long) = if(transitionName=="Flash"&&(transitionIn||transitionOut))transitionFlashBitmap else opacityBitmap
                    override fun getOverlaySettings(presentationTimeUs: Long): OverlaySettings {
                        val values = transformAt(clipTimelineOffset + segmentStart + presentationTimeUs / 1000L)
                        val localMs=presentationTimeUs/1000L
                        val fadeIn=animationIn=="Fade"||animationCombo.contains("Fade")
                        val fadeOut=animationOut=="Fade"||animationCombo.contains("Fade")
                        val inAlpha=if(fadeIn)(localMs.toFloat()/clipAnimationDuration).coerceIn(0f,1f)else 1f
                        val outAlpha=if(fadeOut)((clipDurationMs-localMs).toFloat()/clipAnimationDuration).coerceIn(0f,1f)else 1f
                        val animationAlpha=minOf(inAlpha,outAlpha)
                        val baseAlpha=1f-values.opacity.coerceIn(0,100)/100f
                        val transitionProgress=when{transitionIn->(localMs.toFloat()/transitionDuration).coerceIn(0f,1f);transitionOut->((clipDurationMs-localMs).toFloat()/transitionDuration).coerceIn(0f,1f);else->1f}
                        val transitionAlpha=if(transitionIn||transitionOut)1f-transitionProgress else 0f
                        val overlayAlpha=maxOf(baseAlpha,1f-animationAlpha,transitionAlpha)
                        return OverlaySettings.Builder().setAlphaScale(overlayAlpha).build()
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
                            return OverlaySettings.Builder().setAlphaScale(alpha).build()
                        }
                    })))
                }
                val speedPair = if (isVideo && !useFramePipeline && (playbackSpeed != 1f || toolSettings.optString("speed.speed_curve", "None") != "None") && !audioMuted && hasSourceAudio) {
                    Effects.createExperimentalSpeedChangingEffect(object : SpeedProvider {
                        override fun getSpeed(timeUs: Long):Float {
                            val base=playbackSpeed.coerceIn(0.2f,8f)
                            val curve=toolSettings.optString("speed.speed_curve","None")
                            val phase=((timeUs/1_000_000L)%4L).toInt()
                            val factor=when(curve){"Montage"->if(phase%2==0)1.8f else 0.65f;"Hero"->when(phase){0->0.45f;1,2->1f;else->0.55f};"Jump Cut"->if(phase%2==0)2.2f else 0.8f;else->1f}
                            return (base*factor).coerceIn(0.2f,8f)
                        }
                        override fun getNextSpeedChangeTimeUs(timeUs: Long):Long {
                            return if(toolSettings.optString("speed.speed_curve","None")=="None")C.TIME_UNSET else ((timeUs/1_000_000L)+1L)*1_000_000L
                        }
                    })
                } else null
                if (speedPair != null) segmentEffects.add(speedPair.second)
                if (isVideo && !useFramePipeline && playbackSpeed != 1f && (audioMuted || !hasSourceAudio)) segmentEffects.add(SpeedChangeEffect(playbackSpeed.coerceIn(0.2f, 8f)))
                if (useFramePipeline) {
                    appendProcessedVideoFrames(uri, segmentStart, segmentEnd, reverseClip, overlayBlendMode,
                        overlayBlendBitmap, toolSettings.optInt("overlay.opacity", 100), segmentEffects,
                        playbackSpeed, videoItems)
                } else {
                    val item = EditedMediaItem.Builder(mediaBuilder.build())
                        .setFrameRate(exportFrameRate)
                        .setRemoveAudio(isVideo && audioMuted)
                        .setEffects(Effects(speedPair?.let { listOf(it.first) }.orEmpty(), segmentEffects))
                        .build()
                    videoItems.add(item)
                }
            }
            sequenceOffsetMs += ((clipEnd - clipStart) / playbackSpeed.coerceIn(0.2f, 8f)).toLong()
        }
        if (videoItems.isEmpty()) {
            isExporting = false; ExportCoordinator.finish(); dismissExportPreparationDialog(); this@EditorActivity.window?.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            Toast.makeText(this, "No valid clips are available for export.", Toast.LENGTH_LONG).show()
            return
        }
        val videoSequence = EditedMediaItemSequence.Builder(videoItems).build()
        val sequences = mutableListOf(videoSequence)
        overlayUri?.let { raw ->
            val overlay = Uri.parse(raw)
            if (contentResolver.getType(overlay)?.startsWith("video/") == true) {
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
            val offsetMs = startOffsetMs.coerceIn(0L, videoTotalDurationMs.coerceAtLeast(0L))
            val remainingDurationMs = (videoTotalDurationMs - offsetMs).coerceAtLeast(1L)
            val audioMediaBuilder = MediaItem.Builder().setUri(Uri.parse(rawUri))
            if (videoTotalDurationMs > 0L) {
                audioMediaBuilder.setClippingConfiguration(
                    MediaItem.ClippingConfiguration.Builder()
                        .setStartPositionMs(0)
                        .setEndPositionMs(remainingDurationMs)
                        .build()
                )
            }
            val duckMusic = rawUri == audioUri && toolSettings.optBoolean("audio.auto_ducking", false) && !voiceUri.isNullOrBlank()
            val gain = if (audioMuted) 0f else when (rawUri) {
                voiceUri -> voiceVolume.coerceIn(0f, 2f)
                sfxUri -> sfxVolume.coerceIn(0f, 2f)
                else -> (audioVolume * (if (duckMusic) 0.28f else 1f)).coerceIn(0f, 2f)
            }
            val processors = mutableListOf<androidx.media3.common.audio.AudioProcessor>()
            val channelProcessor = ChannelMixingAudioProcessor().apply {
                putChannelMixingMatrix(ChannelMixingMatrix.create(1, 1).scaleBy(gain))
                putChannelMixingMatrix(ChannelMixingMatrix.create(2, 2).scaleBy(gain))
            }
            processors.add(channelProcessor)
            val fadeInMs = (toolSettings.optInt("audio.fade_in", 0) * 1000L).coerceAtLeast(0L)
            val fadeOutMs = (toolSettings.optInt("audio.fade_out", 0) * 1000L).coerceAtLeast(0L)
            val voiceDuration = if (duckMusic) voiceDurationMs.takeIf { it > 0L } ?: mediaDurationMs(Uri.parse(voiceUri!!)) else 0L
            val duckStart = voiceStartMs.coerceIn(0L, videoTotalDurationMs.coerceAtLeast(0L))
            val duckEnd = (voiceStartMs + voiceDuration).coerceIn(duckStart, videoTotalDurationMs.coerceAtLeast(0L))
            val duckIntervals = if (duckMusic && duckEnd > duckStart) listOf(duckStart to duckEnd) else emptyList()
            if (fadeInMs > 0L || fadeOutMs > 0L || duckIntervals.isNotEmpty() || duckMusic) {
                processors.add(FadeEnvelopeProcessor(fadeInMs, fadeOutMs, remainingDurationMs, duckIntervals, if (duckMusic) 0.28f else 1f))
            }
            val pitchSemitones = toolSettings.optInt("audio.pitch", 0).coerceIn(-12, 12)
            if (pitchSemitones != 0) {
                val pitchProcessor = SonicAudioProcessor()
                pitchProcessor.setPitch(Math.pow(2.0, pitchSemitones / 12.0).toFloat())
                processors.add(pitchProcessor)
            }
            val audioItem = EditedMediaItem.Builder(audioMediaBuilder.build())
                .setRemoveVideo(true)
                .setEffects(Effects(processors, emptyList()))
                .build()
            val sequenceBuilder = if (offsetMs > 0L) {
                val silenceItem = EditedMediaItem.Builder(MediaItem.fromUri(Uri.fromFile(createSilenceWav(offsetMs)))).setRemoveVideo(true).build()
                EditedMediaItemSequence.Builder(silenceItem).addItem(audioItem)
            } else {
                EditedMediaItemSequence.Builder(audioItem)
            }
            return sequenceBuilder.setIsLooping(looping).build()
        }
        if (!audioUri.isNullOrBlank()) {
            if (exportAudioTrackCache.getOrPut(audioUri!!) { hasAudioTrack(Uri.parse(audioUri!!)) }) sequences.add(buildAudioSequence(audioUri!!, true, audioStartMs))
            else announce("Selected Music file has no audio track and was skipped.")
        }
        if (!voiceUri.isNullOrBlank()) {
            if (exportAudioTrackCache.getOrPut(voiceUri!!) { hasAudioTrack(Uri.parse(voiceUri!!)) }) sequences.add(buildAudioSequence(voiceUri!!, false, voiceStartMs))
            else announce("Selected Voiceover file has no audio track and was skipped.")
        }
        if (!sfxUri.isNullOrBlank()) {
            if (exportAudioTrackCache.getOrPut(sfxUri!!) { hasAudioTrack(Uri.parse(sfxUri!!)) }) sequences.add(buildAudioSequence(sfxUri!!, false, sfxStartMs))
            else announce("Selected sound effect file has no audio track and was skipped.")
        }
        val compositionBuilder = Composition.Builder(sequences)
        if (Build.VERSION.SDK_INT >= 29) {
            // Convert HDR inputs to SDR for a broadly compatible H.264/HEVC share export.
            compositionBuilder.setHdrMode(Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL)
        }
        val composition = compositionBuilder.build()

        dismissExportPreparationDialog()
        val progressPanel = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(14), dp(8), dp(14), dp(14)); setBackgroundColor(Color.BLACK) }
        val previewWidth = preview.width.coerceIn(320, 720)
        val previewHeight = preview.height.coerceIn(180, 420)
        exportPreviewBitmap = Bitmap.createBitmap(previewWidth, previewHeight, Bitmap.Config.ARGB_8888).also { preview.draw(Canvas(it)) }
        progressPanel.addView(ImageView(this).apply { setImageBitmap(exportPreviewBitmap); alpha = 0.38f; scaleType = ImageView.ScaleType.CENTER_CROP; contentDescription = "Dimmed live preview during export" }, lp(-1, dp(170)))
        exportProgressLabel = TextView(this).apply { setTextColor(Color.WHITE); textSize = 14f; text = "Preparing export · 0%"; contentDescription = "Export progress and estimated time remaining" }
        progressPanel.addView(exportProgressLabel, lp(-1, dp(48)))
        exportProgressBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { max = 100; progress = 0; contentDescription = "Export progress from zero to one hundred percent" }
        progressPanel.addView(exportProgressBar, lp(-1, dp(12)))
        exportDialog = ProgressDialog(this).apply {
            setTitle("Exporting video")
            setView(progressPanel)
            setMessage("Preparing your edited video...")
            setProgressStyle(ProgressDialog.STYLE_HORIZONTAL)
            max = 100
            setCancelable(true)
            setButton(android.content.DialogInterface.BUTTON_NEGATIVE, "Cancel") { _, _ -> cancel() }
            setOnCancelListener {
                // Keep the export session locked until Media3 confirms cancellation through onError().
                ExportCoordinator.requestCancel()
                pendingSafeRetry = false
                activeTransformer?.cancel()
                setMessage("Cancelling export and cleaning temporary files…")
                announce("Cancelling export")
            }
            show()
        }
        exportDialog?.window?.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.BLACK))
        exportDialog?.getButton(android.content.DialogInterface.BUTTON_NEGATIVE)?.apply { minHeight = dp(48); contentDescription = "Cancel video export"; setTextColor(Color.WHITE) }
        val listener = object : Transformer.Listener {
            override fun onCompleted(composition: androidx.media3.transformer.Composition, exportResult: ExportResult) {
                try {
                    activeTransformer = null; isExporting = false; this@EditorActivity.window?.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                ExportCoordinator.finish()
                restorePreviewDecodersAfterExport()
                exportProgressHandler.removeCallbacks(exportProgressTask)
                exportDialog?.dismiss()
                exportDialog = null
                exportProgressBar = null; exportProgressLabel = null
                exportPreviewBitmap?.let { if (!it.isRecycled) it.recycle() }; exportPreviewBitmap = null
                processedFramesDirectory.deleteRecursively()
                overlayBlendBitmap?.takeIf { !it.isRecycled }?.recycle()
                    announce("Export complete, video saved to gallery"); root.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                    publishExport(output)
                } catch (failure: Throwable) {
                    runCatching { ExportDiagnostics.write(this@EditorActivity, "EXPORT COMPLETION CALLBACK", failure) }
                    activeTransformer = null; isExporting = false
                    runCatching { this@EditorActivity.window?.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
                    ExportCoordinator.finish(); ExportService.finish(applicationContext)
                    restorePreviewDecodersAfterExport()
                    exportProgressHandler.removeCallbacks(exportProgressTask)
                    runCatching { output.delete(); processedFramesDirectory.deleteRecursively() }
                    runCatching { exportDialog?.dismiss() }; exportDialog = null
                    showExportErrorSheet("Export completion failed", failure.message ?: failure.javaClass.simpleName)
                }
            }
            override fun onError(composition: androidx.media3.transformer.Composition, exportResult: ExportResult, exportException: ExportException) {
                try {
                    val wasCancelled = ExportCoordinator.cancellationRequested
                    runCatching { ExportDiagnostics.write(this@EditorActivity, "MEDIA3 TRANSFORMER", exportException) }
                    activeTransformer = null; isExporting = false; this@EditorActivity.window?.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    ExportCoordinator.finish()
                    ExportService.finish(applicationContext)
                    restorePreviewDecodersAfterExport()
                    exportProgressHandler.removeCallbacks(exportProgressTask)
                    exportDialog?.dismiss()
                    exportDialog = null
                    exportProgressBar = null; exportProgressLabel = null
                    exportPreviewBitmap?.let { if (!it.isRecycled) it.recycle() }; exportPreviewBitmap = null
                    output.delete()
                    processedFramesDirectory.deleteRecursively()
                    overlayBlendBitmap?.takeIf { !it.isRecycled }?.recycle()
                    if (wasCancelled) {
                        announce("Export cancelled")
                        root.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                        if (pendingSafeRetry) {
                            pendingSafeRetry = false
                            exportResolution = "720p"; exportFrameRate = 30; exportQuality = "Standard"; exportCodec = "H.264 Compatible"; exportBitrateOverride = 4_000_000; preferSoftwareEncoder = true
                            saveDraft()
                            exportProgressHandler.postDelayed({ if (!isFinishing && !isExporting) exportProject() }, 350L)
                        }
                        return
                    }
                    val reason = exportException.message ?: "The device encoder could not process this export."
                    showExportErrorSheet("Export failed", userFacingExportFailure(exportException))
                } catch (failure: Throwable) {
                    runCatching { ExportDiagnostics.write(this@EditorActivity, "MEDIA3 ERROR CALLBACK", failure) }
                    activeTransformer = null; isExporting = false
                    runCatching { this@EditorActivity.window?.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
                    ExportCoordinator.finish(); ExportService.finish(applicationContext)
                    restorePreviewDecodersAfterExport()
                    exportProgressHandler.removeCallbacks(exportProgressTask)
                    runCatching { output.delete(); processedFramesDirectory.deleteRecursively() }
                    showExportErrorSheet("Export error handler failed", failure.message ?: failure.javaClass.simpleName)
                }
            }
        }
        runCatching {
            check(Looper.myLooper() == Looper.getMainLooper()) { "Media3 Transformer must be created and started on the main looper." }
            releasePreviewDecodersForExport()
            val targetBitrate = exportBitrate()
            val encoderBuilder = DefaultEncoderFactory.Builder(this)
                .setRequestedVideoEncoderSettings(VideoEncoderSettings.Builder().setBitrate(targetBitrate).build())
                .setEnableFallback(true)
            if (preferSoftwareEncoder && exportCodec == "H.264 Compatible") {
                encoderBuilder.setVideoEncoderSelector(androidx.media3.transformer.EncoderSelector { mimeType ->
                    runCatching {
                        val encoders = androidx.media3.transformer.EncoderUtil.getSupportedEncoders(mimeType)
                        val softwareEncoders = encoders.filterNot {
                            androidx.media3.transformer.EncoderUtil.isHardwareAccelerated(it, mimeType)
                        }
                        val defaultEncoders = androidx.media3.transformer.EncoderSelector.DEFAULT.selectEncoderInfos(mimeType)
                        val orderedEncoders = if (softwareEncoders.isNotEmpty()) softwareEncoders + defaultEncoders else defaultEncoders
                        com.google.common.collect.ImmutableList.copyOf(orderedEncoders.distinct())
                    }.getOrElse { androidx.media3.transformer.EncoderSelector.DEFAULT.selectEncoderInfos(mimeType) }
                })
            }
            val encoderFactory = encoderBuilder.build()
            activeTransformer = Transformer.Builder(this)
                .setVideoMimeType(selectedVideoMimeType)
                .setAudioMimeType(MimeTypes.AUDIO_AAC)
                .setEncoderFactory(encoderFactory)
                .addListener(listener)
                .build()
            ExportCoordinator.transformer = activeTransformer
            ExportService.start(this)
            activeTransformer?.start(composition, output.absolutePath)
            exportProgressHandler.post(exportProgressTask)
            announce("Export 0 percent. Video export started.")
        }.onFailure {
            runCatching { ExportDiagnostics.write(this@EditorActivity, "TRANSFORMER START", it) }
            activeTransformer = null; isExporting = false; this@EditorActivity.window?.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            ExportCoordinator.finish()
            ExportService.finish(applicationContext)
            restorePreviewDecodersAfterExport()
            exportProgressHandler.removeCallbacks(exportProgressTask)
            exportDialog?.dismiss()
            exportDialog = null
            output.delete()
            showExportErrorSheet("Export could not start", userFacingExportFailure(it))
        }
    }

    private fun publishExport(file: File) {
        if (!file.exists() || file.length() == 0L) {
            val failure = IllegalStateException("Transformer completed without a non-empty MP4 output file.")
            runCatching { ExportDiagnostics.write(this, "EXPORT OUTPUT VALIDATION", failure) }
            showExportErrorSheet("Export output is invalid", userFacingExportFailure(failure))
            return
        }
        val exportedBytes = file.length()
        val exportedDurationMs = runCatching { MediaMetadataRetriever().let { retriever -> try { retriever.setDataSource(file.absolutePath); retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L } finally { retriever.release() } } }.getOrDefault(0L)
        var outputUri: Uri? = null
        runCatching {
            if (android.os.Build.VERSION.SDK_INT >= 29) {
                val values = ContentValues().apply {
                    put(MediaStore.Video.Media.DISPLAY_NAME, file.name)
                    put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                    put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/VisionCraftStudio")
                    put(MediaStore.Video.Media.IS_PENDING, 1)
                }
                outputUri = contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                    ?: throw IllegalStateException("Could not create Movies output entry")
                val copiedBytes = file.inputStream().use { source ->
                    contentResolver.openOutputStream(outputUri!!)?.use { target -> source.copyTo(target) }
                        ?: throw IllegalStateException("Could not write exported video")
                }
                if (copiedBytes <= 0L || copiedBytes != exportedBytes) {
                    throw IllegalStateException("Export copy verification failed: $copiedBytes of $exportedBytes bytes written")
                }
                values.clear()
                values.put(MediaStore.Video.Media.IS_PENDING, 0)
                if (contentResolver.update(outputUri!!, values, null, null) <= 0) {
                    throw IllegalStateException("Could not publish exported video to Movies/VisionCraftStudio")
                }
                file.delete()
            } else {
                val folder = getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: filesDir
                val saved = File(folder, file.name)
                file.copyTo(saved, overwrite = true)
                file.delete()
                outputUri = FileProvider.getUriForFile(this, "$packageName.fileprovider", saved)
            }
            Toast.makeText(applicationContext, "Video saved to Movies/VisionCraftStudio.", Toast.LENGTH_LONG).show()
            if (!isFinishing && !isDestroyed) {
                announce("Export complete. Video saved.")
                val savedUri = outputUri ?: throw IllegalStateException("Saved video URI is unavailable")
                val previewPanel = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(12), dp(8), dp(12), dp(8)); setBackgroundColor(Color.BLACK) }
                val videoPreview = VideoView(this).apply { setVideoURI(savedUri); contentDescription = "Preview of exported video"; setOnPreparedListener { player -> player.isLooping = true; player.setVolume(0f, 0f); start() } }
                previewPanel.addView(videoPreview, LinearLayout.LayoutParams(-1, dp(220)))
                val info = TextView(this).apply { setTextColor(Color.WHITE); textSize = 13f; text = "${exportedBytes / 1048576f} MB · ${exportResolution} · ${exportFrameRate}fps · ${exportedDurationMs / 1000L}s · MP4 H.264\\nSaved to Movies/VisionCraftStudio"; contentDescription = text }
                previewPanel.addView(info, lp(-1, dp(56)))
                val shareRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                listOf("WhatsApp" to "com.whatsapp", "Instagram" to "com.instagram.android", "TikTok" to "com.zhiliaoapp.musically", "YouTube" to "com.google.android.youtube").forEach { (label, packageName) ->
                    shareRow.addView(Button(this).apply {
                        text = label; textSize = 9f; isAllCaps = false; minHeight = dp(48); setTextColor(Color.WHITE); setBackgroundColor(0xff17171c.toInt())
                        contentDescription = "Share exported video to $label"
                        setOnClickListener { runCatching { startActivity(Intent(Intent.ACTION_SEND).apply { type = "video/mp4"; putExtra(Intent.EXTRA_STREAM, savedUri); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION); setPackage(packageName) }) }.onFailure { Toast.makeText(this@EditorActivity, "$label is not available for video sharing.", Toast.LENGTH_SHORT).show() } }
                    }, LinearLayout.LayoutParams(0, dp(48), 1f))
                }
                previewPanel.addView(shareRow, lp(-1, dp(52)))
                val dialog = AlertDialog.Builder(this).setTitle("Export complete").setView(previewPanel)
                    .setPositiveButton("System Share", null).setNegativeButton("Done", null).create()
                dialog.setOnShowListener { dialog.getButton(AlertDialog.BUTTON_POSITIVE).apply { contentDescription = "Open system share options"; minHeight = dp(48); setOnClickListener { startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply { type = "video/mp4"; putExtra(Intent.EXTRA_STREAM, savedUri); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION) }, "Share exported video")) } }; dialog.getButton(AlertDialog.BUTTON_NEGATIVE).contentDescription = "Done" }
                dialog.setOnDismissListener { videoPreview.stopPlayback() }
                dialog.show()
                dialog.window?.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(0xff0c0c0f.toInt()))
                dialog.getButton(AlertDialog.BUTTON_NEGATIVE)?.minHeight = dp(48)
                dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.apply { minHeight = dp(48); setTextColor(Color.WHITE) }
            } else {
                ExportService.complete(applicationContext)
            }
        }.onFailure { failure ->
            outputUri?.let { runCatching { contentResolver.delete(it, null, null) } }
            runCatching { ExportDiagnostics.write(this, "MEDIASTORE PUBLISH", failure) }
            showExportErrorSheet("Export completed but could not be saved", userFacingExportFailure(failure))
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
                audioTargetTrack="Voiceover"
                prepareAudioTrack(uri, true)
                saveDraft();openTool("Audio")
            }
            REQUEST_SFX -> {
                sfxStartMs=playhead
                sfxUri=uri.toString()
                audioTargetTrack="SFX"
                prepareAudioTrack(uri, "SFX")
                saveDraft();openTool("Audio")
            }
            REQUEST_OVERLAY -> { val type=contentResolver.getType(uri)?: "";if(type.startsWith("image/")||type.startsWith("video/")){saveSnapshot();overlayUri=uri.toString();saveDraft();updatePreviewOverlays();openTool("Overlay")}else announce("Choose an image or video for the overlay.") }
            REQUEST_REPLACE -> { val type=contentResolver.getType(uri)?: "";if((type.startsWith("image/")||type.startsWith("video/"))&&previewMediaUris.isNotEmpty()){saveSnapshot();val items=previewMediaUris.toMutableList();items[currentPreviewIndex]=uri;previewMediaUris=items;savedMediaOrder=items.map{it.toString()};saveDraft();render();announce("Selected clip replaced.")}else announce("Choose a video or image to replace this clip.") }
            REQUEST_CANVAS -> { if((contentResolver.getType(uri)?: "").startsWith("image/")){saveSnapshot();toolSettings.put("ratio.custom_background",uri.toString());saveDraft();updatePreviewOverlays();openTool("Ratio")}else announce("Choose an image for the canvas background.") }
        }
    }

    private fun openSheet() {
        sheetTriggerLabel="Keyframe ◇";activeToolName="Keyframe"
        sheet?.let {
            (it.parent as? ViewGroup)?.removeView(it)
            sheet=null
            val editorFrame = root.getChildAt(0) as? FrameLayout
            editorFrame?.getChildAt(0)?.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
        }
        val p=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setPadding(dp(7),dp(5),dp(7),dp(5)); setBackgroundColor(bg) }
        p.addView(LinearLayout(this).apply {
            gravity=Gravity.CENTER_VERTICAL
            addView(button("Reset","Reset values"){ saveSnapshot(); scale=100;xPos=0;yPos=0;this@EditorActivity.rotation=0;opacity=100;refreshSheet() },LinearLayout.LayoutParams(0,dp(48),1f))
            addView(label("KEYFRAME",14,Color.WHITE).apply{gravity=Gravity.CENTER},LinearLayout.LayoutParams(0,dp(48),2f))
            addView(button("Done","Close keyframe panel"){ closeSheet() },LinearLayout.LayoutParams(0,dp(48),1f))
        },lp(-1,dp(50)))
        p.addView(LinearLayout(this).apply {
            gravity=Gravity.CENTER
            listOf(1,5,10).forEach { n -> addView(button("$n%","Set step to $n percent"){step=n;refreshSheet()},lp(dp(72),dp(48))) }
        },lp(-1,dp(48)))
        p.addView(control("Zoom",scale,"%",10,500){scale=it})
        p.addView(control("X Position",xPos,"",-100,100){xPos=it})
        p.addView(control("Y Position",yPos,"",-100,100){yPos=it})
        p.addView(control("Rotation",rotation,"°",-180,180){rotation=it})
        p.addView(control("Opacity",opacity,"%",0,100){opacity=it})
        p.addView(LinearLayout(this).apply {
            gravity=Gravity.CENTER
            addView(button("Prev ◇","Previous keyframe"){seekFrame(-1)},lp(dp(82),dp(48)))
            addView(button("Add / Remove","Toggle keyframe"){toggleFrame()},lp(dp(116),dp(48)))
            addView(button("Next ◇","Next keyframe"){seekFrame(1)},lp(dp(82),dp(48)))
        },lp(-1,dp(48)))
        p.addView(LinearLayout(this).apply {
            gravity=Gravity.CENTER
            listOf("Linear","Ease In","Ease Out").forEach { e -> addView(button(e,"$e interpolation"){setEasing(e)},lp(dp(88),dp(48))) }
        },lp(-1,dp(48)))
        sheet=ScrollView(this).apply {
            isFillViewport = true
            isFocusable = true
            isFocusableInTouchMode = true
            descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
            addView(p)
        }
        attachSheetToEditor()
        sheet?.let { ViewCompat.setAccessibilityPaneTitle(it, "Keyframe tool controls") }
        val header = p.getChildAt(0) as? ViewGroup
        val firstControl = header?.getChildAt(0) ?: p.getChildAt(0)
        firstControl?.post {
            firstControl.requestFocus()
            firstControl.sendAccessibilityEvent(android.view.accessibility.AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED)
        }
        p.announceForAccessibility("Keyframe controls opened. Swipe right to read the available functions.")
    }

    private fun control(name:String,value:Int,unit:String,min:Int,max:Int,change:(Int)->Unit):View {
        val box=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(2),dp(3),dp(2),dp(3))}
        box.addView(label(name,12,Color.WHITE),lp(-1,dp(24)))
        var activeStep=step
        lateinit var readout:Button
        fun applyValue(next:Int){val v=next.coerceIn(min,max);saveSnapshot();change(v);readout.text=v.toString()+unit;readout.contentDescription=name+" "+v+unit;applyTransform();saveDraft();announce(name+" "+v+unit)}
        readout=button(value.toString()+unit,name+" exact value. Tap to enter"){val field=EditText(this).apply{inputType=InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_SIGNED;setText(readout.text.toString().removeSuffix(unit));selectAll()};AlertDialog.Builder(this).setTitle("Set "+name).setView(field).setNegativeButton("Cancel",null).setPositiveButton("Apply"){_,_->field.text.toString().toIntOrNull()?.let{applyValue(it)}}.show()}
        val row=LinearLayout(this).apply{gravity=Gravity.CENTER_VERTICAL}
        row.addView(button("+","Increase "+name){applyValue(readout.text.toString().removeSuffix(unit).toIntOrNull()?.plus(activeStep)?:value+activeStep)},lp(dp(56),dp(52)))
        row.addView(readout,LinearLayout.LayoutParams(0,dp(52),1f))
        row.addView(button("−","Decrease "+name){applyValue(readout.text.toString().removeSuffix(unit).toIntOrNull()?.minus(activeStep)?:value-activeStep)},lp(dp(56),dp(52)))
        box.addView(row,lp(-1,dp(54)))
        val pills=LinearLayout(this).apply{gravity=Gravity.CENTER}
        listOf(1,5,10).forEach{n->pills.addView(button(if(n==activeStep)"✓ "+n else n.toString(),"Set "+name+" step to "+n){activeStep=n;step=n;for(i in 0 until pills.childCount)(pills.getChildAt(i) as Button).text=if(listOf(1,5,10)[i]==n)"✓ "+n else listOf(1,5,10)[i].toString();announce(name+" step "+n)},LinearLayout.LayoutParams(0,dp(48),1f))}
        box.addView(pills,lp(-1,dp(50)));return box
    }
    private fun attachSheetToEditor() {
        val editorFrame = root.getChildAt(0) as? FrameLayout ?: return
        val base = editorFrame.getChildAt(0)
        base?.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        sheet?.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
        val panel = sheet ?: return
        editorFrame.addView(panel, FrameLayout.LayoutParams(-1, dp(320), Gravity.BOTTOM))
        editorFrame.post {
            if (panel.parent === editorFrame) {
                val height = (editorFrame.height * 0.46f).toInt().coerceAtLeast(dp(220))
                panel.layoutParams = FrameLayout.LayoutParams(-1, height, Gravity.BOTTOM)
            }
        }
    }
    private fun refreshSheet(){
        val originalTrigger = sheetTrigger
        sheet?.let { (it.parent as? ViewGroup)?.removeView(it) }
        sheet=null
        openSheet()
        sheetTrigger = originalTrigger
    }
    private fun closeSheet(){
        sheet?.let { (it.parent as? ViewGroup)?.removeView(it) }
        sheet=null
        val editorFrame = root.getChildAt(0) as? FrameLayout
        editorFrame?.getChildAt(0)?.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
        val trigger = sheetTrigger?.takeIf { it.isAttachedToWindow } ?: findButtonByText(sheetTriggerLabel)
        trigger?.requestFocus()
        trigger?.sendAccessibilityEvent(android.view.accessibility.AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED)
        sheetTrigger = null
        announce(activeToolName + " controls closed.")
    }
    private fun findButtonByText(value:String):Button? { fun walk(v:View):Button? { if(v is Button && v.text.toString().contains(value,true)) return v; if(v is ViewGroup) for(i in 0 until v.childCount) walk(v.getChildAt(i))?.let{return it}; return null };return walk(root) }
    private fun toggleFrame(){
        saveSnapshot()
        val index=frames.indexOfFirst{it.time==playhead}
        if(index>=0) frames.removeAt(index) else frames.add(Frame(playhead,scale,xPos,yPos,rotation,opacity,selectedEasing))
        frames.sortBy{it.time};saveDraft();announce(if(index>=0)"Keyframe removed" else "Keyframe added");refreshSheet()
    }
    private fun seekFrame(direction:Int){
        val f=if(direction<0) frames.filter{it.time<playhead}.maxByOrNull{it.time} else frames.filter{it.time>playhead}.minByOrNull{it.time}
        if(f==null){announce("No more keyframes");return}
        playhead=f.time;scale=f.zoom;xPos=f.x;yPos=f.y;rotation=f.rotation;opacity=f.opacity;videoView?.seekTo(playhead.toInt());audioPlayer?.let { runCatching { it.seekTo((playhead-trimStartMs).coerceAtLeast(0).toInt()) } };voicePlayer?.let { runCatching { it.seekTo((playhead-trimStartMs).coerceAtLeast(0).toInt()) } };sfxPlayer?.let { runCatching { it.seekTo((playhead-sfxStartMs).coerceAtLeast(0).toInt()) } };timeLabel?.text=clock(playhead);updateTimelinePlaybackIndicator();saveDraft();applyTransform();applyFadeEffect();refreshSheet()
    }
    private fun setEasing(e:String){
        saveSnapshot()
        selectedEasing=e
        val i=frames.indexOfFirst{it.time==playhead}
        if(i>=0) frames[i]=frames[i].copy(easing=e)
        saveDraft();announce("$e interpolation selected")
    }
    private fun move(delta:Long){
        val lower = currentClipTimelineStartMs
        val upper = lower + clipDurationMs(currentPreviewIndex).coerceAtLeast(1L)
        playhead = (playhead + delta).coerceIn(lower, upper)
        if (processedPreviewView != null) {
            imagePreviewBaseTime = playhead
            imagePreviewStartedAt = android.os.SystemClock.elapsedRealtime()
            requestProcessedPreviewFrame(processedPreviewSourceTimeMs())
        } else if (videoView != null && imagePreviewView == null) {
            val sourceOffset = ((playhead - lower) * playbackSpeed.coerceIn(0.2f, 8f)).toLong()
            videoView?.seekTo((currentPreviewSourceStartMs + sourceOffset).toInt())
        } else if (imagePreviewView != null) {
            imagePreviewBaseTime = playhead
            imagePreviewStartedAt = android.os.SystemClock.elapsedRealtime()
        }
        audioPlayer?.let { runCatching { it.seekTo(playhead.coerceAtLeast(0).toInt()) } }
        voicePlayer?.let { runCatching { it.seekTo((playhead - voiceStartMs).coerceAtLeast(0).toInt()) } }
        sfxPlayer?.let { runCatching { it.seekTo((playhead - sfxStartMs).coerceAtLeast(0).toInt()) } }
        timeLabel?.text=clock(playhead)
        updateTimelinePlaybackIndicator()
        applyInterpolatedTransform();applyFadeEffect();saveDraft();announce("Playhead "+clock(playhead))
    }
    private fun mediaDurationMs(uri: Uri): Long {
        val key = uri.toString()
        mediaDurationCache[key]?.let { return it }
        val duration = if ((contentResolver.getType(uri) ?: "").startsWith("image/")) {
            imagePreviewDurationMs
        } else {
            runCatching {
                MediaMetadataRetriever().let { retriever ->
                    try {
                        retriever.setDataSource(this, uri)
                        retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 5000L
                    } finally { retriever.release() }
                }
            }.getOrDefault(5000L).coerceAtLeast(1L)
        }
        mediaDurationCache[key] = duration
        return duration
    }

    private fun clipTrimFor(index: Int, durationMs: Long = mediaDurationMs(previewMediaUris[index])): ClipTrim {
        val key = previewMediaUris[index].toString()
        clipTrims[key]?.let {
            val maxDuration = durationMs.coerceIn(1L, Int.MAX_VALUE.toLong()).toInt()
            val start = it.startMs.coerceIn(0, maxDuration - 1)
            val end = it.endMs.coerceIn(start + 1, maxDuration)
            return ClipTrim(start, end)
        }
        val firstVideoIndex = previewMediaUris.indexOfFirst { contentResolver.getType(it)?.startsWith("video/") == true }
        if (index == firstVideoIndex) {
            val start = trimStartMs.coerceIn(0, durationMs.toInt() - 1)
            val end = trimEndMs.takeIf { it > start }?.coerceAtMost(durationMs.toInt()) ?: durationMs.toInt()
            return ClipTrim(start, end)
        }
        return ClipTrim(0, durationMs.toInt())
    }

    private fun clipDurationMs(index: Int): Long {
        if (index !in previewMediaUris.indices) return 0L
        val uri = previewMediaUris[index]
        val duration = mediaDurationMs(uri)
        val trim = clipTrimFor(index, duration)
        val sourceDuration = (trim.endMs - trim.startMs).coerceAtLeast(1).toLong()
        return if ((contentResolver.getType(uri) ?: "").startsWith("image/")) {
            sourceDuration.coerceAtMost(imagePreviewDurationMs)
        } else {
            (sourceDuration / playbackSpeed.coerceIn(0.2f, 8f)).toLong().coerceAtLeast(1L)
        }
    }

    private fun movePreviewClip(index: Int, direction: Int) {
        val destination = (index + direction).coerceIn(0, previewMediaUris.lastIndex)
        if (destination == index) {
            announce("Clip is already at that end of the sequence.")
            return
        }
        val selectedUri = previewMediaUris.getOrNull(currentPreviewIndex)
        val reordered = previewMediaUris.toMutableList()
        val moved = reordered.removeAt(index)
        reordered.add(destination, moved)
        previewMediaUris = reordered
        savedMediaOrder = previewMediaUris.map { it.toString() }
        currentPreviewIndex = selectedUri?.let { previewMediaUris.indexOf(it) }?.takeIf { it >= 0 } ?: destination
        currentClipTimelineStartMs = (0 until currentPreviewIndex).sumOf { clipDurationMs(it) }
        playhead = currentClipTimelineStartMs
        val trim = clipTrimFor(currentPreviewIndex)
        trimStartMs = trim.startMs
        trimEndMs = trim.endMs
        previewPlaying = false
        playbackHandler.removeCallbacks(playbackTicker)
        videoView?.pause()
        displayPreviewMedia(currentPreviewIndex, false)
        saveDraft()
        render()
        announce("Clip order updated. Clip ${destination + 1} is now in the new position.")
    }

    private fun selectPreviewClip(index: Int) {
        if (index !in previewMediaUris.indices) return
        previewPlaying = false
        playbackHandler.removeCallbacks(playbackTicker)
        videoView?.pause()
        audioPlayer?.pause()
        voicePlayer?.pause()
        sfxPlayer?.pause()
        currentPreviewIndex = index
        currentClipTimelineStartMs = (0 until index).sumOf { clipDurationMs(it) }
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
                val type = contentResolver.getType(uri) ?: ""
                type.startsWith("video/") || type.startsWith("image/")
            }
        if (incomingMedia.isEmpty()) return false
        val incomingByUri = incomingMedia.associateBy { it.toString() }
        previewMediaUris = if (savedMediaOrder.isNotEmpty()) {
            savedMediaOrder.mapNotNull { incomingByUri[it] } + incomingMedia.filter { it.toString() !in savedMediaOrder }
        } else incomingMedia
        savedMediaOrder = previewMediaUris.map { it.toString() }
        val firstVideoUri = previewMediaUris.firstOrNull { contentResolver.getType(it)?.startsWith("video/") == true }
        previewMediaUris.forEach { uri ->
            val key = uri.toString()
            if (!clipTrims.containsKey(key)) {
                val duration = mediaDurationMs(uri).coerceIn(1L, Int.MAX_VALUE.toLong()).toInt()
                val isFirstVideo = uri == firstVideoUri
                val start = if (isFirstVideo) trimStartMs.coerceIn(0, duration - 1) else 0
                val end = if (isFirstVideo) trimEndMs.takeIf { it > start }?.coerceAtMost(duration) ?: duration else duration
                clipTrims[key] = ClipTrim(start, end)
            }
        }
        currentPreviewIndex = currentPreviewIndex.coerceIn(0, previewMediaUris.lastIndex)
        return displayPreviewMedia(currentPreviewIndex, false, false)
    }

    private fun requiresProcessedPreview(uri: Uri): Boolean {
        if (!(contentResolver.getType(uri) ?: "").startsWith("video/")) return false
        val reverse = toolSettings.optBoolean("edit.reverse_clip", false)
        val blend = toolSettings.optString("overlay.blend_mode", "Normal")
        val imageOverlay = overlayUri?.let { raw -> (contentResolver.getType(Uri.parse(raw)) ?: "").startsWith("image/") } == true
        return reverse || (blend != "Normal" && imageOverlay)
    }
    private fun processedPreviewSourceTimeMs(): Long {
        val localTimelineMs = (playhead - currentClipTimelineStartMs).coerceAtLeast(0L)
        val sourceOffsetMs = (localTimelineMs * playbackSpeed.coerceIn(0.2f, 8f)).toLong()
        return if (toolSettings.optBoolean("edit.reverse_clip", false))
            (currentPreviewSourceEndMs - 1L - sourceOffsetMs).coerceAtLeast(currentPreviewSourceStartMs)
        else (currentPreviewSourceStartMs + sourceOffsetMs).coerceAtMost((currentPreviewSourceEndMs - 1L).coerceAtLeast(currentPreviewSourceStartMs))
    }
    private fun previewBlendOverlay(): Bitmap? {
        val raw = overlayUri ?: return null
        if (toolSettings.optString("overlay.blend_mode", "Normal") == "Normal" || !(contentResolver.getType(Uri.parse(raw)) ?: "").startsWith("image/")) return null
        val stamp = listOf(raw, toolSettings.optBoolean("overlay.remove_background", false), toolSettings.optBoolean("overlay.chroma_key", false), toolSettings.optString("overlay.mask", "None"), toolSettings.optInt("overlay.mask_feather", 0), backgroundRemovalUri == raw).joinToString("|")
        if (previewBlendOverlayStamp == stamp) return previewBlendOverlayBitmap
        previewBlendOverlayBitmap?.let { if (!it.isRecycled) it.recycle() }
        previewBlendOverlayBitmap = null
        previewBlendOverlayStamp = stamp
        val removeBackground = toolSettings.optBoolean("overlay.remove_background", false)
        val source = (if (removeBackground && backgroundRemovalUri == raw) backgroundRemovedBitmap else runCatching {
            contentResolver.openInputStream(Uri.parse(raw))?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = 2 }) }
        }.getOrNull()) ?: return null
        val keyed = if (!removeBackground && toolSettings.optBoolean("overlay.chroma_key", false)) applyGreenScreenKey(source) else source
        previewBlendOverlayBitmap = applyOverlayMask(keyed)
        return previewBlendOverlayBitmap
    }
    private fun requestProcessedPreviewFrame(sourceTimeMs: Long) {
        val uri = previewMediaUris.getOrNull(currentPreviewIndex) ?: return
        val view = processedPreviewView ?: return
        if (previewFrameDecodePending) return
        previewFrameDecodePending = true
        val generation = previewFrameGeneration
        val blendMode = toolSettings.optString("overlay.blend_mode", "Normal")
        val opacityValue = toolSettings.optInt("overlay.opacity", opacity).coerceIn(0, 100)
        previewFrameExecutor.execute {
            var frame: Bitmap? = null
            try {
                val raw = uri.toString()
                if (previewFrameRetrieverUri != raw || previewFrameRetriever == null) {
                    runCatching { previewFrameRetriever?.release() }
                    previewFrameRetriever = MediaMetadataRetriever().also { it.setDataSource(this, uri) }
                    previewFrameRetrieverUri = raw
                }
                frame = previewFrameRetriever?.getFrameAtTime(sourceTimeMs.coerceAtLeast(0L) * 1000L, MediaMetadataRetriever.OPTION_CLOSEST)
                if (frame != null && blendMode != "Normal") {
                    val overlay = previewBlendOverlay()
                    val mode = when (blendMode) { "Screen" -> PorterDuff.Mode.SCREEN; "Overlay" -> PorterDuff.Mode.OVERLAY; "Multiply" -> PorterDuff.Mode.MULTIPLY; else -> null }
                    if (overlay != null && mode != null) {
                        val w = (frame!!.width * 0.45f).toInt().coerceAtLeast(1)
                        val h = (frame!!.height * 0.45f).toInt().coerceAtLeast(1)
                        val scaled = Bitmap.createScaledBitmap(overlay, w, h, true)
                        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { alpha = opacityValue * 255 / 100; xfermode = PorterDuffXfermode(mode) }
                        Canvas(frame!!).drawBitmap(scaled, frame!!.width * 0.65f - w / 2f, frame!!.height * 0.65f - h / 2f, paint)
                        paint.xfermode = null
                        if (scaled !== overlay) scaled.recycle()
                    }
                }
            } catch (_: Exception) { frame?.recycle(); frame = null }
            val result = frame
            runOnUiThread {
                previewFrameDecodePending = false
                if (generation == previewFrameGeneration && processedPreviewView === view && result != null && !isFinishing) view.setImageBitmap(result)
                else result?.recycle()
            }
        }
    }
    private fun displayPreviewMedia(index: Int, autoplay: Boolean, refreshOverlays: Boolean = true): Boolean {
        if (index !in previewMediaUris.indices) return false
        val uri = previewMediaUris[index]
        val type = contentResolver.getType(uri) ?: return false
        val target = canvasContainer ?: preview
        previewFrameGeneration++
        previewFrameDecodePending = false
        videoView?.pause()
        target.removeAllViews()
        imagePreviewView = null
        processedPreviewView = null
        if (type.startsWith("video/") && requiresProcessedPreview(uri)) {
            videoView?.stopPlayback(); videoView = null; videoPlayer = null
            val trim = clipTrimFor(index)
            currentPreviewSourceStartMs = trim.startMs.toLong()
            currentPreviewSourceEndMs = trim.endMs.toLong()
            processedPreviewView = ImageView(this).apply {
                scaleType = ImageView.ScaleType.FIT_CENTER
                contentDescription = "Processed video preview with reverse and image blend effects"
            }
            target.addView(processedPreviewView, FrameLayout.LayoutParams(-1, -1))
            imagePreviewBaseTime = playhead.coerceAtLeast(currentClipTimelineStartMs)
            imagePreviewStartedAt = android.os.SystemClock.elapsedRealtime()
            requestProcessedPreviewFrame(processedPreviewSourceTimeMs())
            if (autoplay && previewPlaying) startPreviewAudio()
        } else if (type.startsWith("video/")) {
            val playerView = videoView ?: VideoView(this).also { videoView = it }
            (playerView.parent as? ViewGroup)?.removeView(playerView)
            playerView.setVideoURI(uri)
            playerView.setOnPreparedListener { mp ->
                mp.isLooping = false; videoPlayer = mp
                mp.setVolume(if (audioMuted) 0f else 1f, if (audioMuted) 0f else 1f)
                val duration = mp.duration.coerceAtLeast(1)
                val trim = clipTrimFor(index, duration.toLong())
                currentPreviewSourceStartMs = trim.startMs.toLong(); currentPreviewSourceEndMs = trim.endMs.toLong()
                val offset = ((playhead - currentClipTimelineStartMs).coerceAtLeast(0L) * playbackSpeed.coerceIn(0.2f, 8f)).toLong()
                val startAt = (trim.startMs.toLong() + offset).coerceAtMost((trim.endMs - 1).toLong()).toInt()
                playerView.seekTo(startAt.coerceIn(0, duration - 1))
                runCatching { mp.playbackParams = PlaybackParams().setSpeed(playbackSpeed) }
                if (autoplay && previewPlaying) { playerView.start(); startPreviewAudio() }
            }
            playerView.setOnCompletionListener { advancePreviewMedia() }
            playerView.contentDescription = "Video clip ${index + 1} of ${previewMediaUris.size}"
            target.addView(playerView, FrameLayout.LayoutParams(-1, -1))
        } else if (type.startsWith("image/")) {
            videoView?.stopPlayback()
            val bitmap = runCatching { contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = 4 }) } }.getOrNull() ?: return false
            imagePreviewView = ImageView(this).apply { setImageBitmap(bitmap); scaleType = ImageView.ScaleType.FIT_CENTER; contentDescription = "Image clip ${index + 1} of ${previewMediaUris.size}" }
            target.addView(imagePreviewView, FrameLayout.LayoutParams(-1, -1))
            currentPreviewSourceStartMs = 0L
            if (autoplay && previewPlaying) { imagePreviewBaseTime = playhead; imagePreviewStartedAt = android.os.SystemClock.elapsedRealtime() }
        } else return false
        if (refreshOverlays) { addPreviewOverlays(); applyAspectRatio(); applyTransform() }
        if (autoplay && previewPlaying) playbackHandler.post(playbackTicker)
        return true
    }
    private fun advancePreviewMedia() {
        playbackHandler.removeCallbacks(playbackTicker)
        val next = currentPreviewIndex + 1
        if (next >= previewMediaUris.size) {
            previewPlaying = false
            abandonPreviewAudioFocus()
            audioPlayer?.pause()
            voicePlayer?.pause()
            sfxPlayer?.pause()
            playButton?.text = "▶"
            playButton?.contentDescription = "Play preview"
            currentPreviewIndex = 0
            currentClipTimelineStartMs = 0L
            playhead = 0L
            displayPreviewMedia(0, false)
            timeLabel?.text = clock(playhead)
            updateTimelinePlaybackIndicator()
            announce("Preview finished.")
            return
        }
        val completedDuration = clipDurationMs(currentPreviewIndex)
        currentClipTimelineStartMs += completedDuration
        playhead = currentClipTimelineStartMs
        currentPreviewIndex = next
        displayPreviewMedia(currentPreviewIndex, true)
    }

    private fun startPreviewAudio() {
        audioPlayer?.let {
            runCatching {
                if (playhead < audioStartMs) { it.pause() } else {
                    it.setVolume(if (audioMuted) 0f else audioVolume, if (audioMuted) 0f else audioVolume)
                    it.seekTo((playhead - audioStartMs).coerceAtLeast(0).toInt())
                    it.start()
                }
            }
        }
        voicePlayer?.let {
            runCatching {
                if (playhead < voiceStartMs) { it.pause() } else {
                    it.setVolume(if (audioMuted) 0f else voiceVolume, if (audioMuted) 0f else voiceVolume)
                    it.seekTo((playhead - voiceStartMs).coerceAtLeast(0).toInt())
                    it.start()
                }
            }
        }
        sfxPlayer?.let {
            runCatching {
                if (playhead < sfxStartMs) { it.pause() } else {
                    it.setVolume(if (audioMuted) 0f else sfxVolume, if (audioMuted) 0f else sfxVolume)
                    it.seekTo((playhead - sfxStartMs).coerceAtLeast(0).toInt())
                    it.start()
                }
            }
        }
    }

    private fun registerAudioInterruptionReceiver() {
        if (noisyReceiverRegistered) return
        try {
            val filter = android.content.IntentFilter(android.media.AudioManager.ACTION_AUDIO_BECOMING_NOISY)
            if (Build.VERSION.SDK_INT >= 33) registerReceiver(noisyReceiver, filter, android.content.Context.RECEIVER_NOT_EXPORTED)
            else @Suppress("DEPRECATION") registerReceiver(noisyReceiver, filter)
            noisyReceiverRegistered = true
        } catch (failure: Throwable) {
            runCatching { ExportDiagnostics.write(this, "AUDIO INTERRUPTION RECEIVER", failure) }
        }
    }

    private fun requestPreviewAudioFocus(): Boolean {
        return try {
            val manager = getSystemService(android.media.AudioManager::class.java) ?: return true
            if (Build.VERSION.SDK_INT >= 26) {
                val attributes = android.media.AudioAttributes.Builder()
                    .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                    .setContentType(android.media.AudioAttributes.CONTENT_TYPE_MOVIE)
                    .build()
                val request = android.media.AudioFocusRequest.Builder(android.media.AudioManager.AUDIOFOCUS_GAIN)
                    .setAudioAttributes(attributes)
                    .setOnAudioFocusChangeListener(audioFocusListener, playbackHandler)
                    .setWillPauseWhenDucked(true)
                    .build()
                audioFocusRequest = request
                manager.requestAudioFocus(request) == android.media.AudioManager.AUDIOFOCUS_REQUEST_GRANTED
            } else {
                @Suppress("DEPRECATION")
                manager.requestAudioFocus(audioFocusListener, android.media.AudioManager.STREAM_MUSIC, android.media.AudioManager.AUDIOFOCUS_GAIN) ==
                    android.media.AudioManager.AUDIOFOCUS_REQUEST_GRANTED
            }
        } catch (failure: Throwable) {
            runCatching { ExportDiagnostics.write(this, "REQUEST PREVIEW AUDIO FOCUS", failure) }
            false
        }
    }

    private fun abandonPreviewAudioFocus() {
        runCatching {
            val manager = getSystemService(android.media.AudioManager::class.java) ?: return
            if (Build.VERSION.SDK_INT >= 26) audioFocusRequest?.let { manager.abandonAudioFocusRequest(it) }
            else @Suppress("DEPRECATION") manager.abandonAudioFocus(audioFocusListener)
            audioFocusRequest = null
        }
    }

    private fun pausePreviewForAudioInterruption(reason: String) {
        if (!previewPlaying) return
        previewPlaying = false
        abandonPreviewAudioFocus()
        playbackHandler.removeCallbacks(playbackTicker)
        videoView?.pause()
        videoPlayer?.pause()
        audioPlayer?.pause()
        voicePlayer?.pause()
        sfxPlayer?.pause()
        playButton?.text = "▶"
        playButton?.contentDescription = "Play preview"
        updateTimelinePlaybackIndicator()
        announce(reason)
    }

    private fun togglePlayback() {
        if (previewMediaUris.isEmpty()) {
            announce("No playable media was found in this project.")
            return
        }
        if (previewPlaying) {
            previewPlaying = false
            videoView?.pause()
            audioPlayer?.pause()
            voicePlayer?.pause()
            sfxPlayer?.pause()
            playbackHandler.removeCallbacks(playbackTicker)
            abandonPreviewAudioFocus()
        } else {
            if (!requestPreviewAudioFocus()) {
                announce("Audio focus is unavailable. Preview was not started.")
                return
            }
            previewPlaying = true
            if (processedPreviewView != null) {
                imagePreviewBaseTime = playhead
                imagePreviewStartedAt = android.os.SystemClock.elapsedRealtime()
                startPreviewAudio()
            } else if (imagePreviewView != null) {
                imagePreviewBaseTime = playhead
                imagePreviewStartedAt = android.os.SystemClock.elapsedRealtime()
                startPreviewAudio()
            } else if (videoView?.isPlaying != true) {
                if (videoView != null) {
                    videoView?.start()
                    startPreviewAudio()
                } else {
                    displayPreviewMedia(currentPreviewIndex, true)
                }
            }
            playbackHandler.post(playbackTicker)
        }
        playButton?.text = if (previewPlaying) "Ⅱ" else "▶"
        playButton?.contentDescription = if (previewPlaying) "Pause preview" else "Play preview"
        announce(if (previewPlaying) "Preview playing" else "Preview paused")
    }

    private fun transformAt(timeMs: Long): Frame {
        if (frames.isEmpty()) return Frame(timeMs, scale, xPos, yPos, rotation, opacity, selectedEasing)
        val ordered = frames.sortedBy { it.time }
        val before = ordered.lastOrNull { it.time <= timeMs }
        val after = ordered.firstOrNull { it.time >= timeMs }
        if (before == null && after != null) return after
        if (after == null && before != null) return before
        if (before == null || after == null || after.time <= before.time) return before ?: after ?: Frame(timeMs, scale, xPos, yPos, rotation, opacity, selectedEasing)
        var t = ((timeMs - before.time).toFloat() / (after.time - before.time).toFloat()).coerceIn(0f, 1f)
        t = when (before.easing) {
            "Ease In" -> t * t
            "Ease Out" -> 1f - (1f - t) * (1f - t)
            else -> t
        }
        return Frame(
            timeMs,
            (before.zoom + (after.zoom - before.zoom) * t).toInt(),
            (before.x + (after.x - before.x) * t).toInt(),
            (before.y + (after.y - before.y) * t).toInt(),
            (before.rotation + (after.rotation - before.rotation) * t).toInt(),
            (before.opacity + (after.opacity - before.opacity) * t).toInt(),
            before.easing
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
        if (frames.isEmpty()) {
            applyTransform()
            return
        }
        val before = frames.lastOrNull { it.time <= playhead }
        val after = frames.firstOrNull { it.time >= playhead }
        if (before != null && after != null && after.time > before.time) {
            var t = (playhead - before.time).toFloat() / (after.time - before.time).toFloat()
            t = when (before.easing) {
                "Ease In" -> t * t
                "Ease Out" -> 1f - (1f - t) * (1f - t)
                else -> t
            }.coerceIn(0f, 1f)
            scale = (before.zoom + (after.zoom - before.zoom) * t).toInt()
            xPos = (before.x + (after.x - before.x) * t).toInt()
            yPos = (before.y + (after.y - before.y) * t).toInt()
            rotation = (before.rotation + (after.rotation - before.rotation) * t).toInt()
            opacity = (before.opacity + (after.opacity - before.opacity) * t).toInt()
        } else {
            val frame = before ?: after ?: return
            scale = frame.zoom
            xPos = frame.x
            yPos = frame.y
            rotation = frame.rotation
            opacity = frame.opacity
        }
        applyTransform()
    }

    private fun applyTransform(){ val target=canvasContainer; if(target!=null){val transform=toolSettings.optString("edit.transform","None");target.scaleX=scale/100f*(if(transform=="Flip H"||transform=="Mirror")-1f else 1f);target.scaleY=scale/100f*(if(transform=="Flip V")-1f else 1f);target.rotation=rotation.toFloat();target.alpha=opacity/100f;target.translationX=dp(xPos).toFloat();target.translationY=dp(yPos).toFloat();imagePreviewView?.scaleType=when(toolSettings.optString("edit.crop","Fit")){"Fill"->ImageView.ScaleType.CENTER_CROP;"Center"->ImageView.ScaleType.CENTER;else->ImageView.ScaleType.FIT_CENTER}} }
    private fun state()=State(scale,xPos,yPos,rotation,opacity,playhead,selectedEasing,frames.toList(),trimStartMs,trimEndMs,playbackSpeed,audioVolume,audioMuted,audioUri,overlayUri,textOverlay,textSizeSp,aspectRatio,filterPreset,fxPreset,brightness,contrast,saturation,splitMarkers.toList(),voiceUri,exportResolution,voiceVolume,clipTrims.toMap(),clipSplits.mapValues { it.value.toList() },toolSettings.toString(),audioStartMs,voiceStartMs,sfxUri,sfxVolume,sfxStartMs)
    private fun saveSnapshot(){undo.addLast(state());if(undo.size>40)undo.removeFirst();redo.clear()}
    private fun restore(s:State){scale=s.zoom;xPos=s.x;yPos=s.y;rotation=s.rotation;opacity=s.opacity;playhead=s.time;selectedEasing=s.easing;frames.clear();frames.addAll(s.frames);trimStartMs=s.trimStart;trimEndMs=s.trimEnd;playbackSpeed=s.speed;audioVolume=s.volume;audioMuted=s.muted;audioUri=s.audio;voiceUri=s.voice;sfxUri=s.sfx;audioStartMs=s.audioStartMs;voiceStartMs=s.voiceStartMs;sfxStartMs=s.sfxStartMs;exportResolution=s.resolution;voiceVolume=s.voiceVol;sfxVolume=s.sfxVol;audioUri?.let { prepareAudioTrack(Uri.parse(it), false) } ?: run { audioPlayer?.release();audioPlayer=null };voiceUri?.let { prepareAudioTrack(Uri.parse(it), true) } ?: run { voicePlayer?.release();voicePlayer=null };sfxUri?.let { prepareAudioTrack(Uri.parse(it), "SFX") } ?: run { sfxPlayer?.release();sfxPlayer=null };overlayUri=s.overlay;textOverlay=s.text;textSizeSp=s.textSize;aspectRatio=s.ratio;filterPreset=s.filter;fxPreset=s.fx;brightness=s.brightness;contrast=s.contrast;saturation=s.saturation;splitMarkers.clear();splitMarkers.addAll(s.splits);clipTrims.clear();clipTrims.putAll(s.clipTrims);clipSplits.clear();s.clipSplits.forEach { (key, value) -> clipSplits[key] = value.toMutableList() };toolSettings.keys().asSequence().toList().forEach { toolSettings.remove(it) };runCatching { val restored=JSONObject(s.settingsJson);restored.keys().forEach { key -> toolSettings.put(key,restored.get(key)) } };saveDraft();render()}
    private fun undoEdit(){if(undo.isNotEmpty()){redo.addLast(state());restore(undo.removeLast())}}
    private fun redoEdit(){if(redo.isNotEmpty()){undo.addLast(state());restore(redo.removeLast())}}
    private fun projectJson():JSONObject{
        val trims=JSONObject().apply{clipTrims.forEach{(key,value)->put(key,JSONObject().put("startMs",value.startMs).put("endMs",value.endMs))}}
        val splits=JSONObject().apply{clipSplits.forEach{(key,value)->put(key,JSONArray(value))}}
        val keyframes=JSONArray().apply{frames.forEach{put(JSONObject().put("timeMs",it.time).put("zoom",it.zoom).put("x",it.x).put("y",it.y).put("rotation",it.rotation).put("opacity",it.opacity).put("easing",it.easing))}}
        return JSONObject().put("schemaVersion",2).put("playheadMs",playhead).put("selectedClipIndex",currentPreviewIndex).put("mediaOrder",JSONArray(previewMediaUris.map{it.toString()})).put("keyframes",keyframes).put("trimStartMs",trimStartMs).put("trimEndMs",trimEndMs).put("scale",scale).put("x",xPos).put("y",yPos).put("rotation",rotation).put("opacity",opacity).put("selectedEasing",selectedEasing).put("splitMarkers",JSONArray(splitMarkers)).put("clipTrims",trims).put("clipSplits",splits).put("audio",JSONObject().put("musicUri",audioUri).put("voiceUri",voiceUri).put("musicVolume",audioVolume).put("voiceVolume",voiceVolume).put("musicStartMs",audioStartMs).put("voiceStartMs",voiceStartMs).put("sfxUri",sfxUri).put("sfxVolume",sfxVolume).put("sfxStartMs",sfxStartMs).put("muted",audioMuted)).put("overlayUri",overlayUri).put("text",JSONObject().put("content",textOverlay).put("sizeSp",textSizeSp).put("captions",toolSettings.optJSONArray("text.captions")?:JSONArray()).put("srt",toolSettings.optString("text.srt",""))).put("filter",filterPreset).put("fx",fxPreset).put("adjust",JSONObject().put("brightness",brightness).put("contrast",contrast).put("saturation",saturation)).put("ratio",aspectRatio).put("speed",playbackSpeed).put("exportResolution",exportResolution).put("exportFrameRate",exportFrameRate).put("exportQuality",exportQuality).put("toolSettings",JSONObject(toolSettings.toString()))
    }
    private fun saveDraft(){
        val a=JSONArray()
        frames.forEach{a.put(JSONObject().put("timeMs",it.time).put("scale",it.zoom).put("posX",it.x).put("posY",it.y).put("rotation",it.rotation).put("opacity",it.opacity).put("easing",it.easing))}
        val stateJson = projectJson().toString()
        draftPreferences().edit().putString("keyframes",a.toString()).putLong("playhead",playhead).putInt("scale",scale).putInt("x",xPos).putInt("y",yPos).putInt("rotation",rotation).putInt("opacity",opacity).putString("selectedEasing",selectedEasing).putInt("trimStartMs",trimStartMs).putInt("trimEndMs",trimEndMs).putFloat("playbackSpeed",playbackSpeed).putFloat("audioVolume",audioVolume).putBoolean("audioMuted",audioMuted).putString("audioUri",audioUri).putString("voiceUri",voiceUri).putString("exportResolution",exportResolution).putInt("exportFrameRate",exportFrameRate).putString("exportQuality",exportQuality).putFloat("voiceVolume",voiceVolume).putLong("audioStartMs",audioStartMs).putLong("voiceStartMs",voiceStartMs).putString("sfxUri",sfxUri).putFloat("sfxVolume",sfxVolume).putLong("sfxStartMs",sfxStartMs).putString("overlayUri",overlayUri).putString("textOverlay",textOverlay).putInt("textSizeSp",textSizeSp).putString("aspectRatio",aspectRatio).putString("filterPreset",filterPreset).putString("fxPreset",fxPreset).putInt("brightness",brightness).putInt("contrast",contrast).putInt("saturation",saturation) .putString("splitMarkers",JSONArray(splitMarkers).toString()).putString("clipTrims",JSONObject().apply { clipTrims.forEach { (key, trim) -> put(key, JSONObject().put("start", trim.startMs).put("end", trim.endMs)) } }.toString()).putString("mediaOrder",JSONArray(previewMediaUris.map { it.toString() }).toString()).putString("clipSplits",JSONObject().apply { clipSplits.forEach { (key, points) -> put(key, JSONArray(points)) } }.toString()).putString("toolSettings",toolSettings.toString()).putString("projectJson",stateJson).apply()
        val projectId = intent.getStringExtra(EXTRA_PROJECT_ID)
        if (!projectId.isNullOrBlank()) {
            runCatching {
                draftWriteExecutor.execute {
                    runCatching { ProjectStore(File(filesDir, "projects.json")).updateEditorState(projectId, stateJson) }
                    runCatching { draftDatabase.save(projectId, 2, stateJson) }
                }
            }
        }
        persistDraftUriPermissions()
    }
    private fun persistDraftUriPermissions() {
        val uris = (previewMediaUris.map { it.toString() } + savedMediaOrder + listOfNotNull(audioUri, voiceUri, sfxUri, overlayUri)).distinct()
        runCatching {
            draftWriteExecutor.execute {
                uris.forEach { raw ->
                    runCatching { contentResolver.takePersistableUriPermission(Uri.parse(raw), Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                }
            }
        }
    }
    private fun draftPreferences() = getSharedPreferences("vcs_editor_draft_"+(intent.getStringExtra(EXTRA_PROJECT_ID) ?: "unsaved"), MODE_PRIVATE)
    private fun loadDraft(){
        val p=draftPreferences()
        val globalSettings = getSharedPreferences("vcs_settings", MODE_PRIVATE)
        val projectId = intent.getStringExtra(EXTRA_PROJECT_ID)
        if (!projectId.isNullOrBlank()) {
            val sqliteState = runCatching { draftDatabase.read(projectId) }.getOrNull()
            val stored = sqliteState ?: runCatching { ProjectStore(File(filesDir, "projects.json")).get(projectId)?.editorStateJson }.getOrNull()
            if (!stored.isNullOrBlank()) p.edit().putString("projectJson", stored).apply()
        }
        playhead=p.getLong("playhead",0);scale=p.getInt("scale",100);xPos=p.getInt("x",0);yPos=p.getInt("y",0);rotation=p.getInt("rotation",0);opacity=p.getInt("opacity",100);selectedEasing=p.getString("selectedEasing","Linear") ?: "Linear"
        trimStartMs=p.getInt("trimStartMs",0);trimEndMs=p.getInt("trimEndMs",0);playbackSpeed=p.getFloat("playbackSpeed",1f);audioVolume=p.getFloat("audioVolume",1f);audioMuted=p.getBoolean("audioMuted",false);audioUri=p.getString("audioUri",null);voiceUri=p.getString("voiceUri",null);exportResolution=p.getString("exportResolution",globalSettings.getString("export.default_resolution","1080p")) ?: "1080p";exportFrameRate=p.getInt("exportFrameRate",globalSettings.getString("export.default_fps","30")?.toIntOrNull() ?: 30).coerceIn(24,60);exportQuality=p.getString("exportQuality",globalSettings.getString("export.default_quality","High")) ?: "High";voiceVolume=p.getFloat("voiceVolume",1f);sfxUri=p.getString("sfxUri",null);sfxVolume=p.getFloat("sfxVolume",1f);sfxStartMs=p.getLong("sfxStartMs",0L);overlayUri=p.getString("overlayUri",null);textOverlay=p.getString("textOverlay","") ?: "";textSizeSp=p.getInt("textSizeSp",globalSettings.getInt("subtitle.default_size",22));aspectRatio=p.getString("aspectRatio","9:16") ?: "9:16";filterPreset=p.getString("filterPreset","Original") ?: "Original";fxPreset=p.getString("fxPreset","None") ?: "None";brightness=p.getInt("brightness",0);contrast=p.getInt("contrast",100);saturation=p.getInt("saturation",100)
        runCatching { val a=JSONArray(p.getString("splitMarkers","[]")); for(i in 0 until a.length()) splitMarkers.add(a.getLong(i)) }
        runCatching { val o=JSONObject(p.getString("clipTrims","{}")); val keys=o.keys(); while(keys.hasNext()){val key=keys.next();val item=o.getJSONObject(key);clipTrims[key]=ClipTrim(item.optInt("start",0),item.optInt("end",0))} }
        runCatching { val a=JSONArray(p.getString("mediaOrder","[]")); savedMediaOrder=(0 until a.length()).map { a.getString(it) } }
        runCatching { val o=JSONObject(p.getString("clipSplits","{}")); val keys=o.keys(); while(keys.hasNext()){val key=keys.next();val a=o.getJSONArray(key);clipSplits[key]=MutableList(a.length()){a.getLong(it)}} };runCatching { val o=JSONObject(p.getString("toolSettings","{}"));o.keys().forEach { key -> toolSettings.put(key,o.get(key)) } }
        runCatching { restoreProjectJson(JSONObject(p.getString("projectJson","{}"))) }
        if (!toolSettings.has("text.font")) {
            val fontChoice = globalSettings.getString("subtitle.default_font", "Noto Sans (LTR)") ?: "Noto Sans (LTR)"
            toolSettings.put("text.font", if (fontChoice.startsWith("Noto Nastaliq")) "Noto Nastaliq Urdu" else "Noto Sans")
            toolSettings.put("text.direction", if (fontChoice.startsWith("Noto Nastaliq")) "RTL" else "LTR")
        }
        audioUri?.let { prepareAudioTrack(Uri.parse(it), false) }
        voiceUri?.let { prepareAudioTrack(Uri.parse(it), true) }
        sfxUri?.let { prepareAudioTrack(Uri.parse(it), "SFX") }
        if (frames.isEmpty()) runCatching{val a=JSONArray(p.getString("keyframes","[]"));for(i in 0 until a.length()){val o=a.getJSONObject(i);frames.add(Frame(o.getLong("timeMs"),o.getInt("scale"),o.getInt("posX"),o.getInt("posY"),o.getInt("rotation"),o.getInt("opacity"),o.optString("easing","Linear")))}}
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
            if (uris.isNotEmpty()) { previewMediaUris = uris; savedMediaOrder = uris.map { it.toString() }; currentPreviewIndex = currentPreviewIndex.coerceAtMost(uris.lastIndex) }
        }
        splitMarkers.clear()
        project.optJSONArray("splitMarkers")?.let { a -> for (i in 0 until a.length()) splitMarkers.add(a.optLong(i)) }
        frames.clear()
        project.optJSONArray("keyframes")?.let { a -> for (i in 0 until a.length()) { val o=a.getJSONObject(i); frames.add(Frame(o.optLong("timeMs"),o.optInt("zoom",o.optInt("scale",100)),o.optInt("x"),o.optInt("y"),o.optInt("rotation"),o.optInt("opacity",100),o.optString("easing","Linear"))) } }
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
            sfxUri = a.optString("sfxUri", "").takeIf { it.isNotBlank() && it != "null" }
            sfxVolume = a.optDouble("sfxVolume", sfxVolume.toDouble()).toFloat()
            sfxStartMs = a.optLong("sfxStartMs", sfxStartMs)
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
        exportFrameRate = project.optInt("exportFrameRate", exportFrameRate).coerceIn(24, 60)
        exportQuality = project.optString("exportQuality", exportQuality)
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

    private fun appThemeDrawable(): android.graphics.drawable.Drawable {
        val prefs = getSharedPreferences("vcs_settings", MODE_PRIVATE)
        val slot = prefs.getInt("theme.active_slot", -1)
        val raw = if (prefs.getString("theme.mode", "Dark") == "Custom" && slot in 0..4) prefs.getString("theme.slot.$slot", null) else null
        val bitmap = raw?.let { value -> runCatching { contentResolver.openInputStream(Uri.parse(value))?.use { BitmapFactory.decodeStream(it) } }.getOrNull() }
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
    private fun clock(ms:Long)=String.format("%02d:%02d.%03d",ms/60000,(ms/1000)%60,ms%1000)
    private fun announce(s:String){if(getSharedPreferences("vcs_settings",MODE_PRIVATE).getBoolean("accessibility.announcements",true))root.announceForAccessibility(s)}
    override fun onPause(){
        cancelVoiceCountdown()
        if(isVoiceRecording) stopVoiceRecording(false)
        previewPlaying=false
        playbackHandler.removeCallbacks(playbackTicker)
        abandonPreviewAudioFocus()
        videoView?.pause()
        audioPlayer?.pause()
        voicePlayer?.pause()
        sfxPlayer?.pause()
        playButton?.text="▶"
        playButton?.contentDescription="Play preview"
        saveDraft()
        super.onPause()
    }
    override fun onDestroy(){if(noisyReceiverRegistered)runCatching{unregisterReceiver(noisyReceiver)};noisyReceiverRegistered=false;abandonPreviewAudioFocus();draftWriteHandler.removeCallbacksAndMessages(null);draftWriteExecutor.execute{runCatching{draftDatabase.close()}};draftWriteExecutor.shutdown();exportMetadataExecutor.shutdownNow();runCatching{exportPreparationDialog?.dismiss()};exportPreparationDialog=null;backgroundRemovalExecutor.shutdownNow();previewFrameExecutor.shutdownNow();runCatching{previewFrameRetriever?.release()};previewFrameRetriever=null;previewBlendOverlayBitmap?.let{if(!it.isRecycled)it.recycle()};previewBlendOverlayBitmap=null;cancelVoiceCountdown();if(isVoiceRecording)stopVoiceRecording(false);shakeAnimator?.cancel();playbackHandler.removeCallbacks(playbackTicker);exportProgressHandler.removeCallbacks(exportProgressTask);videoView?.stopPlayback();videoView=null;audioPlayer?.release();audioPlayer=null;voicePlayer?.release();voicePlayer=null;sfxPlayer?.release();sfxPlayer=null;runCatching{recordingNoiseSuppressor?.release()};recordingNoiseSuppressor=null;runCatching{voiceRecorder?.release()};voiceRecorder=null;speechRecognizer?.destroy();speechRecognizer=null;recordingHandler.removeCallbacksAndMessages(null);if(selfieSegmenterLazy.isInitialized())runCatching{selfieSegmenter.close()};backgroundRemovedBitmap?.recycle();super.onDestroy()}
    override fun onBackPressed(){if(sheet!=null)closeSheet()else super.onBackPressed()}
}