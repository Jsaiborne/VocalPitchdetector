package com.jsaiborne.vocalpitchdetector

import android.content.res.Configuration
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.google.android.gms.ads.AdListener
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.LoadAdError

private val BANNER_GAP = 8.dp

/**
 * An anchored adaptive banner [customWidth] dp wide (the screen width by default).
 *
 * Draws nothing when [adUnitId] is blank, so a release build missing one of the ad unit keys in
 * local.properties just has no banner there instead of crashing. [onFirstLoadFailed] fires only
 * when no ad has been shown yet: when a later refresh fails, the previous ad stays up.
 */
@Composable
fun AdaptiveBannerAd(
    modifier: Modifier = Modifier,
    adUnitId: String,
    customWidth: Int? = null,
    onLoaded: () -> Unit = {},
    onFirstLoadFailed: () -> Unit = {}
) {
    if (adUnitId.isBlank()) return
    val config = LocalConfiguration.current
    val adWidth = customWidth ?: config.screenWidthDp
    val loaded by rememberUpdatedState(onLoaded)
    val failed by rememberUpdatedState(onFirstLoadFailed)
    key(adWidth) {
        AndroidView(
            modifier = modifier,
            factory = { ctx ->
                AdView(ctx).apply {
                    this.adUnitId = adUnitId
                    val adSize = AdSize.getCurrentOrientationAnchoredAdaptiveBannerAdSize(
                        ctx,
                        adWidth
                    )
                    this.setAdSize(adSize)
                    adListener = object : AdListener() {
                        private var everLoaded = false

                        override fun onAdLoaded() {
                            everLoaded = true
                            loaded()
                        }

                        override fun onAdFailedToLoad(error: LoadAdError) {
                            if (!everLoaded) failed()
                        }
                    }
                    this.loadAd(AdRequest.Builder().build())
                }
            },
            update = {},
            onRelease = { adView -> adView.destroy() }
        )
    }
}

/**
 * The banner pinned to the bottom of a full screen (the recordings list, the exercise list and the
 * exercise result). It shows only in portrait, and only once ads are allowed ([LocalCanShowAds]
 * is false for Pro and for the screenshots build).
 *
 * - A divider and a gap keep the ad clearly apart from the screen's own buttons.
 * - The ad's height is reserved before it loads, so the content above doesn't jump when it arrives.
 * - When nothing can be loaded (no connection, no fill), the space closes up again.
 */
@Composable
fun ScreenBanner(adUnitId: String, modifier: Modifier = Modifier) {
    val portrait = LocalConfiguration.current.orientation != Configuration.ORIENTATION_LANDSCAPE
    if (!LocalCanShowAds.current || !portrait || adUnitId.isBlank()) return
    val context = LocalContext.current
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val width = maxWidth.value.toInt()
        val adHeight = remember(width) {
            AdSize.getCurrentOrientationAnchoredAdaptiveBannerAdSize(context, width).height
        }
        var collapsed by remember(width) { mutableStateOf(false) }
        Column(modifier = Modifier.fillMaxWidth()) {
            if (!collapsed) {
                HorizontalDivider()
                Spacer(modifier = Modifier.height(BANNER_GAP))
            }
            AdaptiveBannerAd(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(if (collapsed) 0.dp else adHeight.dp),
                adUnitId = adUnitId,
                customWidth = width,
                onLoaded = { collapsed = false },
                onFirstLoadFailed = { collapsed = true }
            )
        }
    }
}
