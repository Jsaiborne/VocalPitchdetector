package com.jsaiborne.vocalpitchdetector

import android.app.Activity
import android.content.Context
import android.util.Log
import com.android.billingclient.api.AcknowledgePurchaseParams
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClient.BillingResponseCode
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.PurchasesUpdatedListener
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

private const val TAG = "BillingManager"
private const val MSG_NO_PLAY = "Couldn't reach Google Play. Check your connection and try again."
private const val MSG_RESTORED = "Pro restored. Thank you!"
private const val MSG_NOTHING_TO_RESTORE = "No Pro purchase was found for the Google account on this device."
private const val MSG_PENDING = "Your payment is still pending. Pro unlocks as soon as it goes through."
private const val MSG_FAILED = "The purchase didn't go through. Please try again."

/**
 * Wraps Google Play Billing for the single one-time [PRO_PRODUCT_ID] product. One instance for the
 * whole process ([get]); [MainActivity] calls [refresh] every time it comes to the foreground.
 *
 * There is no server: Play ties the purchase to the Google account, and what Play reports is
 * written to [ProStatus], which caches it for offline use. A refunded or revoked purchase is no
 * longer reported, so Pro switches off at the next [refresh].
 */
class BillingManager private constructor(context: Context) : PurchasesUpdatedListener {
    private val appContext = context.applicationContext
    private val client = BillingClient.newBuilder(appContext)
        .setListener(this)
        .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
        .enableAutoServiceReconnection()
        .build()

    private var product: ProductDetails? = null
    private var connected = false
    private var connecting = false

    private val _price = MutableStateFlow<String?>(null)

    /** Pro's price in the user's currency, as Play formats it; null until Play has answered. */
    val price: StateFlow<String?> = _price.asStateFlow()

    private val _pending = MutableStateFlow(false)

