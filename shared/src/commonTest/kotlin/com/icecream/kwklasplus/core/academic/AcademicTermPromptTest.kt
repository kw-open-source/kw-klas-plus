package com.icecream.kwklasplus.core.academic

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AcademicTermPromptTest {
    @Test
    fun firstLoadDoesNotPrompt() {
        assertFalse(AcademicTermSelector.hasNewTerm(null, listOf("2026,2")))
        assertFalse(AcademicTermSelector.hasNewTerm("", listOf("2026,2")))
    }

    @Test
    fun reorderingRemovalAndFormattingChangesDoNotPrompt() {
        val saved = "2026,2&2026,1"
        assertFalse(AcademicTermSelector.hasNewTerm(saved, listOf("2026,1", "2026,2")))
        assertFalse(AcademicTermSelector.hasNewTerm(saved, listOf("2026,2")))
        assertFalse(AcademicTermSelector.hasNewTerm(saved, listOf("2026, 2", "2026,1", "2026,2", "invalid")))
    }

    @Test
    fun addedTermPromptsEvenWhenAnOlderTermDisappears() {
        assertTrue(AcademicTermSelector.hasNewTerm("2026,2&2026,1", listOf("2027,1", "2026,2")))
    }
}
