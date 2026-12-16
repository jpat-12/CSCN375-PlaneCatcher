package com.planecatcher.data

import android.app.Activity
import android.content.Context
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.ConsumeParams
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import com.android.billingclient.api.consumePurchase
import com.android.billingclient.api.queryProductDetails
import com.android.billingclient.api.queryPurchasesAsync
import com.planecatcher.data.prefs.UserPrefs
import com.planecatcher.di.ApplicationScope
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/** R9: what the jump-pass store can do right now. */
sealed interface StoreState {
    data object Connecting : StoreState
    /** Ready to sell [passes] passes for [price] (already formatted for the user's country). */
    data class Ready(val price: String, val passes: Int) : StoreState
    data class Unavailable(val reason: String) : StoreState
}

/**
 * R9: Google Play Billing for jump passes (consumable, product id [PRODUCT_ID]). A pass skips a Location
 * Jump cooldown, like a points recharge (R8). Purchases are credited once per purchase token, then consumed.
 *
 * Needs the app to be in a Play Console account with the product created; sideloaded builds report
 * Unavailable and the rest of the game works as before.
 */
@Singleton
class BillingRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val prefs: UserPrefs,
    @ApplicationScope private val scope: CoroutineScope,
) {
    private val _state = MutableStateFlow<StoreState>(StoreState.Connecting)
    val state: StateFlow<StoreState> = _state

    /** One-line result of the last purchase, for a snackbar or text. */
    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message

    private var details: ProductDetails? = null

    private val client: BillingClient by lazy {
        BillingClient.newBuilder(context)
            .setListener { result, purchases -> onPurchasesUpdated(result, purchases) }
            .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
            .build()
    }

    fun connect() {
        if (client.isReady) return
        _state.value = StoreState.Connecting
        try {
            client.startConnection(object : BillingClientStateListener {
                override fun onBillingSetupFinished(result: BillingResult) {
                    if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                        scope.launch { loadProduct(); restorePurchases() }
                    } else {
                        _state.value = StoreState.Unavailable(unavailableText(result))
                    }
                }

                override fun onBillingServiceDisconnected() {
                    _state.value = StoreState.Unavailable("Lost connection to Google Play. Reopen the app to try again.")
                }
            })
        } catch (e: Exception) {
            _state.value = StoreState.Unavailable("Google Play isn't available on this device.")
        }
    }

    private suspend fun loadProduct() {
        val params = QueryProductDetailsParams.newBuilder().setProductList(
            listOf(
                QueryProductDetailsParams.Product.newBuilder()
                    .setProductId(PRODUCT_ID)
                    .setProductType(BillingClient.ProductType.INAPP)
                    .build(),
            ),
        ).build()
        val result = client.queryProductDetails(params)
        val d = result.productDetailsList?.firstOrNull()
        val price = d?.oneTimePurchaseOfferDetails?.formattedPrice
        details = d
        _state.value = if (d != null && price != null) {
            StoreState.Ready(price, PASSES_PER_PURCHASE)
        } else {
            StoreState.Unavailable("Jump passes aren't on sale yet. They work once Blip is published on Google Play.")
        }
    }

    /** Credits purchases that finished while the app was closed. */
    private suspend fun restorePurchases() {
        val result = client.queryPurchasesAsync(
            QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.INAPP).build(),
        )
        result.purchasesList.forEach { handle(it) }
    }

    fun buy(activity: Activity) {
        val d = details ?: run {
            _message.value = (state.value as? StoreState.Unavailable)?.reason ?: "The store isn't ready yet."
            return
        }
        val params = BillingFlowParams.newBuilder().setProductDetailsParamsList(
            listOf(BillingFlowParams.ProductDetailsParams.newBuilder().setProductDetails(d).build()),
        ).build()
        client.launchBillingFlow(activity, params)
    }

    private fun onPurchasesUpdated(result: BillingResult, purchases: List<Purchase>?) {
        when (result.responseCode) {
            BillingClient.BillingResponseCode.OK -> scope.launch { purchases.orEmpty().forEach { handle(it) } }
            BillingClient.BillingResponseCode.USER_CANCELED -> Unit
            BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED -> scope.launch { restorePurchases() }
            else -> _message.value = "Purchase didn't go through (${result.debugMessage.ifBlank { "code ${result.responseCode}" }})."
        }
    }

    private suspend fun handle(purchase: Purchase) {
        if (PRODUCT_ID !in purchase.products) return
        when (purchase.purchaseState) {
            Purchase.PurchaseState.PENDING -> _message.value = "Purchase pending. Your passes arrive when it completes."
            Purchase.PurchaseState.PURCHASED -> {
                val passes = PASSES_PER_PURCHASE * purchase.quantity.coerceAtLeast(1)
                if (prefs.grantPasses(purchase.purchaseToken, passes)) {
                    _message.value = "Added $passes jump passes."
                }
                // Consuming lets the same product be bought again.
                client.consumePurchase(ConsumeParams.newBuilder().setPurchaseToken(purchase.purchaseToken).build())
            }
            else -> Unit
        }
    }

    fun clearMessage() { _message.value = null }

    private fun unavailableText(result: BillingResult) = when (result.responseCode) {
        BillingClient.BillingResponseCode.BILLING_UNAVAILABLE ->
            "Google Play Billing isn't available. Jump passes work once Blip is installed from Google Play."
        BillingClient.BillingResponseCode.SERVICE_UNAVAILABLE -> "Google Play can't be reached right now."
        else -> "The store isn't available (${result.debugMessage.ifBlank { "code ${result.responseCode}" }})."
    }

    companion object {
        /** Create this one-time (consumable) product in the Play Console. */
        const val PRODUCT_ID = "jump_pass_3"
        const val PASSES_PER_PURCHASE = 3
    }
}
