package com.jsaiborne.vocalpitchdetector

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/**
 * The upgrade screen. A full-screen dialog rather than a navigation route, so it can open over any
 * screen (an exercise, the range test) without throwing away what's on it.
 */
@Composable
fun UpgradeDialog(
    ui: UpgradeUiState,
    onBuy: () -> Unit,
    onRestore: () -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(modifier = Modifier.fillMaxWidth()) {
                    Spacer(modifier = Modifier.weight(1f))
                    IconButton(onClick = onDismiss) { Icon(Icons.Filled.Close, contentDescription = "Close") }
                }
                Icon(
                    Icons.Filled.WorkspacePremium,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(64.dp)
                )
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    "Upgrade to Pro",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center
                )
                Text(
                    "Everything for your practice, unlocked for good.",
                    modifier = Modifier.padding(top = 4.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(24.dp))
                ProBenefits(keepsPlaybackExtras = ui.state.keepsPlaybackExtras)
                Spacer(modifier = Modifier.height(28.dp))
                PurchaseSection(ui = ui, onBuy = onBuy, onRestore = onRestore)
            }
        }
    }
}

@Composable
private fun ProBenefits(keepsPlaybackExtras: Boolean) {
    val playbackNote = if (keepsPlaybackExtras) " (you already have these)" else ""
    Column(
        modifier = Modifier.widthIn(max = EXERCISE_CONTENT_MAX_WIDTH_DP.dp).fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Benefit("All ${BUILT_IN_EXERCISES.size} warm-ups", "${FREE_WARMUP_IDS.size} are free")
        Benefit("Unlimited exercises of your own", "Draw as many as you like on the piano roll")
        Benefit("Playback speed and A–B loop$playbackNote", "Slow down and repeat any part of a recording")
        Benefit("Export pitch data as CSV$playbackNote", "Open your recordings in a spreadsheet")
        Benefit("No ads", "Anywhere in the app")
    }
}

@Composable
private fun Benefit(title: String, detail: String) {
    Row(verticalAlignment = Alignment.Top) {
        Icon(
            Icons.Filled.CheckCircle,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(top = 2.dp).size(20.dp)
        )
        Column(modifier = Modifier.padding(start = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(
                detail,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun PurchaseSection(ui: UpgradeUiState, onBuy: () -> Unit, onRestore: () -> Unit) {
    Column(
        modifier = Modifier.widthIn(max = EXERCISE_CONTENT_MAX_WIDTH_DP.dp).fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (ui.state.isPro) {
            Text(
                "Pro is unlocked. Thank you for your support!",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
                textAlign = TextAlign.Center
            )
        } else {
            Button(
                onClick = onBuy,
                enabled = !ui.pending,
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
            ) {
                Text(if (ui.price != null) "Unlock Pro · ${ui.price}" else "Unlock Pro")
            }
            Text(
                "One-time purchase. No subscription.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        ui.message?.let {
            Text(
                it,
                modifier = Modifier.padding(top = 4.dp),
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center
            )
        }
        if (!ui.state.isPro) {
            TextButton(onClick = onRestore) { Text("Restore purchase") }
        }
    }
}

/**
 * "Upgrade to Pro" for the top of the main settings menu (hidden once Pro is unlocked), plus, in
 * debug builds only, a switch between kinds of user for testing without Play.
 */
@Composable
internal fun ProMenuItems(onDismiss: () -> Unit) {
    val pro = LocalProAccess.current
    if (!pro.isPro) {
        DropdownMenuItem(
            text = {
                Column {
                    Text("Upgrade to Pro", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "All warm-ups, unlimited exercises, no ads",
                        modifier = Modifier.padding(top = 2.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            leadingIcon = {
                Icon(Icons.Filled.WorkspacePremium, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            },
            trailingIcon = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null) },
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            onClick = {
                onDismiss()
                pro.openUpgrade()
            }
        )
    }
    if (BuildConfig.DEBUG) {
        val context = LocalContext.current
        var mode by remember { mutableStateOf(ProStatus.currentDebugMode) }
        DropdownMenuItem(
            text = { Text("Debug · ${mode.label}", style = MaterialTheme.typography.bodySmall) },
            leadingIcon = { Icon(Icons.Filled.BugReport, contentDescription = null) },
            onClick = {
                val modes = DebugProMode.entries
                mode = modes[(mode.ordinal + 1) % modes.size]
                ProStatus.setDebugMode(context, mode)
            }
        )
    }
    if (!pro.isPro || BuildConfig.DEBUG) HorizontalDivider()
}