    /** A purchase is waiting for a slow payment method; it isn't Pro yet. */
    val pending: StateFlow<Boolean> = _pending.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)

    /** A line for the upgrade screen about the last purchase or restore; null when there's nothing to say. */
    val message: StateFlow<String?> = _message.asStateFlow()

    fun clearMessage() {
        _message.value = null
    }

    /**
     * Asks Play which purchases this account owns, and fetches the price if it's still missing.
     * [reportResult] is for Restore purchase: it says what was found on the upgrade screen.
     */
    fun refresh(reportResult: Boolean = false) {
        // Once connected, the library reconnects by itself whenever a call needs it
        if (connected) {
            queryPurchases(reportResult)
            if (product == null) queryProduct()
            return
        }
        if (connecting) return
        connecting = true
        client.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(result: BillingResult) {
                connecting = false
                if (result.responseCode == BillingResponseCode.OK) {
                    connected = true
                    queryPurchases(reportResult)
                    queryProduct()
                } else {
                    Log.w(TAG, "Billing setup failed: ${result.responseCode} ${result.debugMessage}")
                    if (reportResult) _message.value = MSG_NO_PLAY
                }
            }

            // Automatic service reconnection handles retries, so there's nothing to do here
            override fun onBillingServiceDisconnected() = Unit
        })
    }

    /** Opens Play's purchase sheet for Pro. Must be called on the main thread. */
    fun launchPurchase(activity: Activity) {
        val details = product
        if (details == null) {
            _message.value = MSG_NO_PLAY
            refresh()
            return
        }
        val offerToken = details.oneTimePurchaseOfferDetailsList?.firstOrNull()?.offerToken
        val productParams = BillingFlowParams.ProductDetailsParams.newBuilder()
            .setProductDetails(details)
            .apply { if (!offerToken.isNullOrEmpty()) setOfferToken(offerToken) }
            .build()
        val flowParams = BillingFlowParams.newBuilder()
            .setProductDetailsParamsList(listOf(productParams))
            .build()
        _message.value = null
        val result = client.launchBillingFlow(activity, flowParams)
        when (result.responseCode) {
            BillingResponseCode.OK -> Unit
            BillingResponseCode.ITEM_ALREADY_OWNED -> refresh(reportResult = true)
            else -> {
                Log.w(TAG, "Couldn't launch the purchase: ${result.responseCode} ${result.debugMessage}")
                _message.value = MSG_NO_PLAY
            }
        }
    }

    /** Purchases made just now, through [launchPurchase]. */
    override fun onPurchasesUpdated(result: BillingResult, purchases: List<Purchase>?) {
        when (result.responseCode) {
            BillingResponseCode.OK -> {
                val pro = purchases.orEmpty().filter { PRO_PRODUCT_ID in it.products }
                val bought = pro.firstOrNull { it.purchaseState == Purchase.PurchaseState.PURCHASED }
                if (bought != null) {
                    grant(bought)
                } else if (pro.any { it.purchaseState == Purchase.PurchaseState.PENDING }) {
                    _pending.value = true
                    _message.value = MSG_PENDING
                }
            }
            BillingResponseCode.ITEM_ALREADY_OWNED -> refresh(reportResult = true)
            BillingResponseCode.USER_CANCELED -> Unit
            else -> {
                Log.w(TAG, "Purchase failed: ${result.responseCode} ${result.debugMessage}")
                _message.value = MSG_FAILED
            }
        }
    }

    private fun queryPurchases(reportResult: Boolean) {
        val params = QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.INAPP).build()
        client.queryPurchasesAsync(params) { result, purchases ->
            if (result.responseCode != BillingResponseCode.OK) {
                // Keep the cached state: no answer isn't the same as "not bought"
                Log.w(TAG, "Purchase query failed: ${result.responseCode} ${result.debugMessage}")
                if (reportResult) _message.value = MSG_NO_PLAY
                return@queryPurchasesAsync
            }
            val pro = purchases.filter { PRO_PRODUCT_ID in it.products }
            val bought = pro.firstOrNull { it.purchaseState == Purchase.PurchaseState.PURCHASED }
            _pending.value = bought == null && pro.any { it.purchaseState == Purchase.PurchaseState.PENDING }
            if (bought != null) {
                grant(bought)
            } else {
                ProStatus.setPurchased(appContext, false)
            }
            if (reportResult) {
                _message.value = when {
                    bought != null -> MSG_RESTORED
                    _pending.value -> MSG_PENDING
                    else -> MSG_NOTHING_TO_RESTORE
                }
            }
        }
    }

    private fun grant(purchase: Purchase) {
        ProStatus.setPurchased(appContext, true)
        _pending.value = false
        _message.value = null
        // Play refunds a purchase that isn't acknowledged within three days (three minutes for
        // test purchases). A failed attempt is retried at the next refresh
        if (purchase.isAcknowledged) return
        val params = AcknowledgePurchaseParams.newBuilder().setPurchaseToken(purchase.purchaseToken).build()
        client.acknowledgePurchase(params) { result ->
            if (result.responseCode != BillingResponseCode.OK) {
                Log.w(TAG, "Acknowledge failed: ${result.responseCode} ${result.debugMessage}")
            }
        }
    }

    private fun queryProduct() {
        val item = QueryProductDetailsParams.Product.newBuilder()
            .setProductId(PRO_PRODUCT_ID)
            .setProductType(BillingClient.ProductType.INAPP)
            .build()
        val params = QueryProductDetailsParams.newBuilder().setProductList(listOf(item)).build()
        client.queryProductDetailsAsync(params) { result, details ->
            if (result.responseCode != BillingResponseCode.OK) {
                Log.w(TAG, "Product query failed: ${result.responseCode} ${result.debugMessage}")
                return@queryProductDetailsAsync
            }
            val found = details.productDetailsList.firstOrNull { it.productId == PRO_PRODUCT_ID }
            if (found == null) Log.w(TAG, "$PRO_PRODUCT_ID not returned; is it active in Play Console?")
            product = found
            _price.value = found?.let {
                it.oneTimePurchaseOfferDetailsList?.firstOrNull()?.formattedPrice
                    ?: it.oneTimePurchaseOfferDetails?.formattedPrice
            }
        }
    }

    companion object {
        @Volatile
        private var instance: BillingManager? = null

        fun get(context: Context): BillingManager = instance ?: synchronized(this) {
            instance ?: BillingManager(context).also { instance = it }
        }
    }
}
