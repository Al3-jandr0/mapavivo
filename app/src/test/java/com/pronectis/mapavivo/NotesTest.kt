package com.pronectis.mapavivo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NotesTest {
    @Test fun textBecomesListAndBack() {
        val list = Note(1, "Compras", " pan\n\nleche ").asList()
        assertEquals(listOf(NoteItem("pan"), NoteItem("leche")), list.items)
        assertEquals("", list.text)
        assertEquals("pan\nleche", list.asText().text)
        assertEquals(null, list.asText().items)
    }

    @Test fun emptyNotes() {
        assertTrue(Note(1, " ", items = listOf(NoteItem(" "))).isEmpty)
        assertFalse(Note(1, items = listOf(NoteItem("pan"))).isEmpty)
    }

    @Test fun headlineFallsBackToFirstLine() {
        assertEquals("Llamar", Note(1, text = "\nLlamar\na Juan").headline())
        assertEquals("pan", Note(1, items = listOf(NoteItem(""), NoteItem("pan"))).headline())
    }

    @Test fun pinnedGoFirst() =
        assertEquals(listOf(2L, 3L, 1L), Note.sorted(listOf(Note(1, changed = 5), Note(2, pinned = true, changed = 1), Note(3, changed = 9))).map { it.id })

    @Test fun shareMarksWhatIsDone() = assertEquals("Compras\n\n☑ pan\n☐ leche", Note(1, "Compras", items = listOf(NoteItem("pan", true), NoteItem("leche"))).share())
}
