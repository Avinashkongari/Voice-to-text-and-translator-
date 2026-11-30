package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AxionDatabase
import com.example.data.local.AxionRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AxionDatabaseRobolectricTest {

    private lateinit var database: AxionDatabase
    private lateinit var repository: AxionRepository

    @Before
    fun setup() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, AxionDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = AxionRepository(
            noteDao = database.noteDao(),
            translationDao = database.translationDao(),
            settingsDataStore = null
        )
    }

    @After
    fun teardown() {
        database.close()
    }

    @Test
    fun `autosaves appended segments deduplicates repeats and preserves draft across queries`() = runTest {
        val noteId = repository.createNote(
            title = "Voice Note 1",
            content = "",
            languageTag = "HI-EN",
            isDraft = true
        )

        val first = repository.appendSegmentAndAutosave(
            noteId = noteId,
            segmentText = "Aaj hum ek new AI application banayenge",
            elapsedSeconds = 5L,
            detectedLanguage = "HI-EN"
        )
        assertFalse(first.wasDuplicate)

        // Duplicate segment should not be appended twice
        val dup = repository.appendSegmentAndAutosave(
            noteId = noteId,
            segmentText = "Aaj hum ek new AI application banayenge",
            elapsedSeconds = 7L,
            detectedLanguage = "HI-EN"
        )
        assertTrue(dup.wasDuplicate)

        val second = repository.appendSegmentAndAutosave(
            noteId = noteId,
            segmentText = "jisme advanced features honge.",
            elapsedSeconds = 12L,
            detectedLanguage = "HI-EN"
        )
        assertFalse(second.wasDuplicate)

        val restoredDraft = repository.getLatestDraft()
        assertNotNull(restoredDraft)
        assertEquals(noteId, restoredDraft?.id)
        assertEquals(
            "Aaj hum ek new AI application banayenge jisme advanced features honge.",
            restoredDraft?.content
        )
        assertEquals(12L, restoredDraft?.durationSeconds)
        assertEquals(2, repository.getSegments(noteId).size)

        // Finalizing turns draft into permanent note without deleting it
        repository.finalizeNote(noteId, 14L)
        assertNull(repository.getLatestDraft())
        val savedNote = repository.getNoteById(noteId)
        assertNotNull(savedNote)
        assertFalse(savedNote!!.isDraft)
        assertEquals(14L, savedNote.durationSeconds)
    }

    @Test
    fun `supports rename search edit and explicit delete`() = runTest {
        val id1 = repository.createNote(title = "Project Roadmap", content = "Launch AXION translator")
        val id2 = repository.createNote(title = "Grocery List", content = "Milk and tea")

        repository.renameNote(id1, "AXION Launch Plan")
        val searchHits = repository.searchNotes("AXION").first()
        assertEquals(1, searchHits.size)
        assertEquals("AXION Launch Plan", searchHits.first().title)

        repository.deleteNote(id2)
        val remaining = repository.allNotes.first()
        assertEquals(1, remaining.size)
        assertEquals(id1, remaining.first().id)
    }

    @Test
    fun `persists and clears translation history`() = runTest {
        repository.saveTranslationRecord(
            sourceText = "Welcome to Android",
            translatedText = "एंड्रॉइड में आपका स्वागत है",
            sourceLanguage = "EN",
            targetLanguage = "HI",
            origin = "SCREEN_OVERLAY"
        )
        val history = repository.translationHistory.first()
        assertEquals(1, history.size)
        assertEquals("HI", history.first().targetLanguage)

        repository.clearTranslationHistory()
        assertTrue(repository.translationHistory.first().isEmpty())
    }
}
