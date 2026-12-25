package com.personal.aivideostudio

import android.Manifest
import android.app.Activity
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.GridView
import android.widget.ProgressBar
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import com.personal.aivideostudio.ui.AccessibilityHelper
import java.util.Locale
import java.text.SimpleDateFormat
import java.util.Date
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.ConcurrentHashMap
import android.util.LruCache

private data class ImportMediaItem(
    val uri: Uri,
    val name: String,
    val isVideo: Boolean,
    val durationMs: Long,
    val dateAdded: Long,
    val album: String
)

class MediaImportActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLocale.wrap(newBase))
    }

    private val allItems = mutableListOf<ImportMediaItem>()
    private val mediaLoadExecutor = Executors.newSingleThreadExecutor()
    private var mediaLoadTask: Future<*>? = null
    private var mediaLoadGeneration = 0
    private val memoryManager by lazy(LazyThreadSafetyMode.NONE) {
        getSystemService(android.app.ActivityManager::class.java)
    }
    private val thumbnailExecutorDelegate = lazy(LazyThreadSafetyMode.NONE) {
        val info = android.app.ActivityManager.MemoryInfo().also { memoryManager.getMemoryInfo(it) }
        Executors.newFixedThreadPool(
            MemoryPressurePolicy.thumbnailWorkerCount(
                memoryManager.memoryClass,
                memoryManager.isLowRamDevice,
                info.lowMemory,
                info.availMem
            )
        )
    }
    private val thumbnailExecutor by thumbnailExecutorDelegate
    private val pendingThumbnailKeys = ConcurrentHashMap.newKeySet<String>()
    // Activity context is not attached during field initialization. Defer all
    // Context-dependent preference/cache setup until the Activity is first used.
    private val boosterEnabled by lazy(LazyThreadSafetyMode.NONE) {
        getSharedPreferences("vcs_settings", MODE_PRIVATE).getBoolean("performance.booster", false)
    }
    private val thumbnailCacheDelegate = lazy(LazyThreadSafetyMode.NONE) {
        object : LruCache<String, Bitmap>(
            MemoryPressurePolicy.thumbnailCacheKilobytes(
                memoryManager.memoryClass,
                memoryManager.isLowRamDevice,
                boosterEnabled
            )
        ) {
            override fun sizeOf(key: String, value: Bitmap): Int = (value.byteCount / 1024).coerceAtLeast(1)
        }
    }
    private val thumbnailCache by thumbnailCacheDelegate
    private val selected = linkedMapOf<String, ImportMediaItem>()
    private var activeFilter = "All"
    private var activeAlbum = "All Albums"
    private var searchText = ""
    private lateinit var root: LinearLayout
    private lateinit var countLabel: TextView
    private lateinit var grid: GridView
    private lateinit var importButton: Button
    private lateinit var selectAllButton: Button
    private lateinit var loadingBar: ProgressBar
    private lateinit var adapter: MediaAdapter
    private val permissionLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (hasMediaPermission()) loadMedia() else showPermissionMessage()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.BLACK
        window.navigationBarColor = Color.BLACK
        buildUi()
        if (hasMediaPermission()) loadMedia() else requestMediaPermission()
    }

    private fun requestedPermissions(): Array<String> = when {
        Build.VERSION.SDK_INT >= 34 -> arrayOf(
            Manifest.permission.READ_MEDIA_IMAGES,
            Manifest.permission.READ_MEDIA_VIDEO,
            "android.permission.READ_MEDIA_VISUAL_USER_SELECTED"
        )
        Build.VERSION.SDK_INT >= 33 -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO)
        else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
    }

    private fun hasMediaPermission(): Boolean = when {
        Build.VERSION.SDK_INT >= 34 -> requestedPermissions().any { ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED }
        Build.VERSION.SDK_INT >= 33 -> requestedPermissions().any { ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED }
        else -> ContextCompat.checkSelfPermission(this, Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
    }

    private fun requestMediaPermission() = permissionLauncher.launch(requestedPermissions())

    private fun buildUi() {
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(8))
            setBackgroundColor(Color.BLACK)
        }
        val header = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        val title = text("Select Media", 20, Color.WHITE, true)
        header.addView(title, LinearLayout.LayoutParams(0, dp(52), 1f))
        countLabel = text("0 selected", 13, Color.LTGRAY)
        header.addView(countLabel, LinearLayout.LayoutParams(-2, dp(48)))
        selectAllButton = button("◯", "Select all visible media") { selectAllVisible() }
        header.addView(selectAllButton, LinearLayout.LayoutParams(-2, dp(48)).apply { leftMargin = dp(6) })
        root.addView(header)
        val filters = LinearLayout(this).apply { gravity = Gravity.CENTER; orientation = LinearLayout.HORIZONTAL }
        listOf("All", "Videos", "Images").forEach { filter ->
            filters.addView(button(filter, "Show $filter") {
                activeFilter = filter
                refreshGrid()
            }, LinearLayout.LayoutParams(0, dp(44), 1f).apply { rightMargin = dp(4) })
        }
        root.addView(filters)
        val albumScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        val albumRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; tag = "albums" }
        albumRow.addView(button("All Albums", "Show all albums") { activeAlbum = "All Albums"; refreshGrid() })
        albumScroll.addView(albumRow)
        root.addView(albumScroll, LinearLayout.LayoutParams(-1, dp(48)))
        val search = EditText(this).apply {
            hint = "Search by name or date"
            setHintTextColor(0xff888888.toInt())
            setTextColor(Color.WHITE)
            textSize = 14f
            isSingleLine = true
            contentDescription = "Search media by filename or date"
            setPadding(dp(12), 0, dp(12), 0)
            setBackgroundColor(0xff202027.toInt())
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { searchText = s?.toString().orEmpty(); refreshGrid() }
                override fun afterTextChanged(s: Editable?) {}
            })
        }
        root.addView(search, LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(6); bottomMargin = dp(6) })
        loadingBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            isIndeterminate = true
            visibility = View.GONE
            contentDescription = "Loading media library"
        }
        root.addView(loadingBar, LinearLayout.LayoutParams(-1, dp(3)))
        grid = GridView(this).apply {
            numColumns = 3
            horizontalSpacing = dp(6)
            verticalSpacing = dp(8)
            stretchMode = GridView.STRETCH_COLUMN_WIDTH
            selector = android.graphics.drawable.ColorDrawable(Color.TRANSPARENT)
            isVerticalScrollBarEnabled = false
        }
        adapter = MediaAdapter()
        grid.adapter = adapter
        root.addView(grid, LinearLayout.LayoutParams(-1, 0, 1f))
        importButton = button("Import 0", "Import selected media") { finishSelection() }.apply { visibility = View.GONE }
        root.addView(importButton, LinearLayout.LayoutParams(-1, dp(52)).apply { topMargin = dp(8) })
        setContentView(root)
    }

    private fun showPermissionMessage() {
        val message = text("Allow photo and video access to browse your media. You can change this permission in Android Settings.", 14, Color.LTGRAY)
        root.addView(message, LinearLayout.LayoutParams(-1, dp(90)))
        val retry = button("Grant Access", "Request media access") { requestMediaPermission() }
        root.addView(retry)
    }

    private fun loadMedia() {
        if (isFinishing || isDestroyed) return
        mediaLoadTask?.cancel(true)
        val generation = ++mediaLoadGeneration
        loadingBar.visibility = View.VISIBLE
        mediaLoadTask = mediaLoadExecutor.submit {
            val loaded = mutableListOf<ImportMediaItem>()
            var failure: String? = null
            try {
                val collection = MediaStore.Files.getContentUri("external")
                val projection = arrayOf(
                    MediaStore.MediaColumns._ID,
                    MediaStore.MediaColumns.DISPLAY_NAME,
                    MediaStore.MediaColumns.DATE_ADDED,
                    MediaStore.MediaColumns.MIME_TYPE,
                    MediaStore.MediaColumns.BUCKET_DISPLAY_NAME,
                    MediaStore.Video.VideoColumns.DURATION,
                    MediaStore.Files.FileColumns.MEDIA_TYPE
                )
                val selection = "(${MediaStore.Files.FileColumns.MEDIA_TYPE}=? OR ${MediaStore.Files.FileColumns.MEDIA_TYPE}=? OR ${MediaStore.MediaColumns.MIME_TYPE} LIKE ? OR ${MediaStore.MediaColumns.MIME_TYPE} LIKE ?)"
                val args = arrayOf(
                    MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE.toString(),
                    MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO.toString(),
                    "image/%",
                    "video/%"
                )
                contentResolver.query(collection, projection, selection, args, "${MediaStore.MediaColumns.DATE_ADDED} DESC")?.use { cursor ->
                    val idCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                    val nameCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
                    val dateCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_ADDED)
                    val albumCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.BUCKET_DISPLAY_NAME)
                    val durationCol = cursor.getColumnIndex(MediaStore.Video.VideoColumns.DURATION)
                    val typeCol = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.MEDIA_TYPE)
                    val mimeCol = cursor.getColumnIndex(MediaStore.MediaColumns.MIME_TYPE)
                    while (!Thread.currentThread().isInterrupted && cursor.moveToNext()) {
                        val mediaType = cursor.getInt(typeCol)
                        val mimeType = if (mimeCol >= 0) cursor.getString(mimeCol).orEmpty() else ""
                        val isVideo = mediaType == MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO || mimeType.startsWith("video/", true)
                        val isImage = mediaType == MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE || mimeType.startsWith("image/", true)
                        if (!isVideo && !isImage) continue
                        val id = cursor.getLong(idCol)
                        val uri = ContentUris.withAppendedId(collection, id)
                        loaded.add(ImportMediaItem(uri, cursor.getString(nameCol) ?: "Media", isVideo,
                            if (isVideo && durationCol >= 0) cursor.getLong(durationCol) else 0L,
                            cursor.getLong(dateCol), cursor.getString(albumCol) ?: "Unknown album"))
                    }
                }
            } catch (error: Exception) {
                if (!Thread.currentThread().isInterrupted) failure = error.message ?: "Could not read media library."
            }
            if (Thread.currentThread().isInterrupted) return@submit
            runOnUiThread {
                if (generation != mediaLoadGeneration || isFinishing || isDestroyed) return@runOnUiThread
                mediaLoadTask = null
                loadingBar.visibility = View.GONE
                if (failure != null) {
                    android.app.AlertDialog.Builder(this).setTitle("Media loading failed").setMessage(failure).setPositiveButton("Retry") { _, _ -> loadMedia() }.setNegativeButton("Cancel", null).show()
                } else {
                    allItems.clear()
                    allItems.addAll(loaded)
                    rebuildAlbums()
                    refreshGrid()
                }
            }
        }
    }

    private fun rebuildAlbums() {
        val scroll = root.getChildAt(2) as? HorizontalScrollView ?: return
        val row = scroll.getChildAt(0) as? LinearLayout ?: return
        row.removeAllViews()
        val albums = listOf("All Albums") + allItems.map { it.album }.distinct().sorted()
        row.addView(button("Albums  ▦", "Open album grid") { showAlbumGrid(albums) }, LinearLayout.LayoutParams(-2, dp(42)).apply { rightMargin = dp(6) })
        row.addView(button(activeAlbum, "Current album filter: $activeAlbum") { showAlbumGrid(albums) }, LinearLayout.LayoutParams(-2, dp(42)))
    }

    private fun showAlbumGrid(albums: List<String>) {
        lateinit var dialog: android.app.AlertDialog
        val albumGrid = GridView(this).apply {
            numColumns = 2
            horizontalSpacing = dp(8)
            verticalSpacing = dp(8)
            setPadding(dp(12), dp(12), dp(12), dp(12))
            adapter = object : BaseAdapter() {
                override fun getCount() = albums.size
                override fun getItem(position: Int) = albums[position]
                override fun getItemId(position: Int) = position.toLong()
                override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                    val album = getItem(position)
                    val count = if (album == "All Albums") allItems.size else allItems.count { it.album == album }
                    return button("$album  ($count)", "Choose album $album, $count items") {
                        activeAlbum = album
                        refreshGrid()
                        dialog.dismiss()
                    }.apply { minHeight = dp(68) }
                }
            }
        }
        dialog = android.app.AlertDialog.Builder(this).setTitle("Choose Album").setView(albumGrid)
            .setNegativeButton("Close", null).create()
        dialog.show()
    }

    private fun visibleItems(): List<ImportMediaItem> = allItems.filter { item ->
        val filterOk = activeFilter == "All" || (activeFilter == "Videos" && item.isVideo) || (activeFilter == "Images" && !item.isVideo)
        val albumOk = activeAlbum == "All Albums" || item.album == activeAlbum
        val query = searchText.trim().lowercase(Locale.getDefault())
        val itemDate = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date(item.dateAdded * 1000L))
        val searchOk = query.isBlank() || item.name.lowercase(Locale.getDefault()).contains(query) || itemDate.contains(query)
        filterOk && albumOk && searchOk
    }

    private fun refreshGrid() {
        if (!::adapter.isInitialized) return
        adapter.notifyDataSetChanged()
        countLabel.text = getString(R.string.selected_count, selected.size)
        val visible = visibleItems()
        val visibleSelected = visible.count { selected.containsKey(it.uri.toString()) }
        selectAllButton.text = when { visible.isEmpty() || visibleSelected == 0 -> "◯"; visibleSelected == visible.size -> "✓"; else -> "◐" }
        selectAllButton.contentDescription = if (visibleSelected == visible.size && visible.isNotEmpty()) "Clear visible media selection" else "Select all visible media"
        importButton.text = getString(R.string.import_count, selected.size)
        importButton.visibility = if (selected.isEmpty()) View.GONE else View.VISIBLE
    }

    private fun toggle(item: ImportMediaItem) {
        val key = item.uri.toString()
        if (selected.containsKey(key)) selected.remove(key) else selected[key] = item
        AccessibilityHelper.tick(root)
        refreshGrid()
        countLabel.announceForAccessibility(selected.size.toString() + " selected")
    }

    private fun selectAllVisible() {
        val visible = visibleItems().asReversed()
        AccessibilityHelper.tick(root)
        val allSelected = visible.isNotEmpty() && visible.all { selected.containsKey(it.uri.toString()) }
        selected.clear()
        if (!allSelected) visible.forEach { selected[it.uri.toString()] = it }
        refreshGrid()
        countLabel.announceForAccessibility(selected.size.toString() + " selected")
    }

    private fun finishSelection() {
        val uris = ArrayList(selected.values.map { it.uri.toString() })
        if (uris.isEmpty()) return
        val result = Intent().putStringArrayListExtra(EXTRA_SELECTED_URIS, uris)
        setResult(Activity.RESULT_OK, result)
        finish()
    }

    private inner class MediaAdapter : BaseAdapter() {
        override fun getCount() = visibleItems().size
        override fun getItem(position: Int) = visibleItems()[position]
        override fun getItemId(position: Int) = getItem(position).uri.hashCode().toLong()
        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val item = getItem(position)
            val frame = (convertView as? FrameLayout) ?: FrameLayout(this@MediaImportActivity)
            frame.removeAllViews()
            frame.setBackgroundColor(0xff0c0c0e.toInt())
            val preview = ImageView(this@MediaImportActivity).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                contentDescription = item.name
                val key = item.uri.toString()
                tag = key
                val cached = thumbnailCache.get(key)
                setImageDrawable(android.graphics.drawable.ColorDrawable(0xff151518.toInt()))
                if (cached != null) {
                    setImageBitmap(cached)
                } else if (pendingThumbnailKeys.add(key)) {
                    thumbnailExecutor.execute {
                        val bitmap = loadThumbnail(item)
                        pendingThumbnailKeys.remove(key)
                        if (bitmap != null) {
                            thumbnailCache.put(key, bitmap)
                            runOnUiThread {
                                if (!isFinishing && !isDestroyed && tag == key) setImageBitmap(bitmap)
                            }
                        }
                    }
                }
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            frame.addView(preview, FrameLayout.LayoutParams(-1, dp(104)))
            val index = selected.keys.indexOf(item.uri.toString())
            val marker = text(if (index >= 0) (index + 1).toString() else "○", 13, Color.WHITE, true).apply {
                gravity = Gravity.CENTER
                setBackgroundColor(if (index >= 0) 0xff236b45.toInt() else 0xaa000000.toInt())
                contentDescription = if (index >= 0) "Selected, order ${index + 1}" else "Not selected"
            }
            frame.addView(marker, FrameLayout.LayoutParams(dp(32), dp(32), Gravity.TOP or Gravity.END))
            val caption = text(item.name, 11, Color.WHITE).apply {
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                setPadding(dp(4), dp(4), dp(4), dp(4))
            }
            frame.addView(caption, FrameLayout.LayoutParams(-1, dp(28), Gravity.BOTTOM))
            if (item.isVideo) {
                val duration = text(formatDuration(item.durationMs), 10, Color.WHITE).apply {
                    setBackgroundColor(0xaa000000.toInt())
                    setPadding(dp(4), dp(2), dp(4), dp(2))
                }
                frame.addView(duration, FrameLayout.LayoutParams(-2, dp(22), Gravity.BOTTOM or Gravity.END))
            }
            frame.contentDescription = item.name + if (item.isVideo) ", video, " + formatDuration(item.durationMs) else ", image"
            frame.isFocusable = true
            frame.isClickable = true
            frame.setOnClickListener { toggle(item) }
            return frame
        }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW && thumbnailCacheDelegate.isInitialized()) {
            thumbnailCache.evictAll()
        }
    }

    override fun onDestroy() {
        mediaLoadGeneration++
        mediaLoadTask?.cancel(true)
        mediaLoadTask = null
        mediaLoadExecutor.shutdownNow()
        pendingThumbnailKeys.clear()
        if (thumbnailExecutorDelegate.isInitialized()) thumbnailExecutor.shutdownNow()
        if (thumbnailCacheDelegate.isInitialized()) thumbnailCache.evictAll()
        super.onDestroy()
    }

    private fun loadThumbnail(item: ImportMediaItem): Bitmap? = runCatching {
        val width = if (boosterEnabled) dp(112) else dp(160)
        val height = if (boosterEnabled) dp(84) else dp(120)
        if (Build.VERSION.SDK_INT >= 29) {
            contentResolver.loadThumbnail(item.uri, android.util.Size(width, height), null)
        } else if (item.isVideo) {
            MediaMetadataRetriever().let { retriever ->
                try {
                    retriever.setDataSource(this, item.uri)
                    if (Build.VERSION.SDK_INT >= 27) {
                        retriever.getScaledFrameAtTime(
                            0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, width, height
                        )
                    } else {
                        val source = retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                            ?: return@let null
                        val scale = minOf(1f, maxOf(width, height).toFloat() / maxOf(source.width, source.height))
                        val scaled = Bitmap.createScaledBitmap(
                            source,
                            (source.width * scale).toInt().coerceAtLeast(1),
                            (source.height * scale).toInt().coerceAtLeast(1),
                            true
                        )
                        if (scaled !== source) source.recycle()
                        scaled
                    }
                } finally {
                    retriever.release()
                }
            }
        } else {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            contentResolver.openInputStream(item.uri)?.use {
                BitmapFactory.decodeStream(it, null, bounds)
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                null
            } else {
                val sample = BitmapDecodeSizing.inSampleSize(
                    bounds.outWidth, bounds.outHeight, maxOf(width, height).coerceAtLeast(1)
                )
                val options = BitmapFactory.Options().apply { inSampleSize = sample }
                contentResolver.openInputStream(item.uri)?.use {
                    BitmapFactory.decodeStream(it, null, options)
                }
            }
        }
    }.getOrNull()

    private fun formatDuration(ms: Long): String = String.format(Locale.US, "%d:%02d", ms / 60000, (ms / 1000) % 60)
    private fun text(value: CharSequence, size: Int, color: Int, bold: Boolean = false) = TextView(this).apply {
        text = value
        textSize = size.toFloat()
        setTextColor(color)
        if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
        gravity = Gravity.CENTER_VERTICAL
    }
    private fun button(value: String, description: String, action: () -> Unit) = Button(this).apply {
        text = value
        contentDescription = description
        isAllCaps = false
        minHeight = dp(48)
        setTextColor(Color.WHITE)
        setBackgroundColor(0xff202027.toInt())
        setOnClickListener { AccessibilityHelper.tick(this); action() }
    }
    private fun dp(value: Int) = (value * resources.displayMetrics.density + 0.5f).toInt()

    companion object {
        const val EXTRA_SELECTED_URIS = "selected_media_uris"
    }
}
