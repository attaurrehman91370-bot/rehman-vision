package com.personal.aivideostudio

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.personal.aivideostudio.data.Project
import com.personal.aivideostudio.data.ProjectStore
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class ProjectStoreTest {

    private lateinit var file: File

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        file = File(context.cacheDir, "store-test-projects.json")
        file.delete()
    }

    @After
    fun tearDown() {
        file.delete()
    }

    private fun sample(id: String, title: String) = Project(
        id = id,
        title = title,
        durationMs = 45_000L,
        createdAt = 1L,
        editedAt = 1L,
        mediaUris = listOf("content://media/1"),
        thumbnailPath = null
    )

    @Test
    fun deleteManyRemovesOnlySelectedProjects() {
        val store = ProjectStore(file)
        store.add(sample("keep", "Keep"))
        store.add(sample("delete-a", "Delete A"))
        store.add(sample("delete-b", "Delete B"))

        store.deleteMany(listOf("delete-a", "delete-b"))

        assertEquals(listOf("Keep"), ProjectStore(file).all().map { it.title })
    }

    @Test
    fun deleteManyWithEmptySelectionDoesNothing() {
        val store = ProjectStore(file)
        store.add(sample("keep", "Keep"))

        store.deleteMany(emptyList())

        assertEquals(listOf("Keep"), ProjectStore(file).all().map { it.title })
    }

    @Test
    fun projectsSurviveRestartAndSupportRenameDuplicateDelete() {
        val first = ProjectStore(file)
        first.add(sample("a", "Alpha"))

        // A new instance on the same file simulates an app restart.
        val second = ProjectStore(file)
        assertEquals(listOf("Alpha"), second.all().map { it.title })
        assertEquals(45_000L, second.all()[0].durationMs)

        val renamed = second.rename("a", "Beta")
        assertNotNull(renamed)
        assertEquals("Beta", ProjectStore(file).all()[0].title)

        val copy = second.duplicate("a", "copy")
        assertNotNull(copy)
        assertEquals("Beta copy", copy!!.title)
        assertNotEquals("a", copy.id)
        assertEquals(2, ProjectStore(file).all().size)

        second.delete("a")
        val remaining = ProjectStore(file).all()
        assertEquals(1, remaining.size)
        assertTrue(remaining[0].title == "Beta copy")
    }
}
