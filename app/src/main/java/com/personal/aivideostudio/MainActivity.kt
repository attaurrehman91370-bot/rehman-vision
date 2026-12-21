package com.personal.aivideostudio

import android.app.AlertDialog
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.graphics.drawable.BitmapDrawable
import android.text.InputType
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.personal.aivideostudio.data.MediaImporter
import com.personal.aivideostudio.data.Project
import com.personal.aivideostudio.data.ProjectStore
import com.personal.aivideostudio.ui.AccessibilityHelper
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class MainActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLocale.wrap(newBase))
    }


    private enum class Screen { HOME, EDITOR, SETTINGS }
    private enum class Tab { PROJECTS, RECENT }

    private lateinit var root: LinearLayout
    private lateinit var content: FrameLayout
    private lateinit var bottomNav: LinearLayout
    private var settingsNavButton: View? = null
    private lateinit var store: ProjectStore
    private lateinit var importer: MediaImporter

    private val ioExecutor = Executors.newSingleThreadExecutor()
    private var cachedThemeImageUri: String? = null
    private var cachedThemeImageBitmap: Bitmap? = null
    private val thumbnailExecutor = Executors.newFixedThreadPool(2)
    private val thumbnailHandler = Handler(Looper.getMainLooper())
    private val thumbnailRequests = ConcurrentHashMap.newKeySet<String>()
    private val thumbnailCache = object : LruCache<String, Bitmap>(8 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount / 1024
    }
    private var downloadReceiverRegistered = false
    private val updateDownloadReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(context: android.content.Context?, intent: Intent?) {
            if (intent?.action != android.app.DownloadManager.ACTION_DOWNLOAD_COMPLETE) return
            val id = intent.getLongExtra(android.app.DownloadManager.EXTRA_DOWNLOAD_ID, -1L)
            if (id != settingsPrefs.getLong("update.download_id", -2L)) return
            val manager = getSystemService(android.app.DownloadManager::class.java)
            val query = android.app.DownloadManager.Query().setFilterById(id)
            manager.query(query)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val status = cursor.getInt(cursor.getColumnIndexOrThrow(android.app.DownloadManager.COLUMN_STATUS))
                    if (status == android.app.DownloadManager.STATUS_SUCCESSFUL) {
                        val uri = manager.getUriForDownloadedFile(id)
                        if (uri != null) {
                            settingsPrefs.edit().putString("update.pending_uri", uri.toString()).apply()
                            installPendingUpdate()
                        }
                    } else if (status == android.app.DownloadManager.STATUS_FAILED) {
                        AccessibilityHelper.announce(root, "Update download failed")
                    }
                }
            }
        }
    }

    private var screen = Screen.HOME
    private var tab = Tab.PROJECTS
    private var openProject: Project? = null
    private var editorReturnProjectId: String? = null
    private val selectedRecentIds = linkedSetOf<String>()
    private val settingsPrefs by lazy { getSharedPreferences("vcs_settings", MODE_PRIVATE) }
    private val notificationPermissionLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        settingsPrefs.edit().putBoolean("notifications.updates", granted).apply()
        notificationsToggleButton?.apply {
            text = (if (granted) "On  ·  " else "Off  ·  ") + "Update notifications"
            contentDescription = "Update notifications, currently ${if (granted) "on" else "off"}. Activate to toggle."
            isSelected = granted
        }
        AccessibilityHelper.announce(root, if (granted) "Update notifications enabled" else "Notification permission not granted")
    }
    private var notificationsToggleButton: Button? = null
    private var mediaPermissionStatusRow: View? = null
    private var microphonePermissionStatusRow: View? = null
    private var microphonePermissionButton: Button? = null
    private val microphonePermissionLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        updateSettingsInfoRow(microphonePermissionStatusRow ?: View(this), if (granted) "Granted" else "Not granted")
        microphonePermissionButton?.visibility = if (granted) View.GONE else View.VISIBLE
        AccessibilityHelper.announce(root, if (granted) "Microphone permission granted" else "Microphone permission not granted")
    }
    private val themeImagePicker = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            runCatching { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            val slot = settingsPrefs.getInt("theme.pending_slot", -1)
            if (slot in 0..4) {
                settingsPrefs.edit().putString("theme.slot.$slot", uri.toString()).putString("theme.mode", "Custom").putInt("theme.active_slot", slot).remove("theme.pending_slot").apply()
                render()
                AccessibilityHelper.announce(root, "Custom theme saved and applied")
            }
        }
    }

    private var insetLeft = 0
    private var insetTop = 0
    private var insetRight = 0
    private var insetBottom = 0

    private val importMedia = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == RESULT_OK) {
            val uris = result.data?.getStringArrayListExtra(MediaImportActivity.EXTRA_SELECTED_URIS).orEmpty().mapNotNull { runCatching { Uri.parse(it) }.getOrNull() }
            if (uris.isNotEmpty()) createProject(uris)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)

        window.statusBarColor = Color.BLACK
        window.navigationBarColor = Color.BLACK
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isStatusBarContrastEnforced = false
            window.isNavigationBarContrastEnforced = false
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val attributes = window.attributes
            attributes.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            window.attributes = attributes
        }
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }

        store = ProjectStore(File(filesDir, "projects.json"))
        importer = MediaImporter(this, File(filesDir, "thumbs")) { stamp ->
            getString(R.string.default_project_title, stamp)
        }

        content = FrameLayout(this)
        bottomNav = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(color(R.color.nav_bar))
        }
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.BLACK)
            contentDescription = getString(R.string.app_name)
        }
        root.addView(content, LinearLayout.LayoutParams(MATCH, 0, 1f))
        root.addView(bottomNav, LinearLayout.LayoutParams(MATCH, WRAP))
        setContentView(root)

        ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
            val safe = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            insetLeft = safe.left
            insetTop = safe.top
            insetRight = safe.right
            insetBottom = safe.bottom
            applyInsets()
            insets
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (screen != Screen.HOME) {
                    val cameFromSettings = screen == Screen.SETTINGS
                    navigateTo(Screen.HOME)
                    if (cameFromSettings) root.post {
                        settingsNavButton?.requestFocus()
                        settingsNavButton?.sendAccessibilityEvent(android.view.accessibility.AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED)
                    }
                } else {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                }
            }
        })

        if (Build.VERSION.SDK_INT >= 33) registerReceiver(updateDownloadReceiver, android.content.IntentFilter(android.app.DownloadManager.ACTION_DOWNLOAD_COMPLETE), RECEIVER_NOT_EXPORTED)
        else @Suppress("DEPRECATION") run { registerReceiver(updateDownloadReceiver, android.content.IntentFilter(android.app.DownloadManager.ACTION_DOWNLOAD_COMPLETE)) }
        downloadReceiverRegistered = true
        showSplash()
    }

    private fun showSplash() {
        content.removeAllViews()
        val splash = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.BLACK)
        }
        val logo = ImageView(this).apply {
            setImageResource(R.drawable.ic_vision_logo)
            scaleType = ImageView.ScaleType.FIT_CENTER
            elevation = dp(12).toFloat()
            contentDescription = "Vision Craft Studio logo"
            alpha = 0.25f
            scaleX = 0.25f
            scaleY = 0.25f
        }
        splash.addView(logo, LinearLayout.LayoutParams(dp(112), dp(112)))
        val name = label("Vision Craft Studio", 22f, Color.WHITE, true).apply {
            gravity = Gravity.CENTER
            alpha = 0f
        }
        splash.addView(name, LinearLayout.LayoutParams(MATCH, dp(58)))
        content.addView(splash, FrameLayout.LayoutParams(MATCH, MATCH))
        logo.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(1800).withEndAction {
            name.animate().alpha(1f).setDuration(200)
            Handler(Looper.getMainLooper()).postDelayed({
                if (!isFinishing && !isDestroyed) render()
            }, 200)
        }.start()
    }

    override fun onResume() {
        super.onResume()
        if (::store.isInitialized) {
            checkCompletedUpdateDownload()
            if (!settingsPrefs.getString("update.pending_uri", null).isNullOrBlank() && (Build.VERSION.SDK_INT < 26 || packageManager.canRequestPackageInstalls())) installPendingUpdate()
        }
        if (::store.isInitialized) {
            val id = editorReturnProjectId
            if (id != null) {
                store.touch(id)
                editorReturnProjectId = null
                render()
            }
            if (screen == Screen.SETTINGS) refreshPermissionStatusRows()
        }
    }

    private fun currentMediaPermissionSummary(): String = if (Build.VERSION.SDK_INT >= 34) {
        when {
            checkSelfPermission(android.Manifest.permission.READ_MEDIA_IMAGES) == PackageManager.PERMISSION_GRANTED &&
                checkSelfPermission(android.Manifest.permission.READ_MEDIA_VIDEO) == PackageManager.PERMISSION_GRANTED -> "Full photo and video access is enabled"
            checkSelfPermission(android.Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) == PackageManager.PERMISSION_GRANTED -> "Selected photos and videos access is enabled"
            else -> "Photo and video access is limited or not granted"
        }
    } else if (Build.VERSION.SDK_INT >= 33) {
        if (checkSelfPermission(android.Manifest.permission.READ_MEDIA_IMAGES) == PackageManager.PERMISSION_GRANTED &&
            checkSelfPermission(android.Manifest.permission.READ_MEDIA_VIDEO) == PackageManager.PERMISSION_GRANTED) {
            "Full photo and video access is enabled"
        } else "Photo and video access is limited or not granted"
    } else {
        if (checkSelfPermission(android.Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED) "Media access is granted" else "Media access is limited or not granted"
    }

    private fun refreshPermissionStatusRows() {
        mediaPermissionStatusRow?.let { updateSettingsInfoRow(it, currentMediaPermissionSummary()) }
        val micGranted = checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        microphonePermissionStatusRow?.let { updateSettingsInfoRow(it, if (micGranted) "Granted" else "Not granted") }
        microphonePermissionButton?.visibility = if (micGranted) View.GONE else View.VISIBLE
    }

    override fun onDestroy() {
        if (downloadReceiverRegistered) runCatching { unregisterReceiver(updateDownloadReceiver) }
        super.onDestroy()
        ioExecutor.shutdownNow()
        thumbnailHandler.removeCallbacksAndMessages(null)
        cachedThemeImageBitmap?.takeIf { !it.isRecycled }?.recycle()
        cachedThemeImageBitmap = null
        cachedThemeImageUri = null
        thumbnailExecutor.shutdownNow()
        thumbnailRequests.clear()
        thumbnailCache.snapshot().values.forEach { bitmap -> if (!bitmap.isRecycled) runCatching { bitmap.recycle() } }
        thumbnailCache.evictAll()
    }

    private fun checkCompletedUpdateDownload() {
        val id = settingsPrefs.getLong("update.download_id", -1L)
        if (id <= 0L || !settingsPrefs.getString("update.pending_uri", null).isNullOrBlank()) return
        runCatching {
            val manager = getSystemService(android.app.DownloadManager::class.java)
            manager.query(android.app.DownloadManager.Query().setFilterById(id))?.use { cursor ->
                if (cursor.moveToFirst()) {
                    when (cursor.getInt(cursor.getColumnIndexOrThrow(android.app.DownloadManager.COLUMN_STATUS))) {
                        android.app.DownloadManager.STATUS_SUCCESSFUL -> {
                            manager.getUriForDownloadedFile(id)?.let { uri ->
                                settingsPrefs.edit().putString("update.pending_uri", uri.toString()).apply()
                            }
                        }
                        android.app.DownloadManager.STATUS_FAILED -> {
                            settingsPrefs.edit().remove("update.download_id").apply()
                            AlertDialog.Builder(this).setTitle("Update download failed").setMessage("The update could not be downloaded. Check your connection and try again.").setPositiveButton("OK", null).show()
                        }
                    }
                }
            }
        }
    }

    private fun createPreUpdateBackup(): File {
        val backupDir = File(filesDir, "backups").apply { mkdirs() }
        val backup = File(backupDir, "VisionCraftStudio-before-update-${System.currentTimeMillis()}.zip")
        ZipOutputStream(backup.outputStream().buffered()).use { zip ->
            fun addFile(file: File, entryName: String) {
                if (!file.exists() || !file.isFile) return
                zip.putNextEntry(ZipEntry(entryName))
                file.inputStream().buffered().use { it.copyTo(zip) }
                zip.closeEntry()
            }
            fun addTree(directory: File, prefix: String) {
                if (!directory.exists()) return
                directory.walkTopDown().filter { it.isFile }.forEach { file ->
                    addFile(file, prefix + "/" + file.relativeTo(directory).invariantSeparatorsPath)
                }
            }
            addFile(File(filesDir, "projects.json"), "projects.json")
            addTree(File(filesDir, "thumbs"), "thumbs")
            addTree(File(filesDir, "project-media"), "project-media")
            val sharedPrefs = File(filesDir.parentFile, "shared_prefs")
            addFile(File(sharedPrefs, "vcs_settings.xml"), "shared_prefs/vcs_settings.xml")
            sharedPrefs.listFiles()?.filter { it.isFile && it.name.startsWith("vcs_editor_draft_") && it.extension == "xml" }?.forEach {
                addFile(it, "shared_prefs/" + it.name)
            }
        }
        return backup
    }

    private fun installPendingUpdate() {
        val raw = settingsPrefs.getString("update.pending_uri", null) ?: return
        if (Build.VERSION.SDK_INT >= 26 && !packageManager.canRequestPackageInstalls()) {
            if (!settingsPrefs.getBoolean("update.install_permission_requested", false)) {
                settingsPrefs.edit().putBoolean("update.install_permission_requested", true).apply()
                startActivity(Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName")))
            } else {
                AlertDialog.Builder(this).setTitle("Install permission required").setMessage("Enable Allow from this source in Android Settings, then return to the app to continue the update.").setPositiveButton("Open Settings") { _, _ ->
                    startActivity(Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName")))
                }.setNegativeButton(R.string.cancel, null).show()
            }
            return
        }
        settingsPrefs.edit().putBoolean("update.install_permission_requested", false).apply()
        val backup = runCatching { createPreUpdateBackup() }.getOrElse { error ->
            AlertDialog.Builder(this).setTitle("Update backup failed").setMessage(error.message ?: "The project backup could not be created. Update installation was stopped.").setPositiveButton("OK", null).show()
            return
        }
        settingsPrefs.edit().putString("update.backup_path", backup.absolutePath).apply()
        AccessibilityHelper.announce(root, "Project backup created before update")
        runCatching {
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(Uri.parse(raw), "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(intent)
            settingsPrefs.edit().remove("update.pending_uri").apply()
        }.onFailure {
            AccessibilityHelper.announce(root, "Could not open the downloaded update: " + (it.message ?: "unknown error"))
        }
    }

    // ---------------------------------------------------------------- navigation

    private fun navigateTo(target: Screen) {
        if (target == Screen.EDITOR) {
            val project = openProject
            if (project != null) {
                editorReturnProjectId = project.id
                startActivity(Intent(this, EditorActivity::class.java).apply {
                    putExtra(EditorActivity.EXTRA_PROJECT_ID, project.id)
                    putExtra(EditorActivity.EXTRA_PROJECT_TITLE, project.title)
                    putStringArrayListExtra(EditorActivity.EXTRA_MEDIA_URIS, ArrayList(project.mediaUris))
                })
                AccessibilityHelper.announce(root, project.title)
            }
            return
        }
        screen = target
        render()
        if (target == Screen.SETTINGS) AccessibilityHelper.announce(root, getString(R.string.settings_title))
    }

    private fun render() {
        content.removeAllViews()
        when (screen) {
            Screen.HOME -> content.addView(buildHome(), FrameLayout.LayoutParams(MATCH, MATCH))
            Screen.EDITOR -> {
                val project = openProject
                content.addView(
                    buildPlaceholder(
                        project?.title ?: getString(R.string.editor_title),
                        getString(R.string.editor_placeholder, project?.mediaUris?.size ?: 0)
                    ),
                    FrameLayout.LayoutParams(MATCH, MATCH)
                )
            }
            Screen.SETTINGS -> content.addView(buildSettings(), FrameLayout.LayoutParams(MATCH, MATCH))
        }
        bottomNav.visibility = if (screen == Screen.HOME || screen == Screen.SETTINGS) View.VISIBLE else View.GONE
        if (screen == Screen.HOME || screen == Screen.SETTINGS) updateNav()
        applyInsets()
    }

    private fun applyInsets() {
        val navShown = bottomNav.visibility == View.VISIBLE
        content.setPadding(insetLeft, insetTop, insetRight, if (navShown) 0 else insetBottom)
        bottomNav.setPadding(insetLeft, 0, insetRight, insetBottom)
    }

    // ---------------------------------------------------------------- home screen

    private fun buildHome(): View {
        val projects = store.all()
        // Project tab is a clean new-project entry point. Existing files live only in Recents.
        val shown = if (tab == Tab.RECENT) projects.sortedByDescending { it.editedAt } else emptyList()

        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = themeBackgroundDrawable()
        }

        // Keep the Projects tab focused on one prominent New Project action.
        page.addView(View(this), LinearLayout.LayoutParams(MATCH, if (tab == Tab.PROJECTS) dp(52) else dp(16)))

        if (tab == Tab.PROJECTS) {
            val resumableProject = projects.firstOrNull { !it.editorStateJson.isNullOrBlank() }
            val interruptedExport = !ExportCoordinator.isExporting && directoryBytes(File(filesDir, "exports")) > 0L
            if (resumableProject != null || interruptedExport) {
                val banner = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(14), dp(10), dp(14), dp(10))
                    background = rounded(0xff141417.toInt(), 12)
                    minimumHeight = dp(68)
                    isClickable = true
                    isFocusable = true
                    contentDescription = if (resumableProject != null) "Resume Draft. Continue ${resumableProject.title}" else "Resume Draft. An interrupted export was found."
                    setOnClickListener {
                        AccessibilityHelper.tick(this)
                        if (resumableProject != null) {
                            openProject = resumableProject
                            navigateTo(Screen.EDITOR)
                            AccessibilityHelper.announce(root, "Resuming ${resumableProject.title}")
                        } else {
                            tab = Tab.RECENT
                            render()
                            AccessibilityHelper.announce(root, "Open your latest project to retry the interrupted export.")
                        }
                    }
                }
                banner.addView(label("Resume Draft", 15f, Color.WHITE, true), LinearLayout.LayoutParams(MATCH, WRAP))
                banner.addView(
                    label(
                        resumableProject?.let { "Continue ${it.title}" } ?: "An interrupted export was found. Open a project to retry.",
                        12f,
                        0xff8e8e93.toInt(),
                        false
                    ),
                    LinearLayout.LayoutParams(MATCH, WRAP)
                )
                page.addView(banner, LinearLayout.LayoutParams(MATCH, dp(68)).apply {
                    setMargins(dp(20), dp(4), dp(20), dp(10))
                })
            }
            page.addView(buildHeroButton(), LinearLayout.LayoutParams(MATCH, WRAP).apply {
                setMargins(dp(20), 0, dp(20), 0)
            })
        }

        // Recent section header
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(20), dp(24), dp(20), dp(8))
        }
        val headerTitle = label(getString(R.string.recent_projects), 18f, Color.WHITE, true)
        ViewCompat.setAccessibilityHeading(headerTitle, true)
        if (tab == Tab.RECENT) {
            header.addView(headerTitle, LinearLayout.LayoutParams(0, WRAP, 1f))
        }
        if (tab == Tab.RECENT && projects.isNotEmpty()) {
            val selectAll = label("Select All", 14f, color(R.color.secondary_text), false).apply {
                gravity = Gravity.CENTER
                minHeight = dp(AccessibilityHelper.MIN_TOUCH_TARGET_DP)
                minWidth = dp(80)
                isClickable = true
                isFocusable = true
                contentDescription = "Select all recent projects"
                setOnClickListener {
                    AccessibilityHelper.tick(this)
                    selectedRecentIds.clear()
                    selectedRecentIds.addAll(projects.map { it.id })
                    render()
                    AccessibilityHelper.announce(root, "All recent projects selected")
                }
            }
            header.addView(selectAll, LinearLayout.LayoutParams(WRAP, WRAP))
        }
        if (tab == Tab.RECENT) {
            page.addView(header, LinearLayout.LayoutParams(MATCH, WRAP))
        }

        if (tab == Tab.RECENT && shown.isEmpty()) {
            page.addView(buildEmptyState(), LinearLayout.LayoutParams(MATCH, 0, 1f))
        } else if (tab == Tab.RECENT) {
            val scroll = ScrollView(this).apply {
                isVerticalScrollBarEnabled = false
                overScrollMode = View.OVER_SCROLL_NEVER
                setBackgroundColor(Color.TRANSPARENT)
            }
            val body = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(16), dp(8), dp(16), dp(24))
            }
            val gap = dp(10)
            val itemWidth =
                (resources.displayMetrics.widthPixels - dp(32) - gap * (COLUMNS - 1)) / COLUMNS
            shown.chunked(COLUMNS).forEach { group ->
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                }
                group.forEachIndexed { index, project ->
                    row.addView(
                        projectItem(project, itemWidth),
                        LinearLayout.LayoutParams(itemWidth, WRAP).apply {
                            if (index > 0) leftMargin = gap
                        }
                    )
                }
                body.addView(row, LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = dp(18) })
            }
            scroll.addView(body, FrameLayout.LayoutParams(MATCH, WRAP))
            page.addView(scroll, LinearLayout.LayoutParams(MATCH, 0, 1f))
        }
        if (tab == Tab.RECENT && selectedRecentIds.isNotEmpty()) {
            val deleteAll = Button(this).apply {
                text = "Delete All"
                contentDescription = "Delete all selected recent projects"
                isAllCaps = false
                minHeight = dp(52)
                minWidth = dp(120)
                setTextColor(Color.WHITE)
                background = rounded(color(R.color.button_matte), 12)
                setOnClickListener {
                    AccessibilityHelper.tick(this)
                    AlertDialog.Builder(this@MainActivity)
                        .setTitle("Delete all recent projects?")
                        .setMessage("This will permanently delete all selected recent project records.")
                        .setPositiveButton("Delete All") { _, _ ->
                            store.deleteAll()
                            selectedRecentIds.clear()
                            render()
                            AccessibilityHelper.announce(root, "All recent projects deleted")
                        }
                        .setNegativeButton(R.string.cancel, null)
                        .show()
                }
            }
            page.addView(deleteAll, LinearLayout.LayoutParams(WRAP, dp(52)).apply {
                gravity = Gravity.END
                setMargins(0, dp(8), dp(20), dp(12))
            })
        }
        return page
    }

    private fun buildHeroButton(): View {
        val hero = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            minimumHeight = dp(168)
            setPadding(dp(20), dp(28), dp(20), dp(28))
            val fill = rounded(color(R.color.button_matte), 20)
            background = RippleDrawable(ColorStateList.valueOf(0x22FFFFFF), fill, null)
            isClickable = true
            isFocusable = true
            contentDescription = getString(R.string.new_project_desc)
            setOnClickListener {
                AccessibilityHelper.tick(this)
                importMedia.launch(Intent(this@MainActivity, MediaImportActivity::class.java))
            }
        }
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        }
        row.addView(icon(R.drawable.ic_add, Color.WHITE), LinearLayout.LayoutParams(dp(48), dp(48)))
        val title = label(getString(R.string.new_project), 21f, Color.WHITE, true)
        title.setPadding(dp(8), 0, 0, 0)
        row.addView(title, LinearLayout.LayoutParams(WRAP, WRAP))
        hero.addView(row, LinearLayout.LayoutParams(WRAP, WRAP))

        val subtitle = label(getString(R.string.new_project_subtitle), 14f, color(R.color.secondary_text), false)
        subtitle.setPadding(0, dp(6), 0, 0)
        subtitle.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        hero.addView(subtitle, LinearLayout.LayoutParams(WRAP, WRAP))
        return hero
    }

    private fun buildEmptyState(): View {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(40), 0, dp(40), dp(48))
        }
        box.addView(icon(R.drawable.ic_projects, color(R.color.thumb_placeholder_icon)), LinearLayout.LayoutParams(dp(48), dp(48)))
        val title = label(getString(R.string.empty_title), 18f, Color.WHITE, true)
        title.gravity = Gravity.CENTER
        title.setPadding(0, dp(16), 0, dp(8))
        box.addView(title, LinearLayout.LayoutParams(MATCH, WRAP))
        val body = label(getString(R.string.empty_body), 14f, color(R.color.secondary_text), false)
        body.gravity = Gravity.CENTER
        box.addView(body, LinearLayout.LayoutParams(MATCH, WRAP))
        return box
    }

    private fun projectItem(project: Project, itemWidth: Int): View {
        val thumbHeight = itemWidth * 10 / 16
        val date = formatDate(project.editedAt)
        val duration = formatDuration(project.durationMs)

        val column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        val thumb = FrameLayout(this).apply {
            background = rounded(color(R.color.button_matte), 12)
            clipToOutline = true
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    outline.setRoundRect(0, 0, view.width, view.height, dp(12).toFloat())
                }
            }
            isClickable = true
            isFocusable = true
            contentDescription = if (tab == Tab.RECENT) "Recent project, last modified $date" else getString(R.string.project_desc, project.title, duration, date)
            setOnLongClickListener {
                showDeleteDialog(project)
                true
            }
            setOnClickListener {
                AccessibilityHelper.tick(this)
                openInEditor(project)
            }
        }
        val image = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            setImageResource(R.drawable.ic_projects)
            setColorFilter(color(R.color.thumb_placeholder_icon))
            val path = project.thumbnailPath
            if (!path.isNullOrBlank()) {
                tag = path
                val cached = thumbnailCache.get(path)
                if (cached != null) {
                    setImageBitmap(cached)
                    clearColorFilter()
                } else if (thumbnailRequests.add(path)) {
                    thumbnailExecutor.execute {
                        val loaded = runCatching { BitmapFactory.decodeFile(path) }.getOrNull()
                        if (loaded != null) thumbnailCache.put(path, loaded)
                        thumbnailRequests.remove(path)
                        thumbnailHandler.post {
                            if (!isFinishing && !isDestroyed && tag == path && loaded != null) {
                                setImageBitmap(loaded)
                                clearColorFilter()
                            }
                        }
                    }
                }
            }
        }
        thumb.addView(image, FrameLayout.LayoutParams(MATCH, MATCH))
        val pill = label(duration, 10f, Color.WHITE, false).apply {
            background = rounded(color(R.color.duration_pill), 8)
            setPadding(dp(6), dp(2), dp(6), dp(2))
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        pill.visibility = if (tab == Tab.RECENT) View.GONE else View.VISIBLE
        thumb.addView(
            pill,
            FrameLayout.LayoutParams(WRAP, WRAP, Gravity.BOTTOM or Gravity.END).apply {
                setMargins(0, 0, dp(6), dp(6))
            }
        )
        column.addView(thumb, LinearLayout.LayoutParams(itemWidth, thumbHeight))

        // Title on its own full-width line; date and the 48dp menu button share the next line.
        // The menu button overlaps the empty space above/below the small date text so the
        // 48x48dp touch target stays intact in a narrow 3-column layout.
        val openClick = View.OnClickListener { openInEditor(project) }
        val titleView = label(project.title, 13f, Color.WHITE, true).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(dp(2), dp(6), dp(2), 0)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            setOnClickListener(openClick)
        }
        titleView.visibility = if (tab == Tab.RECENT) View.GONE else View.VISIBLE
        column.addView(titleView, LinearLayout.LayoutParams(MATCH, WRAP))

        val infoRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val dateView = label(date, 11f, color(R.color.secondary_text), false).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(dp(2), 0, 0, 0)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            setOnClickListener(openClick)
        }
        infoRow.addView(dateView, LinearLayout.LayoutParams(0, WRAP, 1f))

        val menuButton = ImageView(this).apply {
            setImageResource(R.drawable.ic_more_vert)
            setColorFilter(color(R.color.secondary_text))
            scaleType = ImageView.ScaleType.CENTER
            isClickable = true
            isFocusable = true
            contentDescription = getString(R.string.more_options_desc, project.title)
            setOnClickListener {
                AccessibilityHelper.tick(this)
                showProjectMenu(this, project)
            }
        }
        val menuSize = dp(AccessibilityHelper.MIN_TOUCH_TARGET_DP)
        infoRow.addView(
            menuButton,
            LinearLayout.LayoutParams(menuSize, menuSize).apply {
                topMargin = -dp(14)
                bottomMargin = -dp(18)
            }
        )
        column.addView(infoRow, LinearLayout.LayoutParams(MATCH, WRAP))
        return column
    }

    private fun openInEditor(project: Project) {
        openProject = project
        navigateTo(Screen.EDITOR)
    }

    // ---------------------------------------------------------------- project actions

    private fun showProjectMenu(anchor: View, project: Project) {
        val menu = PopupMenu(this, anchor)
        menu.menu.add(0, MENU_RENAME, 0, R.string.menu_rename)
        menu.menu.add(0, MENU_DUPLICATE, 1, R.string.menu_duplicate)
        menu.menu.add(0, MENU_DELETE, 2, R.string.menu_delete)
        menu.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                MENU_RENAME -> showRenameDialog(project)
                MENU_DUPLICATE -> duplicateProject(project)
                MENU_DELETE -> showDeleteDialog(project)
            }
            true
        }
        menu.show()
    }

    private fun showRenameDialog(project: Project) {
        val input = EditText(this).apply {
            setText(project.title)
            setSelection(project.title.length)
            setSingleLine(true)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            contentDescription = getString(R.string.project_name_desc)
            minHeight = dp(AccessibilityHelper.MIN_TOUCH_TARGET_DP)
        }
        val holder = FrameLayout(this).apply { setPadding(dp(24), dp(8), dp(24), 0) }
        holder.addView(input, FrameLayout.LayoutParams(MATCH, WRAP))
        AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle(R.string.rename_title)
            .setView(holder)
            .setPositiveButton(R.string.save) { _, _ ->
                val newTitle = input.text.toString().trim()
                if (newTitle.isNotEmpty()) {
                    store.rename(project.id, newTitle)
                    render()
                    AccessibilityHelper.announce(root, getString(R.string.announce_renamed, newTitle))
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun duplicateProject(project: Project) {
        val copy = store.duplicate(project.id, getString(R.string.copy_suffix))
        if (copy != null) {
            render()
            AccessibilityHelper.announce(root, getString(R.string.announce_duplicated, copy.title))
        }
    }

    private fun showDeleteDialog(project: Project) {
        AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle(R.string.delete_title)
            .setMessage(getString(R.string.delete_message, project.title))
            .setPositiveButton(R.string.menu_delete) { _, _ ->
                store.delete(project.id)
                render()
                AccessibilityHelper.announce(root, getString(R.string.announce_deleted, project.title))
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun createProject(uris: List<Uri>) {
        AccessibilityHelper.announce(root, getString(R.string.announce_creating))
        val progress = AlertDialog.Builder(this).setTitle("Importing media").setMessage("Preparing selected items...").setCancelable(false).create()
        progress.show()
        ioExecutor.execute {
            val project: Project? = try {
                val created = importer.import(uris)
                store.add(created)
                created
            } catch (e: Exception) {
                null
            }
            runOnUiThread {
                progress.dismiss()
                if (isFinishing || isDestroyed) return@runOnUiThread
                if (project == null) {
                    Toast.makeText(this, R.string.import_failed, Toast.LENGTH_LONG).show()
                    AccessibilityHelper.announce(root, getString(R.string.import_failed))
                } else {
                    openProject = project
                    tab = Tab.PROJECTS
                    AccessibilityHelper.announce(
                        root, getString(R.string.announce_created, project.title)
                    )
                    navigateTo(Screen.EDITOR)
                }
            }
        }
    }

    // ---------------------------------------------------------------- bottom nav

    private fun updateNav() {
        bottomNav.removeAllViews()
        val tabHeight = dp(64)
        bottomNav.addView(
            navTab(R.drawable.ic_projects, R.string.tab_projects, R.string.tab_projects_desc, screen == Screen.HOME && tab == Tab.PROJECTS) {
                screen = Screen.HOME
                tab = Tab.PROJECTS
                render()
            },
            LinearLayout.LayoutParams(0, tabHeight, 1f)
        )
        bottomNav.addView(
            navTab(R.drawable.ic_recent, R.string.tab_recent, R.string.tab_recent_desc, screen == Screen.HOME && tab == Tab.RECENT) {
                screen = Screen.HOME
                tab = Tab.RECENT
                render()
            },
            LinearLayout.LayoutParams(0, tabHeight, 1f)
        )
        val settingsTab = navTab(R.drawable.ic_settings, R.string.tab_settings, R.string.tab_settings_desc, screen == Screen.SETTINGS) {
            navigateTo(Screen.SETTINGS)
        }
        settingsNavButton = settingsTab
        bottomNav.addView(settingsTab, LinearLayout.LayoutParams(0, tabHeight, 1f))
    }

    private fun navTab(
        iconRes: Int,
        labelRes: Int,
        descRes: Int,
        selected: Boolean,
        onClick: () -> Unit
    ): View {
        val tint = if (selected) Color.WHITE else color(R.color.secondary_text)
        val baseDesc = getString(descRes)
        val desc = if (selected) getString(R.string.selected_fmt, baseDesc) else baseDesc
        val tabView = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            minimumHeight = dp(AccessibilityHelper.MIN_TOUCH_TARGET_DP)
            isClickable = true
            isFocusable = true
            contentDescription = desc
        }
        tabView.addView(icon(iconRes, tint), LinearLayout.LayoutParams(dp(24), dp(24)))
        val text = label(getString(labelRes), 12f, tint, false)
        text.setPadding(0, dp(2), 0, 0)
        tabView.addView(text, LinearLayout.LayoutParams(WRAP, WRAP))
        val dot = View(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.WHITE)
            }
            visibility = if (selected) View.VISIBLE else View.INVISIBLE
        }
        tabView.addView(dot, LinearLayout.LayoutParams(dp(4), dp(4)).apply { topMargin = dp(3) })
        tabView.setOnClickListener {
            AccessibilityHelper.tick(tabView)
            onClick()
        }
        return tabView
    }

    // ---------------------------------------------------------------- placeholders

    private fun buildSettings(): View {
        val settingsBackground = if (settingsPrefs.getString("theme.mode", "Dark") == "Light") themeBackgroundColor() else Color.BLACK
        val scroll = ScrollView(this).apply { isFillViewport = true; setBackgroundColor(settingsBackground) }
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(28))
            setBackgroundColor(settingsBackground)
        }
        val title = label("Settings", 24f, themeTextColor(), true)
        ViewCompat.setAccessibilityHeading(title, true)
        page.addView(title, LinearLayout.LayoutParams(MATCH, dp(56)))

        page.addView(settingsSection("Default Export Preset"))
        page.addView(settingsChoiceRow("Resolution", "export.default_resolution", listOf("720p", "1080p", "4K"), "1080p"))
        page.addView(settingsChoiceRow("FPS", "export.default_fps", listOf("24", "30", "60"), "30"))
        page.addView(settingsChoiceRow("Quality", "export.default_quality", listOf("Standard", "High", "Max"), "High"))

        page.addView(settingsSection("Default Subtitle & Font"))
        page.addView(settingsChoiceRow(
            "Subtitle font",
            "subtitle.default_font",
            listOf("Noto Nastaliq Urdu (RTL)", "Noto Sans (LTR)"),
            "Noto Sans (LTR)"
        ))
        page.addView(settingsStepperRow("Default caption size", "subtitle.default_size", 22, 12, 72, "sp"))

        page.addView(settingsSection("Accessibility Preferences"))
        page.addView(settingsToggle("Verbose TalkBack Announcements", "accessibility.announcements", true))
        page.addView(settingsToggle("Haptic Feedback", "accessibility.haptics", true))
        page.addView(settingsChoiceRow("Default Step Size", "accessibility.step_size", listOf("1%", "5%", "10%"), "5%"))

        page.addView(settingsSection("Theme"))
        val themeRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        listOf("Black", "Dark", "Light").forEach { mode ->
            themeRow.addView(settingsButton(mode, "Set $mode theme") {
                settingsPrefs.edit().putString("theme.mode", mode).apply()
                render()
                AccessibilityHelper.announce(root, "$mode theme applied")
            }, LinearLayout.LayoutParams(0, dp(48), 1f).apply { rightMargin = dp(6) })
        }
        page.addView(themeRow, LinearLayout.LayoutParams(MATCH, WRAP))
        val customSlots = (0..4).filter { !settingsPrefs.getString("theme.slot.$it", null).isNullOrBlank() }
        customSlots.forEach { slot ->
            page.addView(settingsButton("Custom Theme ${slot + 1}  ·  Change Theme", "Replace custom theme ${slot + 1}") {
                settingsPrefs.edit().putInt("theme.pending_slot", slot).apply()
                themeImagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            }, LinearLayout.LayoutParams(MATCH, dp(48)).apply { topMargin = dp(6) })
        }
        if (customSlots.size < 5) {
            page.addView(settingsButton("Add Custom Theme", "Add a custom background theme. Maximum five themes.") {
                val slot = (0..4).firstOrNull { settingsPrefs.getString("theme.slot.$it", null).isNullOrBlank() } ?: return@settingsButton
                settingsPrefs.edit().putInt("theme.pending_slot", slot).apply()
                themeImagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            }, LinearLayout.LayoutParams(MATCH, dp(48)).apply { topMargin = dp(6) })
        }

        page.addView(settingsSection("Language"))
        val language = settingsPrefs.getString("language", "English") ?: "English"
        page.addView(settingsButton("App Language: $language", "Change app language") {
            val options = arrayOf("English", "اردو")
            AlertDialog.Builder(this).setTitle("App Language")
                .setSingleChoiceItems(options, if (language == "English") 0 else 1) { dialog, which ->
                    settingsPrefs.edit().putString("language", options[which]).apply()
                    dialog.dismiss()
                    recreate()
                }.setNegativeButton(R.string.cancel, null).show()
        }, LinearLayout.LayoutParams(MATCH, dp(48)))

        page.addView(settingsSection("Storage & Cache"))
        val thumbsBytes = directoryBytes(File(filesDir, "thumbs")) + thumbnailMemoryBytes()
        val temporaryBytes = directoryBytes(cacheDir) + directoryBytes(codeCacheDir) +
            directoryBytes(File(filesDir, "exports")) + directoryBytes(File(filesDir, "preview-cache"))
        val thumbnailInfoRow = settingsInfoRow("Thumbnail cache", formatMegabytes(thumbsBytes))
        val temporaryInfoRow = settingsInfoRow("Temporary files", formatMegabytes(temporaryBytes))
        page.addView(thumbnailInfoRow)
        page.addView(temporaryInfoRow)
        page.addView(settingsButton("Clear Cache", "Clear thumbnail and temporary cache files without deleting saved projects") {
            val activeExport = ExportCoordinator.isExporting
            val before = directoryBytes(cacheDir) + directoryBytes(codeCacheDir) +
                directoryBytes(File(filesDir, "thumbs")) + thumbnailMemoryBytes() + directoryBytes(File(filesDir, "preview-cache")) +
                if (activeExport) 0L else directoryBytes(File(filesDir, "exports"))
            AlertDialog.Builder(this).setTitle("Clear Cache?")
                .setMessage(if (activeExport) {
                    "Thumbnail and app cache files will be cleared. Active export files will be kept. Saved projects and drafts will remain."
                } else {
                    "Thumbnail and temporary files will be cleared. Saved projects and editing drafts will remain."
                })
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton("Clear") { _, _ ->
                    runCatching { cacheDir.deleteRecursively(); cacheDir.mkdirs() }
                    runCatching { codeCacheDir.deleteRecursively(); codeCacheDir.mkdirs() }
                    runCatching { File(filesDir, "thumbs").deleteRecursively(); File(filesDir, "thumbs").mkdirs() }
                    runCatching { File(filesDir, "preview-cache").deleteRecursively() }
                    if (!ExportCoordinator.isExporting) runCatching { File(filesDir, "exports").deleteRecursively(); File(filesDir, "exports").mkdirs() }
                    thumbnailCache.snapshot().values.forEach { bitmap -> if (!bitmap.isRecycled) runCatching { bitmap.recycle() } }
                    thumbnailCache.evictAll()
                    thumbnailRequests.clear()
                    val after = directoryBytes(cacheDir) + directoryBytes(codeCacheDir) +
                        directoryBytes(File(filesDir, "thumbs")) + thumbnailMemoryBytes() + directoryBytes(File(filesDir, "preview-cache")) +
                        if (ExportCoordinator.isExporting) 0L else directoryBytes(File(filesDir, "exports"))
                    val freedMb = ((before - after).coerceAtLeast(0L)) / 1048576f
                    updateSettingsInfoRow(thumbnailInfoRow, formatMegabytes(directoryBytes(File(filesDir, "thumbs")) + thumbnailMemoryBytes()))
                    updateSettingsInfoRow(temporaryInfoRow, formatMegabytes(
                        directoryBytes(cacheDir) + directoryBytes(codeCacheDir) +
                            directoryBytes(File(filesDir, "exports")) + directoryBytes(File(filesDir, "preview-cache"))
                    ))
                    AccessibilityHelper.announce(
                        root,
                        "Cache cleared, ${String.format(Locale.US, "%.2f", freedMb)} megabytes freed"
                    )
                }.show()
        }, LinearLayout.LayoutParams(MATCH, dp(52)).apply { topMargin = dp(6) })

        page.addView(settingsSection("Privacy & Permissions"))
        mediaPermissionStatusRow = settingsInfoRow("Selected media access", currentMediaPermissionSummary())
        page.addView(mediaPermissionStatusRow)
        page.addView(settingsButton("Manage Selected Media", "Open Android settings to manage full or partial photo and video access") {
            runCatching {
                startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
            }.onFailure { AccessibilityHelper.announce(root, "Could not open Android app permission settings") }
        }, LinearLayout.LayoutParams(MATCH, dp(48)))
        val microphoneGranted = checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        microphonePermissionStatusRow = settingsInfoRow("Microphone permission", if (microphoneGranted) "Granted" else "Not granted")
        page.addView(microphonePermissionStatusRow)
        microphonePermissionButton = null
        if (!microphoneGranted) {
            val micButton = settingsButton("Grant Microphone Permission", "Request microphone permission for voice recording") {
                microphonePermissionLauncher.launch(android.Manifest.permission.RECORD_AUDIO)
            }
            microphonePermissionButton = micButton
            page.addView(micButton, LinearLayout.LayoutParams(MATCH, dp(48)))
        }

        page.addView(settingsSection("Notifications"))
        page.addView(settingsToggle("Update notifications", "notifications.updates", true))

        page.addView(settingsSection("About & Diagnostics"))
        page.addView(settingsInfoRow("App name", "Vision Craft Studio"))
        page.addView(settingsInfoRow("Version", "${BuildConfig.VERSION_NAME}  ·  Code ${BuildConfig.VERSION_CODE}"))
        page.addView(settingsInfoRow("Package ID", "com.personal.aivideostudio"))
        page.addView(settingsButton("Share Export Diagnostic Log", "Share the latest saved export failure report") {
            val report = File(filesDir, "export_crash_log.txt")
            if (!report.exists() || report.length() == 0L) {
                AccessibilityHelper.announce(root, "No export diagnostic log is available.")
            } else {
                runCatching {
                    val uri = androidx.core.content.FileProvider.getUriForFile(this, "$packageName.fileprovider", report)
                    val share = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_STREAM, uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    startActivity(Intent.createChooser(share, "Share export diagnostic log"))
                }.onFailure { AccessibilityHelper.announce(root, "Could not share export diagnostic log.") }
            }
        }, LinearLayout.LayoutParams(MATCH, dp(48)).apply { topMargin = dp(6) })
        page.addView(settingsButton("Check for App Updates", "Check for a newer app version") { checkForAppUpdate() }, LinearLayout.LayoutParams(MATCH, dp(48)).apply { topMargin = dp(6) })

        scroll.addView(page, ViewGroup.LayoutParams(MATCH, WRAP))
        return scroll
    }

    private fun settingsChoiceRow(title: String, key: String, options: List<String>, defaultValue: String): View {
        val current = settingsPrefs.getString(key, defaultValue) ?: defaultValue
        lateinit var choiceButton: Button
        choiceButton = settingsButton("$title: $current", "Choose $title. Current value $current") {
            val selected = options.indexOf(settingsPrefs.getString(key, defaultValue)).coerceAtLeast(0)
            AlertDialog.Builder(this).setTitle(title)
                .setSingleChoiceItems(options.toTypedArray(), selected) { dialog, which ->
                    val chosen = options[which]
                    settingsPrefs.edit().putString(key, chosen).apply()
                    choiceButton.text = "$title: $chosen"
                    choiceButton.contentDescription = "Choose $title. Current value $chosen"
                    dialog.dismiss()
                    AccessibilityHelper.announce(root, "$title set to $chosen")
                }.setNegativeButton(R.string.cancel, null).show()
        }
        choiceButton.minHeight = dp(48)
        return choiceButton
    }

    private fun settingsStepperRow(title: String, key: String, defaultValue: Int, minimum: Int, maximum: Int, suffix: String): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(3), 0, dp(3))
        }
        val current = settingsPrefs.getInt(key, defaultValue).coerceIn(minimum, maximum)
        lateinit var value: Button
        fun update(next: Int) {
            val safe = next.coerceIn(minimum, maximum)
            settingsPrefs.edit().putInt(key, safe).apply()
            value.text = "$safe $suffix"
            value.contentDescription = "$title $safe $suffix. Tap to enter an exact value."
            AccessibilityHelper.announce(root, "$title $safe $suffix")
        }
        value = settingsButton("$current $suffix", "$title $current $suffix. Tap to enter an exact value.") {
            val field = EditText(this).apply {
                inputType = android.text.InputType.TYPE_CLASS_NUMBER
                setText(settingsPrefs.getInt(key, defaultValue).toString())
                selectAll()
            }
            AlertDialog.Builder(this).setTitle("Set $title").setView(field)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton("Apply") { _, _ ->
                    field.text.toString().toIntOrNull()?.let { update(it) }
                        ?: AccessibilityHelper.announce(root, "Enter a valid number.")
                }.show()
        }
        row.addView(settingsButton("+1", "Increase $title by one $suffix") {
            update(settingsPrefs.getInt(key, defaultValue) + 1)
        }, LinearLayout.LayoutParams(0, dp(52), 1f))
        row.addView(value, LinearLayout.LayoutParams(0, dp(52), 1f))
        row.addView(settingsButton("-1", "Decrease $title by one $suffix") {
            update(settingsPrefs.getInt(key, defaultValue) - 1)
        }, LinearLayout.LayoutParams(0, dp(52), 1f))
        return row
    }

    private fun updateSettingsInfoRow(row: View, subtitle: String) {
        (row as? LinearLayout)?.getChildAt(1)?.let { child ->
            (child as? TextView)?.text = subtitle
        }
    }

    private fun settingsInfoRow(title: String, subtitle: String): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(8))
            background = rounded(
                if (settingsPrefs.getString("theme.mode", "Dark") == "Light") 0xffe5e5e5.toInt() else 0xff0c0c0f.toInt(),
                10
            )
            minimumHeight = dp(48)
        }
        row.addView(label(title, 14f, themeTextColor(), true), LinearLayout.LayoutParams(MATCH, WRAP))
        row.addView(label(subtitle, 12f, themeSecondaryText(), false), LinearLayout.LayoutParams(MATCH, WRAP))
        return row
    }

    private fun directoryBytes(directory: File): Long =
        runCatching { if (directory.exists()) directory.walkTopDown().filter { it.isFile }.sumOf { it.length() } else 0L }.getOrDefault(0L)

    private fun thumbnailMemoryBytes(): Long =
        thumbnailCache.snapshot().values.sumOf { bitmap ->
            runCatching { if (!bitmap.isRecycled) bitmap.allocationByteCount.toLong() else 0L }.getOrDefault(0L)
        }

    private fun formatMegabytes(bytes: Long): String =
        String.format(Locale.US, "%.2f MB", bytes.coerceAtLeast(0L) / 1048576f)

    private fun settingsSection(title: String): TextView = label(title, 17f, themeTextColor(), true).apply {
        setPadding(0, dp(22), 0, dp(8))
        ViewCompat.setAccessibilityHeading(this, true)
    }

    private fun settingsButton(text: String, description: String, action: () -> Unit): Button = Button(this).apply {
        this.text = text
        contentDescription = description
        isAllCaps = false
        minHeight = dp(48)
        setTextColor(themeTextColor())
        minWidth = dp(48)
        background = rounded(if (settingsPrefs.getString("theme.mode", "Dark") == "Light") 0xffe5e5e5.toInt() else 0xff141417.toInt(), 10)
        setOnClickListener {
            if (settingsPrefs.getBoolean("accessibility.haptics", true)) AccessibilityHelper.tick(this)
            action()
        }
    }

    private fun settingsToggle(title: String, key: String, default: Boolean): View {
        val enabled = settingsPrefs.getBoolean(key, default)
        lateinit var toggleButton: Button
        toggleButton = settingsButton(
            (if (enabled) "On  ·  " else "Off  ·  ") + title,
            "$title, currently ${if (enabled) "on" else "off"}. Activate to toggle."
        ) {
            if (key == "notifications.updates" && !settingsPrefs.getBoolean(key, default) && Build.VERSION.SDK_INT >= 33 && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                notificationPermissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                return@settingsButton
            }
            val next = !settingsPrefs.getBoolean(key, default)
            settingsPrefs.edit().putBoolean(key, next).apply()
            toggleButton.text = (if (next) "On  ·  " else "Off  ·  ") + title
            toggleButton.contentDescription = "$title, currently ${if (next) "on" else "off"}. Activate to toggle."
            toggleButton.isSelected = next
            AccessibilityHelper.announce(root, "$title " + if (next) "enabled" else "disabled")
        }
        toggleButton.isSelected = enabled
        if (key == "notifications.updates") notificationsToggleButton = toggleButton
        return toggleButton
    }

    private fun themeBackgroundColor(): Int = when (settingsPrefs.getString("theme.mode", "Dark")) {
        "Black" -> Color.BLACK
        "Light" -> 0xfff5f5f5.toInt()
        else -> 0xff0c0c0f.toInt()
    }

    private fun loadThemeBackgroundBitmap(rawUri: String): Bitmap? {
        if (cachedThemeImageUri == rawUri && cachedThemeImageBitmap?.isRecycled == false) return cachedThemeImageBitmap
        val decoded = runCatching {
            val uri = Uri.parse(rawUri)
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 1440) sample *= 2
            contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
            }
        }.getOrNull()
        if (decoded != null) {
            cachedThemeImageBitmap?.takeIf { it !== decoded }?.recycle()
            cachedThemeImageUri = rawUri
            cachedThemeImageBitmap = decoded
        }
        return decoded
    }

    private fun themeBackgroundDrawable(): android.graphics.drawable.Drawable {
        val slot = settingsPrefs.getInt("theme.active_slot", -1)
        val uri = if (settingsPrefs.getString("theme.mode", "Dark") == "Custom" && slot in 0..4) settingsPrefs.getString("theme.slot.$slot", null) else null
        val bitmap = uri?.let { loadThemeBackgroundBitmap(it) }
        return if (bitmap != null) BitmapDrawable(resources, bitmap).also { it.alpha = 170 } else android.graphics.drawable.ColorDrawable(themeBackgroundColor())
    }

    private fun themeTextColor(): Int = if (settingsPrefs.getString("theme.mode", "Dark") == "Light") Color.BLACK else Color.WHITE
    private fun themeSecondaryText(): Int = if (settingsPrefs.getString("theme.mode", "Dark") == "Light") 0xff555555.toInt() else 0xff8e8e93.toInt()

    private fun notifyUpdateAvailable(tag: String) {
        runCatching {
            val channelId = "vcs_updates"
            if (Build.VERSION.SDK_INT >= 26) {
                val channel = android.app.NotificationChannel(channelId, "App updates", android.app.NotificationManager.IMPORTANCE_DEFAULT)
                getSystemService(android.app.NotificationManager::class.java).createNotificationChannel(channel)
            }
            val openIntent = Intent(this, MainActivity::class.java)
            val pending = PendingIntent.getActivity(this, 120181, openIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val notification = NotificationCompat.Builder(this, channelId)
                .setSmallIcon(R.drawable.ic_projects)
                .setContentTitle("Vision Craft Studio update")
                .setContentText("Version $tag is available")
                .setContentIntent(pending)
                .setAutoCancel(true)
                .build()
            NotificationManagerCompat.from(this).notify(120181, notification)
        }
    }

    private fun checkForAppUpdate() {
        AccessibilityHelper.announce(root, "Checking for app updates")
        ioExecutor.execute {
            val result = runCatching {
                val connection = java.net.URL("https://api.github.com/repos/attaurrehman91370-bot/rehman-vision/releases/latest").openConnection() as java.net.HttpURLConnection
                connection.connectTimeout = 10000
                connection.readTimeout = 10000
                connection.setRequestProperty("Accept", "application/vnd.github+json")
                val responseCode = connection.responseCode
                if (responseCode == 404) {
                    connection.disconnect()
                    return@runCatching "" to null
                }
                if (responseCode !in 200..299) throw java.io.IOException("GitHub update service returned HTTP $responseCode")
                val json = org.json.JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
                connection.disconnect()
                val tag = json.optString("tag_name")
                val asset = json.optJSONArray("assets")?.let { assets -> (0 until assets.length()).map { assets.getJSONObject(it) }.firstOrNull { it.optString("name").endsWith(".apk", true) } }
                tag to asset?.optString("browser_download_url")
            }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                result.onSuccess { (tag, url) ->
                    if (url.isNullOrBlank()) {
                        AlertDialog.Builder(this).setTitle("App Update").setMessage("No APK release is available yet.").setPositiveButton("OK", null).show()
                    } else if (AppVersionComparator.isNewer(tag, BuildConfig.VERSION_NAME)) {
                        if (settingsPrefs.getBoolean("notifications.updates", true)) notifyUpdateAvailable(tag)
                        AlertDialog.Builder(this).setTitle("Update available").setMessage("Version $tag is available.").setNegativeButton(R.string.cancel, null).setPositiveButton("Download") { _, _ ->
                            val request = android.app.DownloadManager.Request(Uri.parse(url)).setTitle("Vision Craft Studio update").setDescription("Downloading update APK").setNotificationVisibility(android.app.DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED).setDestinationInExternalFilesDir(this, android.os.Environment.DIRECTORY_DOWNLOADS, "VisionCraftStudio-update.apk")
                            val manager = getSystemService(android.app.DownloadManager::class.java)
                            val id = manager.enqueue(request)
                            settingsPrefs.edit().putLong("update.download_id", id).apply()
                            AccessibilityHelper.announce(root, "Update download started")
                        }.show()
                    } else {
                        AlertDialog.Builder(this).setTitle("App Update").setMessage("You are using the latest version.").setPositiveButton("OK", null).show()
                    }
                }.onFailure {
                    AlertDialog.Builder(this).setTitle("Update check failed").setMessage(it.message ?: "Check your internet connection.").setPositiveButton("OK", null).show()
                }
            }
        }
    }

    private fun buildPlaceholder(title: String, body: String): View {
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.BLACK)
            setPadding(dp(24), dp(24), dp(24), dp(24))
        }
        val titleView = label(title, 24f, Color.WHITE, true)
        ViewCompat.setAccessibilityHeading(titleView, true)
        page.addView(titleView, LinearLayout.LayoutParams(MATCH, WRAP))
        val bodyView = label(body, 16f, color(R.color.secondary_text), false)
        bodyView.setPadding(0, dp(16), 0, dp(16))
        page.addView(bodyView, LinearLayout.LayoutParams(MATCH, WRAP))

        val back = Button(this).apply {
            text = getString(R.string.back_to_home)
            contentDescription = getString(R.string.back_to_home)
            isAllCaps = false
            minHeight = dp(AccessibilityHelper.MIN_TOUCH_TARGET_DP)
            minWidth = dp(AccessibilityHelper.MIN_TOUCH_TARGET_DP)
            setTextColor(Color.WHITE)
            background = rounded(color(R.color.button_matte), 12)
            setOnClickListener {
                AccessibilityHelper.tick(this)
                navigateTo(Screen.HOME)
            }
        }
        page.addView(back, LinearLayout.LayoutParams(MATCH, dp(AccessibilityHelper.MIN_TOUCH_TARGET_DP)))
        return page
    }

    // ---------------------------------------------------------------- helpers

    private fun label(value: CharSequence, sizeSp: Float, textColor: Int, bold: Boolean): TextView =
        TextView(this).apply {
            text = value
            textSize = sizeSp
            val resolvedTextColor = if (settingsPrefs.getString("theme.mode", "Dark") == "Light") {
                when (textColor) { Color.WHITE -> Color.BLACK; Color.LTGRAY -> 0xff555555.toInt(); else -> textColor }
            } else textColor
            setTextColor(resolvedTextColor)
            if (bold) setTypeface(typeface, Typeface.BOLD)
        }

    private fun icon(resId: Int, tint: Int): ImageView = ImageView(this).apply {
        setImageResource(resId)
        setColorFilter(tint)
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    private fun rounded(fill: Int, radiusDp: Int): GradientDrawable = GradientDrawable().apply {
        setColor(fill)
        cornerRadius = dp(radiusDp).toFloat()
    }

    private fun color(resId: Int): Int = getColor(resId)

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density + 0.5f).toInt()

    private fun formatDuration(ms: Long): String {
        val totalSeconds = ms / 1000
        return String.format(Locale.US, "%02d:%02d", totalSeconds / 60, totalSeconds % 60)
    }

    private fun formatDate(millis: Long): String =
        SimpleDateFormat("d MMM yyyy, HH:mm", Locale.getDefault()).format(Date(millis))

    companion object {
        private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
        private const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
        private const val COLUMNS = 3
        private const val MENU_RENAME = 1
        private const val MENU_DUPLICATE = 2
        private const val MENU_DELETE = 3
    }
}
