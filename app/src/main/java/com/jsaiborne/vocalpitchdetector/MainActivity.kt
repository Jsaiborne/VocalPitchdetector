@file:Suppress("TooGenericExceptionCaught")

package com.jsaiborne.vocalpitchdetector

import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.lifecycleScope
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.google.android.gms.ads.MobileAds
import com.jsaiborne.vocalpitchdetector.ui.theme.vocalPitchDetectorTheme
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private lateinit var consentManager: ConsentManager
    private lateinit var billing: BillingManager
    private var isMobileAdsInitializeCalled = AtomicBoolean(false)
    private val adsStarted = AtomicBoolean(false)

    // Flips to true once consent is resolved and the Mobile Ads SDK has finished initialising.
    private val canShowAds = mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // 1. Enable Edge-to-Edge for Android 15 compatibility
        enableEdgeToEdge()

        consentManager = ConsentManager(this)
        // Pro starts from the cached state, so a Pro user gets no consent form, no ads SDK and no
        // banner flash at launch; Play is asked again in onResume
        ProStatus.init(this)
        billing = BillingManager.get(this)

        // Ads start only for free users: at launch, or later if Pro is refunded while the app is
        // open. Main.immediate runs the first check straight away, still inside onCreate
        lifecycleScope.launch {
            ProStatus.state.map { it.isPro }.distinctUntilChanged().collect { isPro ->
                if (!isPro) startAds()
            }
        }

        setContent {
            val proState by ProStatus.state.collectAsState()
            var showUpgrade by rememberSaveable { mutableStateOf(false) }
            val proAccess = remember(proState) { ProAccess(state = proState, openUpgrade = { showUpgrade = true }) }
            vocalPitchDetectorTheme {
                // 1. Surface stretches to fill the whole screen (including behind the status bar)
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    // 2. Wrap the NavHost in a Box and apply the padding HERE
                    Box(modifier = Modifier.safeDrawingPadding()) {
                        val navController = rememberNavController()
                        CompositionLocalProvider(
                            // Buying Pro hides every banner at once, without a restart
                            LocalCanShowAds provides (canShowAds.value && !proState.isPro),
                            LocalProAccess provides proAccess
                        ) {
                            NavHost(navController = navController, startDestination = "main") {
                                composable("main") {
                                    MainScreen(navController = navController)
                                }

                                composable("about") {
                                    AboutScreen(navController = navController, consentManager = consentManager)
                                }

                                // --- ROUTES FOR RECORDING & PLAYBACK ---

                                composable("recordings") {
                                    RecordingsScreen(
                                        onNavigateUp = { navController.navigateUp() },
                                        onSessionSelected = { sessionId ->
                                            // Route to the playback screen, passing the ID
                                            navController.navigate("playback/$sessionId")
                                        }
                                    )
                                }

                                composable("playback/{sessionId}") { backStackEntry ->
                                    val sessionId = backStackEntry.arguments?.getString("sessionId")
                                        ?: return@composable
                                    val context = LocalContext.current

                                    val recordingsDir = File(context.filesDir, "recordings")
                                    val audioFile = File(recordingsDir, "session_${sessionId}_audio.wav")
                                    val pitchFile = File(recordingsDir, "session_${sessionId}_pitch.json")

                                    PlaybackScreen(
                                        audioFile = audioFile,
                                        pitchFile = pitchFile,
                                        onNavigateUp = { navController.navigateUp() }
                                    )
                                }
                            }
                        }
                        if (showUpgrade) {
                            UpgradeHost(onDismiss = { showUpgrade = false })
                        }
                    }
                }
            }
        }
    } // End of onCreate

    override fun onResume() {
        super.onResume()
        // Picks up purchases made, completed (pending payments) or refunded while away
        billing.refresh()
    }

    @Composable
    private fun UpgradeHost(onDismiss: () -> Unit) {
        val proState by ProStatus.state.collectAsState()
        val price by billing.price.collectAsState()
        val pending by billing.pending.collectAsState()
        val message by billing.message.collectAsState()
        UpgradeDialog(
            ui = UpgradeUiState(state = proState, price = price, pending = pending, message = message),
            onBuy = { billing.launchPurchase(this) },
            onRestore = { billing.refresh(reportResult = true) },
            onDismiss = {
                billing.clearMessage()
                onDismiss()
            }
        )
    }

    /** Consent, then the Mobile Ads SDK. Runs once per launch, and never for Pro users. */
    private fun startAds() {
        // The screenshots build skips consent and ads entirely, so canShowAds stays false
        if (!BuildConfig.SHOW_ADS || adsStarted.getAndSet(true)) return

        consentManager.gatherConsent { error ->
            if (error != null) {
                Log.e("UMP", "Consent error: $error")
            }

            // Try to initialize ads if allowed by the user/region
            if (consentManager.canRequestAds()) {
                initializeMobileAdsSdk()
            }
        }

        // Fallback: even if the form is skipped, check if we can still request ads
        if (consentManager.canRequestAds()) {
            initializeMobileAdsSdk()
        }
    }

    private fun initializeMobileAdsSdk() {
        if (isMobileAdsInitializeCalled.getAndSet(true)) return

        // Initialize the Mobile Ads SDK; only start showing banners once it is ready
        MobileAds.initialize(this) { initializationStatus ->
            Log.d("AdMob", "SDK Initialized: $initializationStatus")
            canShowAds.value = consentManager.canRequestAds()
        }
    }
}
