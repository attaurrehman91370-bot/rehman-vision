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
import android.util.LruCache
import android.os.Handler
import android.os.Looper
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
import java.util.concurrent.ConcurrentHashMap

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
    private val thumbnailExecutor = Executors.newFixedThreadPool(2)
    private val thumbnailHandler = Handler(Looper.getMainLooper())
    private val thumbnailRequests = ConcurrentHashMap.newKeySet<String>()
    private val thumbnailCache = object : LruCache<String, Bitmap>(8 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount / 1024
    }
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

    override fun onDestroy() {
        thumbnailHandler.removeCallbacksAndMessages(null)
        thumbnailExecutor.shutdownNow()
        thumbnailRequests.clear()
        thumbnailCache.snapshot().values.forEach { bitmap -> if (!bitmap.isRecycled) runCatching { bitmap.recycle() } }
        thumbnailCache.evictAll()
        super.onDestroy()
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
        if (Build.VERSION.SDK_INT >= 34) {
            root.addView(button("Manage Selected Media", "Manage Android photo and video access") {
                runCatching { startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))) }
            }, LinearLayout.LayoutParams(-1, dp(48)).apply { bottomMargin = dp(4) })
        }
        val filters = LinearLayout(this).apply { gravity = Gravity.CENTER; orientation = LinearLayout.HORIZONTAL }
        listOf("All", "Videos", "Images").forEach { filter ->
            filters.addView(button(filter, "Show $filter") {
                activeFilter = filter
                refreshGrid()
            }, LinearLayout.LayoutParams(0, dp(48), 1f).apply { rightMargin = dp(4) })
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
        loadingBar.visibility = View.VISIBLE
        Thread {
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
                val selection = "${MediaStore.Files.FileColumns.MEDIA_TYPE}=? OR ${MediaStore.Files.FileColumns.MEDIA_TYPE}=?"
                val args = arrayOf(
                    MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE.toString(),
                    MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO.toString()
                )
                contentResolver.query(collection, projection, selection, args, "${MediaStore.MediaColumns.DATE_ADDED} DESC")?.use { cursor ->
                    val idCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                    val nameCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
                    val dateCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_ADDED)
                    val albumCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.BUCKET_DISPLAY_NAME)
                    val durationCol = cursor.getColumnIndex(MediaStore.Video.VideoColumns.DURATION)
                    val typeCol = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.MEDIA_TYPE)
                    while (cursor.moveToNext()) {
                        val isVideo = cursor.getInt(typeCol) == MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO
                        val id = cursor.getLong(idCol)
                        val uri = ContentUris.withAppendedId(collection, id)
                        loaded.add(ImportMediaItem(uri, cursor.getString(nameCol) ?: "Media", isVideo,
                            if (isVideo && durationCol >= 0) cursor.getLong(durationCol) else 0L,
                            cursor.getLong(dateCol), cursor.getString(albumCol) ?: "Unknown album"))
                    }
                }
            } catch (error: Exception) {
                failure = error.message ?: "Could not read media library."
            }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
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
        }.start()
    }

    private fun rebuildAlbums() {
        val scroll = root.getChildAt(2) as? HorizontalScrollView ?: return
        val row = scroll.getChildAt(0) as? LinearLayout ?: return
        row.removeAllViews()
        val albums = listOf("All Albums") + allItems.map { it.album }.distinct().sorted()
        row.addView(button("Albums  ▦", "Open album grid") { showAlbumGrid(albums) }, LinearLayout.LayoutParams(-2, dp(48)).apply { rightMargin = dp(6) })
        row.addView(button(activeAlbum, "Current album filter: $activeAlbum") { showAlbumGrid(albums) }, LinearLayout.LayoutParams(-2, dp(48)))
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
        countLabel.text = selected.size.toString() + " selected"
        val visible = visibleItems()
        val visibleSelected = visible.count { selected.containsKey(it.uri.toString()) }
        selectAllButton.text = when { visible.isEmpty() || visibleSelected == 0 -> "◯"; visibleSelected == visible.size -> "✓"; else -> "◐" }
        selectAllButton.contentDescription = if (visibleSelected == visible.size && visible.isNotEmpty()) "Clear visible media selection" else "Select all visible media"
        importButton.text = "Import " + selected.size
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
        if (allSelected) {
            visible.forEach { selected.remove(it.uri.toString()) }
        } else {
            visible.forEach { selected[it.uri.toString()] = it }
        }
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
            frame.setBackgroundColor(0xff17171c.toInt())
            val preview = ImageView(this@MediaImportActivity).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                contentDescription = item.name
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                tag = item.uri.toString()
                val key = item.uri.toString()
                val cached = thumbnailCache.get(key)
                if (cached != null) {
                    setImageBitmap(cached)
                } else {
                    setImageResource(android.R.drawable.ic_menu_gallery)
                    if (thumbnailRequests.add(key)) {
                        thumbnailExecutor.execute {
                            val loaded = loadThumbnail(item)
                            if (loaded != null) thumbnailCache.put(key, loaded)
                            thumbnailRequests.remove(key)
                            thumbnailHandler.post {
                                if (!isFinishing && !isDestroyed && tag == key && loaded != null) setImageBitmap(loaded)
                            }
                        }
                    }
                }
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

    private fun loadThumbnail(item: ImportMediaItem): Bitmap? = runCatching {
        if (Build.VERSION.SDK_INT >= 29) {
            contentResolver.loadThumbnail(item.uri, android.util.Size(dp(160), dp(120)), null)
        } else if (item.isVideo) {
            MediaMetadataRetriever().let { retriever ->
                try {
                    retriever.setDataSource(this, item.uri)
                    if (Build.VERSION.SDK_INT >= 27) retriever.getScaledFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, dp(160), dp(120))
                    else retriever.getFrameAtTime(0L)
                } finally {
                    retriever.release()
                }
            }
        } else {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            contentResolver.openInputStream(item.uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / sample > dp(320)) sample *= 2
            contentResolver.openInputStream(item.uri)?.use {
                BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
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
