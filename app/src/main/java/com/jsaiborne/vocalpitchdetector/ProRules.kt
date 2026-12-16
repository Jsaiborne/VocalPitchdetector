package com.jsaiborne.vocalpitchdetector

// What the free version includes and what needs Pro (see docs/pro-upgrade-plan.md). Plain Kotlin
// with no Android types, so it can be unit tested on the JVM.

/** The Play Console product ID of the one-time Pro purchase. Must match Play Console exactly. */
internal const val PRO_PRODUCT_ID = "pro_unlock"

/** The warm-ups that stay free; the other built-ins need Pro. */
internal val FREE_WARMUP_IDS = setOf("builtin_five_tone", "builtin_major_triad", "builtin_fifth_leap")

/** How many exercises of their own a free user can keep. */
internal const val FREE_SAVED_EXERCISES = 1

/**
 * Installs before this moment (UTC, ms) keep playback speed, the A–B loop and CSV export for free,
 * because those were already in the published 2.2.0 build.
 *
 * Set to the planned production release date + 14 days, so a staged rollout never takes a feature
 * away in the middle of an update.
 * Release planned for 2026-12-21, so the cut-off is 2027-01-04 00:00 UTC. If the release slips by
 * more than a few days, move this too and ship a new build.
 */
internal const val PRO_LAUNCH_CUTOFF_MS = 1_799_020_800_000L

/** A built-in warm-up is free if it's one of [FREE_WARMUP_IDS]; the user's own exercises always are. */
internal fun isExerciseLocked(exerciseId: String, builtIn: Boolean, isPro: Boolean): Boolean =
    builtIn && !isPro && exerciseId !in FREE_WARMUP_IDS

/** Whether another exercise may be created (New, Duplicate, Copy & edit) with [savedCount] saved. */
internal fun canCreateExercise(isPro: Boolean, savedCount: Int): Boolean =
    isPro || savedCount < FREE_SAVED_EXERCISES

/** Whether the app was first installed on this device before the Pro cut-off. */
internal fun isLegacyInstall(firstInstallTimeMs: Long, cutoffMs: Long = PRO_LAUNCH_CUTOFF_MS): Boolean =
    firstInstallTimeMs in 1 until cutoffMs
