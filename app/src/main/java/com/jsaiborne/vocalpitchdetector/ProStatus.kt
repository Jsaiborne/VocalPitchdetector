package com.jsaiborne.vocalpitchdetector

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

private const val PREF_PRO_CACHED = "ProUnlocked"
private const val PREF_KEEPS_PLAYBACK_EXTRAS = "KeepsPlaybackExtras"
private const val PREF_DEBUG_PRO_MODE = "DebugProMode"

/** Whether Pro is unlocked, and whether this install keeps the three playback extras for free. */
@Immutable
data class ProState(val isPro: Boolean = false, val keepsPlaybackExtras: Boolean = false) {
    /** Playback speed, the A–B loop and CSV export: Pro, or installed before Pro launched. */
    val hasPlaybackExtras: Boolean get() = isPro || keepsPlaybackExtras
}

/**
 * Debug and screenshots builds only: pretend to be a particular kind of user without Play.
 * [REAL] uses the actual purchase state.
 */
enum class DebugProMode(val label: String) {
    REAL("Real purchase state"),
    NEW_USER("Free, new install"),
    EXISTING_USER("Free, installed before Pro"),
    PRO("Pro")
}

/**
 * The one source of truth for Pro, for the whole process. It starts from the cached state, so a
 * Pro user never sees an ad flash at launch or a lock while offline; [BillingManager] updates it
 * whenever Google Play answers.
 */
object ProStatus {
    private val _state = MutableStateFlow(ProState())
    val state: StateFlow<ProState> = _state.asStateFlow()

    private var initialized = false
    private var purchased = false
    private var legacyInstall = false
    private var debugMode = DebugProMode.REAL

    /** Reads the cached state; cheap, and safe to call more than once. */
    fun init(context: Context) {
        if (initialized) return
        initialized = true
        val prefs = context.getSharedPreferences(APP_PREFS_NAME, Context.MODE_PRIVATE)
        purchased = prefs.getBoolean(PREF_PRO_CACHED, false)
        // Worked out once and then remembered. Shared preferences are in Auto Backup, so this
        // usually follows the user to a new phone, where the install time would be new
        legacyInstall = prefs.getBoolean(PREF_KEEPS_PLAYBACK_EXTRAS, false) ||
            isLegacyInstall(firstInstallTime(context))
        if (legacyInstall) prefs.edit().putBoolean(PREF_KEEPS_PLAYBACK_EXTRAS, true).apply()
        if (BuildConfig.DEBUG) {
            debugMode = DebugProMode.entries.firstOrNull { it.name == prefs.getString(PREF_DEBUG_PRO_MODE, null) }
                ?: DebugProMode.REAL
        }
        publish()
    }

    /** What Google Play says; saved so it holds while offline and from the very start of the next launch. */
    fun setPurchased(context: Context, value: Boolean) {
        purchased = value
        context.getSharedPreferences(APP_PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putBoolean(PREF_PRO_CACHED, value).apply()
        publish()
    }

    val currentDebugMode: DebugProMode get() = debugMode

    /** Debug builds only; ignored in release. */
    fun setDebugMode(context: Context, mode: DebugProMode) {
        if (!BuildConfig.DEBUG) return
        debugMode = mode
        context.getSharedPreferences(APP_PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString(PREF_DEBUG_PRO_MODE, mode.name).apply()
        publish()
    }

    private fun publish() {
        _state.value = when (debugMode) {
            DebugProMode.REAL -> ProState(isPro = purchased, keepsPlaybackExtras = legacyInstall)
            DebugProMode.NEW_USER -> ProState(isPro = false, keepsPlaybackExtras = false)
            DebugProMode.EXISTING_USER -> ProState(isPro = false, keepsPlaybackExtras = true)
            DebugProMode.PRO -> ProState(isPro = true, keepsPlaybackExtras = legacyInstall)
        }
    }

    private fun firstInstallTime(context: Context): Long = try {
        val pm = context.packageManager
        val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(context.packageName, 0)
        }
        info.firstInstallTime
    } catch (e: PackageManager.NameNotFoundException) {
        Log.w("ProStatus", "Couldn't read the install time", e)
        0L
    }
}

/** What the screens need to know about Pro, provided once by [MainActivity]. */
@Immutable
data class ProAccess(
    val state: ProState = ProState(),
    /** Opens the upgrade screen over whatever is showing. */
    val openUpgrade: () -> Unit = {}
) {
    val isPro: Boolean get() = state.isPro
    val hasPlaybackExtras: Boolean get() = state.hasPlaybackExtras
}

val LocalProAccess = compositionLocalOf { ProAccess() }

/** What the upgrade screen shows; the purchase details come from [BillingManager]. */
data class UpgradeUiState(
    val state: ProState,
    val price: String?,
    val pending: Boolean,
    val message: String?
)
