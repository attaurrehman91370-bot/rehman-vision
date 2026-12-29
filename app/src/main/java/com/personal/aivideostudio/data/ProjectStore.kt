package com.personal.aivideostudio.data

import android.util.AtomicFile
import org.json.JSONArray
import java.io.File
import java.util.UUID

/**
 * Simple JSON-file project store. Survives app restarts.
 * All access is synchronized so it can be used from a background thread.
 */
class ProjectStore(private val file: File) {

    private val lock = Any()
    private val atomicFile = AtomicFile(file)

    // Project metadata is loaded once per store instance; repeated home renders stay memory-only.
    private var cachedProjects: MutableList<Project>? = null

    /** All projects, most recently edited first. */
    fun all(): List<Project> = synchronized(lock) {
        read().sortedByDescending { it.editedAt }
    }

    fun add(project: Project) = synchronized(lock) {
        val list = read()
        list.add(project)
        write(list)
    }

    fun get(id: String): Project? = synchronized(lock) {
        read().firstOrNull { it.id == id }
    }

    fun updateEditorState(id: String, editorStateJson: String): Project? = synchronized(lock) {
        val list = read()
        val index = list.indexOfFirst { it.id == id }
        if (index < 0) return@synchronized null
        val updated = list[index].copy(editorStateJson = editorStateJson, editedAt = System.currentTimeMillis())
        list[index] = updated
        write(list)
        updated
    }

    fun touch(id: String): Project? = synchronized(lock) {
        val list = read()
        val index = list.indexOfFirst { it.id == id }
        if (index < 0) return@synchronized null
        val updated = list[index].copy(editedAt = System.currentTimeMillis())
        list[index] = updated
        write(list)
        updated
    }

    fun rename(id: String, newTitle: String): Project? = synchronized(lock) {
        val list = read()
        val index = list.indexOfFirst { it.id == id }
        if (index < 0) return@synchronized null
        val updated = list[index].copy(title = newTitle, editedAt = System.currentTimeMillis())
        list[index] = updated
        write(list)
        updated
    }

    fun duplicate(id: String, copySuffix: String): Project? = synchronized(lock) {
        val list = read()
        val source = list.firstOrNull { it.id == id } ?: return@synchronized null
        val newId = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        var newThumb: String? = null
        val oldThumb = source.thumbnailPath?.let { File(it) }
        if (oldThumb != null && oldThumb.exists()) {
            val target = File(oldThumb.parentFile, "$newId.jpg")
            try {
                oldThumb.copyTo(target, overwrite = true)
                newThumb = target.absolutePath
            } catch (e: Exception) {
                newThumb = null
            }
        }
        val copy = source.copy(
            id = newId,
            title = source.title + " " + copySuffix,
            createdAt = now,
            editedAt = now,
            thumbnailPath = newThumb
        )
        list.add(copy)
        write(list)
        copy
    }

    fun delete(id: String) = synchronized(lock) {
        val list = read()
        val removed = list.firstOrNull { it.id == id }
        list.removeAll { it.id == id }
        write(list)
        removed?.thumbnailPath?.let { File(it).delete() }
        Unit
    }

    /** Delete only the supplied project IDs. Unselected projects are preserved. */
    fun deleteMany(ids: Collection<String>) = synchronized(lock) {
        if (ids.isEmpty()) return@synchronized
        val selected = ids.toHashSet()
        val list = read()
        val removed = list.filter { it.id in selected }
        if (removed.isEmpty()) return@synchronized
        list.removeAll { it.id in selected }
        write(list)
        removed.forEach { project -> project.thumbnailPath?.let { File(it).delete() } }
    }

    fun deleteAll() = synchronized(lock) {
        val list = read()
        list.forEach { project -> project.thumbnailPath?.let { File(it).delete() } }
        write(emptyList())
    }

    private fun read(): MutableList<Project> {
        cachedProjects?.let { return it }
        val loaded = try {
            // Always ask AtomicFile to open the store. It can restore its .bak file
            // when the base file is missing after an interrupted write.
            val text = atomicFile.openRead().bufferedReader(Charsets.UTF_8).use { it.readText() }
            val arr = JSONArray(text)
            val out = ArrayList<Project>()
            for (i in 0 until arr.length()) out.add(Project.fromJson(arr.getJSONObject(i)))
            out
        } catch (missing: java.io.FileNotFoundException) {
            mutableListOf()
        } catch (e: Exception) {
            // Preserve damaged data for recovery instead of silently discarding it
            // on the next project save.
            runCatching {
                if (file.isFile && file.length() > 0L) {
                    val backup = File(file.parentFile, "${file.name}.corrupt-${System.currentTimeMillis()}")
                    file.copyTo(backup, overwrite = false)
                }
            }
            mutableListOf()
        }
        cachedProjects = loaded
        return loaded
    }

    private fun write(list: List<Project>) {
        val arr = JSONArray()
        list.forEach { arr.put(it.toJson()) }
        file.parentFile?.mkdirs()
        var output: java.io.FileOutputStream? = null
        try {
            output = atomicFile.startWrite()
            output.write(arr.toString().toByteArray(Charsets.UTF_8))
            atomicFile.finishWrite(output)
            output = null
        } catch (failure: Exception) {
            output?.let { atomicFile.failWrite(it) }
            throw failure
        }
        cachedProjects = list.toMutableList()
    }
}
