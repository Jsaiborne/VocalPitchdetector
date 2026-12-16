package com.jsaiborne.vocalpitchdetector

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProRulesTest {

    @Test
    fun `exactly three warm-ups are free and they all exist`() {
        assertEquals(3, FREE_WARMUP_IDS.size)
        val builtInIds = BUILT_IN_EXERCISES.map { it.id }.toSet()
        assertTrue(builtInIds.containsAll(FREE_WARMUP_IDS))
    }

    @Test
    fun `free warm-ups are open, the others are locked without Pro`() {
        for (exercise in BUILT_IN_EXERCISES) {
            val expected = exercise.id !in FREE_WARMUP_IDS
            assertEquals(exercise.id, expected, isExerciseLocked(exercise.id, builtIn = true, isPro = false))
        }
        assertEquals(9, BUILT_IN_EXERCISES.count { isExerciseLocked(it.id, builtIn = true, isPro = false) })
    }

    @Test
    fun `Pro unlocks every warm-up`() {
        assertTrue(BUILT_IN_EXERCISES.none { isExerciseLocked(it.id, builtIn = true, isPro = true) })
    }

    @Test
    fun `the user's own exercises are never locked`() {
        assertFalse(isExerciseLocked("user_123", builtIn = false, isPro = false))
    }

    @Test
    fun `free users can keep one exercise of their own`() {
        assertTrue(canCreateExercise(isPro = false, savedCount = 0))
        assertFalse(canCreateExercise(isPro = false, savedCount = 1))
        assertFalse(canCreateExercise(isPro = false, savedCount = 5))
    }

    @Test
    fun `Pro users can create any number`() {
        assertTrue(canCreateExercise(isPro = true, savedCount = 0))
        assertTrue(canCreateExercise(isPro = true, savedCount = 1))
        assertTrue(canCreateExercise(isPro = true, savedCount = 500))
    }

    @Test
    fun `installs before the cut-off keep the playback extras`() {
        val cutoff = 1_000_000L
        assertTrue(isLegacyInstall(firstInstallTimeMs = cutoff - 1, cutoffMs = cutoff))
        assertFalse(isLegacyInstall(firstInstallTimeMs = cutoff, cutoffMs = cutoff))
        assertFalse(isLegacyInstall(firstInstallTimeMs = cutoff + 1, cutoffMs = cutoff))
    }

    @Test
    fun `an unknown install time doesn't count as an old install`() {
        assertFalse(isLegacyInstall(firstInstallTimeMs = 0L, cutoffMs = 1_000_000L))
    }

    @Test
    fun `playback extras come with Pro or with an old install`() {
        assertFalse(ProState(isPro = false, keepsPlaybackExtras = false).hasPlaybackExtras)
        assertTrue(ProState(isPro = false, keepsPlaybackExtras = true).hasPlaybackExtras)
        assertTrue(ProState(isPro = true, keepsPlaybackExtras = false).hasPlaybackExtras)
    }
}
