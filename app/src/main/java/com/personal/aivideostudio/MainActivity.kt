package com.personal.aivideostudio

import android.app.AlertDialog
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.graphics.drawable.LayerDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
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
import androidx.core.content.FileProvider
import androidx.core.app.NotificationManagerCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.media3.common.util.UnstableApi
import com.personal.aivideostudio.data.MediaImporter
import com.personal.aivideostudio.data.Project
import com.personal.aivideostudio.data.ProjectStore
import com.personal.aivideostudio.ui.AccessibilityHelper
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@UnstableApi
class MainActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLocale.wrap(newBase))
    }


    private enum class Screen { HOME, EDITOR, SETTINGS }
    private enum class Tab { PROJECTS, RECENT }

    private lateinit var root: LinearLayout
    private lateinit var content: FrameLayout
    private lateinit var bottomNav: LinearLayout
    private lateinit var store: ProjectStore
    private lateinit var importer: MediaImporter

    private val ioExecutor = Executors.newSingleThreadExecutor()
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
        AccessibilityHelper.announce(root, if (granted) "Update notifications enabled" else "Notification permission not granted")
        render()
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

    // Keep only one screen-sized custom theme bitmap; never decode the source at full resolution.
    private var cachedThemeBitmapUri: String? = null
    private var cachedThemeBitmap: android.graphics.Bitmap? = null

    private val importMedia = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == RESULT_OK) {
            val uris = result.data?.getStringArrayListExtra(MediaImportActivity.EXTRA_SELECTED_URIS).orEmpty().mapNotNull { runCatching { Uri.parse(it) }.getOrNull() }
            if (uris.isNotEmpty()) createProject(uris)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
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
                    navigateTo(Screen.HOME)
                } else {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                }
            }
        })

        androidx.core.content.ContextCompat.registerReceiver(this, updateDownloadReceiver, android.content.IntentFilter(android.app.DownloadManager.ACTION_DOWNLOAD_COMPLETE), androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED)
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
            if (!settingsPrefs.getString("update.pending_uri", null).isNullOrBlank() && (packageManager.canRequestPackageInstalls())) installPendingUpdate()
        }
        if (::store.isInitialized) {
            val id = editorReturnProjectId
            if (id != null) {
                store.touch(id)
                editorReturnProjectId = null
                render()
            }
        }
    }

    override fun onDestroy() {
        if (downloadReceiverRegistered) runCatching { unregisterReceiver(updateDownloadReceiver) }
        cachedThemeBitmap = null
        cachedThemeBitmapUri = null
        super.onDestroy()
        ioExecutor.shutdown()
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) {
            cachedThemeBitmap = null
            cachedThemeBitmapUri = null
        }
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
        if (!packageManager.canRequestPackageInstalls()) {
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
        bottomNav.visibility = if (screen == Screen.HOME) View.VISIBLE else View.GONE
        if (screen == Screen.HOME) updateNav()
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
        // Recent: last edited first. Projects: newest created first. Both list every project.
        val shown = if (tab == Tab.RECENT) projects else projects.sortedByDescending { it.createdAt }

        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = themeBackgroundDrawable()
        }

        // Clean breathing room below the camera cutout (no title, no search icon).
        page.addView(View(this), LinearLayout.LayoutParams(MATCH, dp(16)))

        val heroButton = buildHeroButton()
        page.addView(heroButton, LinearLayout.LayoutParams(MATCH, WRAP).apply {
            setMargins(dp(20), 0, dp(20), 0)
        })
        page.post {
            val params = heroButton.layoutParams as? LinearLayout.LayoutParams ?: return@post
            params.height = ((page.width - dp(40)) * 0.32f).toInt()
                .coerceIn(dp(112), dp(144))
            heroButton.layoutParams = params
        }

        // Section header
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(20), dp(24), dp(20), dp(8))
        }
        val headerTitle = label(getString(R.string.recent_projects), 18f, Color.WHITE, true)
        ViewCompat.setAccessibilityHeading(headerTitle, true)
        header.addView(headerTitle, LinearLayout.LayoutParams(0, WRAP, 1f))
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
        if (projects.isNotEmpty() && tab == Tab.PROJECTS) {
            val seeAll = label(getString(R.string.see_all), 14f, color(R.color.secondary_text), false).apply {
                gravity = Gravity.CENTER_VERTICAL or Gravity.END
                minHeight = dp(AccessibilityHelper.MIN_TOUCH_TARGET_DP)
                minWidth = dp(AccessibilityHelper.MIN_TOUCH_TARGET_DP)
                contentDescription = getString(R.string.see_all_desc)
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    AccessibilityHelper.tick(this)
                    tab = Tab.PROJECTS
                    render()
                }
            }
            header.addView(seeAll, LinearLayout.LayoutParams(WRAP, WRAP))
        }
        page.addView(header, LinearLayout.LayoutParams(MATCH, WRAP))

        if (shown.isEmpty()) {
            page.addView(buildEmptyState(), LinearLayout.LayoutParams(MATCH, 0, 1f))
        } else {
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
                text = getString(R.string.delete_all)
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
                        .setPositiveButton(R.string.delete_all) { _, _ ->
                            val deletedCount = selectedRecentIds.size
                            store.deleteMany(selectedRecentIds.toList())
                            selectedRecentIds.clear()
                            render()
                            AccessibilityHelper.announce(root, "$deletedCount selected projects deleted")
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
            minimumHeight = dp(112)
            setPadding(dp(12), dp(12), dp(12), dp(12))
            val fill = rounded(Color.WHITE, 10)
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
        row.addView(icon(R.drawable.ic_add, Color.BLACK), LinearLayout.LayoutParams(dp(28), dp(28)))
        val title = label(getString(R.string.new_project), 20f, Color.BLACK, true)
        title.setPadding(dp(8), 0, 0, 0)
        row.addView(title, LinearLayout.LayoutParams(WRAP, WRAP))
        hero.addView(row, LinearLayout.LayoutParams(WRAP, WRAP))

        val subtitle = label(getString(R.string.new_project_subtitle), 14f, 0xff444444.toInt(), false)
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
        val bitmap = project.thumbnailPath?.let { path ->
            runCatching {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(path, bounds)
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                    null
                } else {
                    val decodeOptions = BitmapFactory.Options().apply {
                        inSampleSize = BitmapDecodeSizing.inSampleSize(
                            bounds.outWidth,
                            bounds.outHeight,
                            maxOf(itemWidth, thumbHeight).coerceAtLeast(1)
                        )
                        inPreferredConfig = Bitmap.Config.RGB_565
                    }
                    BitmapFactory.decodeFile(path, decodeOptions)
                }
            }.getOrNull()
        }
        if (bitmap != null) {
            val image = ImageView(this).apply {
                setImageBitmap(bitmap)
                scaleType = ImageView.ScaleType.CENTER_CROP
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            thumb.addView(image, FrameLayout.LayoutParams(MATCH, MATCH))
        } else {
            thumb.addView(
                icon(R.drawable.ic_projects, color(R.color.thumb_placeholder_icon)),
                FrameLayout.LayoutParams(dp(32), dp(32), Gravity.CENTER)
            )
        }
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
            var importFailure: Exception? = null
            val project: Project? = try {
                require(uris.isNotEmpty()) { "No media was selected." }
                val created = importer.import(uris)
                store.add(created)
                created
            } catch (e: Exception) {
                importFailure = e
                CrashDiagnostics.recordNonFatal(this, "media-import", e)
                null
            }
            runOnUiThread {
                progress.dismiss()
                if (isFinishing || isDestroyed) return@runOnUiThread
                if (project == null) {
                    val detail = importFailure?.message?.take(120)
                    val message = if (detail.isNullOrBlank()) getString(R.string.import_failed)
                        else getString(R.string.import_failed) + "\n" + detail
                    Toast.makeText(this, message, Toast.LENGTH_LONG).show()
                    AccessibilityHelper.announce(root, message)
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
            navTab(R.drawable.ic_projects, R.string.tab_projects, R.string.tab_projects_desc, tab == Tab.PROJECTS) {
                tab = Tab.PROJECTS
                render()
            },
            LinearLayout.LayoutParams(0, tabHeight, 1f)
        )
        bottomNav.addView(
            navTab(R.drawable.ic_recent, R.string.tab_recent, R.string.tab_recent_desc, tab == Tab.RECENT) {
                tab = Tab.RECENT
                render()
            },
            LinearLayout.LayoutParams(0, tabHeight, 1f)
        )
        bottomNav.addView(
            navTab(R.drawable.ic_settings, R.string.tab_settings, R.string.tab_settings_desc, false) {
                navigateTo(Screen.SETTINGS)
            },
            LinearLayout.LayoutParams(0, tabHeight, 1f)
        )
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
        val scroll = ScrollView(this).apply { isFillViewport = true; setBackgroundColor(themeBackgroundColor()) }
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(20), dp(20), dp(28))
            setBackgroundColor(themeBackgroundColor())
        }
        page.addView(label("Settings", 24f, themeTextColor(), true), LinearLayout.LayoutParams(MATCH, dp(56)))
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
            AlertDialog.Builder(this).setTitle("App Language").setSingleChoiceItems(options, if (language == "English") 0 else 1) { dialog, which ->
                settingsPrefs.edit().putString("language", options[which]).apply()
                dialog.dismiss()
                recreate()
                AccessibilityHelper.announce(root, "Language set to " + options[which])
            }.setNegativeButton(R.string.cancel, null).show()
        }, LinearLayout.LayoutParams(MATCH, dp(48)))
        page.addView(settingsSection("Performance"))
        page.addView(label("Booster reduces media thumbnail memory use and clears temporary thumbnail cache when Android reports memory pressure. Export quality is unchanged.", 13f, themeSecondaryText(), false))
        page.addView(settingsToggle("Performance Booster", "performance.booster", false))
        page.addView(settingsSection("Accessibility"))
        page.addView(settingsToggle("TalkBack announcements", "accessibility.announcements", true))
        page.addView(settingsToggle("Touch haptics", "accessibility.haptics", true))
        page.addView(settingsSection("Storage"))
        val cacheBytes = runCatching { cacheDir.walkTopDown().filter { it.isFile }.sumOf { it.length() } }.getOrDefault(0L)
        page.addView(label("Temporary cache: " + android.text.format.Formatter.formatShortFileSize(this, cacheBytes), 13f, themeSecondaryText(), false))
        page.addView(settingsButton("Clear Temporary Cache", "Clear temporary cache files") {
            AlertDialog.Builder(this).setTitle("Clear temporary cache?").setMessage("Export previews and temporary files will be removed. Saved projects will remain.").setNegativeButton(R.string.cancel, null).setPositiveButton("Clear") { _, _ ->
                runCatching { cacheDir.deleteRecursively(); cacheDir.mkdirs() }
                render()
                AccessibilityHelper.announce(root, "Temporary cache cleared")
            }.show()
        }, LinearLayout.LayoutParams(MATCH, dp(48)).apply { topMargin = dp(6) })
        page.addView(settingsSection("Notifications"))
        page.addView(settingsToggle("Update notifications", "notifications.updates", true))
        page.addView(settingsSection("Privacy"))
        page.addView(label("Projects and editing drafts are stored locally on this device. Media access is requested only when you import or select media.", 13f, themeSecondaryText(), false))
        page.addView(settingsSection("Diagnostics"))
        page.addView(label("Crash reports stay on this device unless you choose to share them. Media filenames and content URIs are redacted.", 13f, themeSecondaryText(), false))
        page.addView(settingsButton("Share Crash Report", "Share the latest app crash diagnostic report") {
            val report = CrashDiagnostics.latestReport(this)
            if (report == null) {
                Toast.makeText(this, "No crash report is available yet", Toast.LENGTH_SHORT).show()
            } else {
                runCatching {
                    val reportUri = FileProvider.getUriForFile(this, "$packageName.fileprovider", report)
                    startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_STREAM, reportUri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }, "Share crash report"))
                }.onFailure { Toast.makeText(this, "Could not share crash report", Toast.LENGTH_SHORT).show() }
            }
        }, LinearLayout.LayoutParams(MATCH, dp(48)).apply { topMargin = dp(6) })
        page.addView(settingsSection("About"))
        page.addView(label("Vision Craft Studio  ·  Version " + BuildConfig.VERSION_NAME, 13f, themeSecondaryText(), false))
        page.addView(settingsButton("Check for App Updates", "Check for a newer app version") { checkForAppUpdate() }, LinearLayout.LayoutParams(MATCH, dp(48)).apply { topMargin = dp(6) })
        page.addView(settingsButton("Back", "Return to projects") { navigateTo(Screen.HOME) }, LinearLayout.LayoutParams(MATCH, dp(48)).apply { topMargin = dp(14) })
        scroll.addView(page, ViewGroup.LayoutParams(MATCH, WRAP))
        return scroll
    }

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
        background = rounded(if (settingsPrefs.getString("theme.mode", "Dark") == "Light") 0xffe5e5e5.toInt() else 0xff101012.toInt(), 10)
        setOnClickListener {
            if (settingsPrefs.getBoolean("accessibility.haptics", true)) AccessibilityHelper.tick(this)
            action()
        }
    }

    private fun settingsToggle(title: String, key: String, default: Boolean): View {
        val enabled = settingsPrefs.getBoolean(key, default)
        return settingsButton((if (enabled) "On  ·  " else "Off  ·  ") + title, "Toggle $title") {
            if (key == "notifications.updates" && !enabled && Build.VERSION.SDK_INT >= 33 && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                notificationPermissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                return@settingsButton
            }
            settingsPrefs.edit().putBoolean(key, !settingsPrefs.getBoolean(key, default)).apply()
            render()
            AccessibilityHelper.announce(root, "$title " + if (!enabled) "enabled" else "disabled")
        }.also { it.isSelected = enabled }
    }

    private fun themeBackgroundColor(): Int = when (settingsPrefs.getString("theme.mode", "Dark")) {
        "Black" -> Color.BLACK
        "Light" -> 0xfff5f5f5.toInt()
        else -> 0xff050506.toInt()
    }

    private fun themeBackgroundDrawable(): android.graphics.drawable.Drawable {
        val slot = settingsPrefs.getInt("theme.active_slot", -1)
        val uri = if (settingsPrefs.getString("theme.mode", "Dark") == "Custom" && slot in 0..4) {
            settingsPrefs.getString("theme.slot.$slot", null)
        } else null
        if (uri.isNullOrBlank()) return android.graphics.drawable.ColorDrawable(themeBackgroundColor())

        val bitmap = if (cachedThemeBitmapUri == uri && cachedThemeBitmap != null) {
            cachedThemeBitmap
        } else {
            cachedThemeBitmap = null
            cachedThemeBitmapUri = null
            runCatching {
                val parsed = Uri.parse(uri)
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                contentResolver.openInputStream(parsed)?.use { BitmapFactory.decodeStream(it, null, bounds) }
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
                val maxEdge = maxOf(resources.displayMetrics.widthPixels, resources.displayMetrics.heightPixels)
                    .coerceIn(512, 2048)
                val options = BitmapFactory.Options().apply {
                    inSampleSize = BitmapDecodeSizing.inSampleSize(bounds.outWidth, bounds.outHeight, maxEdge)
                    inPreferredConfig = android.graphics.Bitmap.Config.RGB_565
                }
                contentResolver.openInputStream(parsed)?.use { BitmapFactory.decodeStream(it, null, options) }
            }.getOrNull()?.also {
                cachedThemeBitmapUri = uri
                cachedThemeBitmap = it
            }
        }
        return if (bitmap != null) LayerDrawable(arrayOf(
            android.graphics.drawable.ColorDrawable(Color.BLACK),
            BitmapDrawable(resources, bitmap).also { it.alpha = 128 }
        )) else android.graphics.drawable.ColorDrawable(themeBackgroundColor())
    }

    private fun themeTextColor(): Int = if (settingsPrefs.getString("theme.mode", "Dark") == "Light") Color.BLACK else Color.WHITE
    private fun themeSecondaryText(): Int = if (settingsPrefs.getString("theme.mode", "Dark") == "Light") 0xff555555.toInt() else Color.LTGRAY

    private fun notifyUpdateAvailable(tag: String) {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        runCatching {
            val channelId = "vcs_updates"
            val channel = android.app.NotificationChannel(channelId, "App updates", android.app.NotificationManager.IMPORTANCE_DEFAULT)
            getSystemService(android.app.NotificationManager::class.java).createNotificationChannel(channel)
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
        SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(Date(millis))

    companion object {
        private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
        private const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
        private const val COLUMNS = 3
        private const val MENU_RENAME = 1
        private const val MENU_DUPLICATE = 2
        private const val MENU_DELETE = 3
    }
}
