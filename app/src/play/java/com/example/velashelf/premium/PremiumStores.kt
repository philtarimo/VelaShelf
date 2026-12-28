package com.example.velashelf.premium

import android.app.Activity
import android.content.Context
import android.util.Log
import androidx.core.content.edit
import com.android.billingclient.api.AcknowledgePurchaseParams
import com.android.billingclient.api.BillingClient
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
import kotlinx.coroutines.flow.update

fun createPremiumStore(context: Context): PremiumStore = PlayPremiumStore(context.applicationContext)

/**
 * Premium through Google Play Billing: one non-consumable in-app product ([Premium.PRODUCT_ID]).
 *
 * Whether it's owned is remembered on the TV too, so Premium stays unlocked offline and from the
 * first frame after a restart; Google Play's answer replaces it whenever the store is reached
 * (a refunded purchase locks again). Every purchase is acknowledged, or Google refunds it after
 * three days.
 */
private class PlayPremiumStore(private val app: Context) : PremiumStore, PurchasesUpdatedListener {

    private val prefs = app.getSharedPreferences("premium", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(PremiumState(owned = prefs.getBoolean(KEY_OWNED, false)))
    override val state: StateFlow<PremiumState> = _state.asStateFlow()

    @Volatile private var details: ProductDetails? = null

    private val client: BillingClient = BillingClient.newBuilder(app)
        .setListener(this)
        .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
        .enableAutoServiceReconnection()
        .build()

    override fun refresh() {
        if (client.isReady) {
            query()
            return
        }
        client.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(result: BillingResult) {
                if (result.responseCode == BillingClient.BillingResponseCode.OK) query()
                else Log.w(TAG, "billing unavailable: ${result.responseCode} ${result.debugMessage}")
            }

            override fun onBillingServiceDisconnected() = Unit
        })
    }

    private fun query() {
        val product = QueryProductDetailsParams.Product.newBuilder()
            .setProductId(Premium.PRODUCT_ID)
            .setProductType(BillingClient.ProductType.INAPP)
            .build()
        client.queryProductDetailsAsync(QueryProductDetailsParams.newBuilder().setProductList(listOf(product)).build()) { result, found ->
            if (result.responseCode != BillingClient.BillingResponseCode.OK) {
                Log.w(TAG, "product lookup failed: ${result.responseCode} ${result.debugMessage}")
                return@queryProductDetailsAsync
            }
            val premium = found.productDetailsList.firstOrNull { it.productId == Premium.PRODUCT_ID }
            details = premium
            _state.update { it.copy(price = premium?.oneTimePurchaseOfferDetails?.formattedPrice, canBuy = premium != null) }
        }
        client.queryPurchasesAsync(QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.INAPP).build()) { result, purchases ->
            // Only a real answer changes what's known: offline keeps the remembered state.
            if (result.responseCode == BillingClient.BillingResponseCode.OK) take(purchases, complete = true)
        }
    }

    override fun buy(activity: Activity) {
        val product = details
        if (product == null) {
            refresh()
            return
        }
        val params = BillingFlowParams.newBuilder()
            .setProductDetailsParamsList(listOf(BillingFlowParams.ProductDetailsParams.newBuilder().setProductDetails(product).build()))
            .build()
        val result = client.launchBillingFlow(activity, params)
        when (result.responseCode) {
            BillingClient.BillingResponseCode.OK -> _state.update { it.copy(canBuy = true) }
            BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED -> refresh()
            else -> {
                // The sheet didn't open (gone offline since the price was read): VelaShelf's own says so.
                Log.w(TAG, "purchase sheet failed: ${result.responseCode} ${result.debugMessage}")
                _state.update { it.copy(canBuy = false) }
            }
        }
    }

    override fun close() {
        client.endConnection()
    }

    override fun onPurchasesUpdated(result: BillingResult, purchases: MutableList<Purchase>?) {
        when (result.responseCode) {
            BillingClient.BillingResponseCode.OK -> take(purchases.orEmpty(), complete = false)
            // Bought before (on this Google account, maybe on another TV): ask for it again.
            BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED -> refresh()
            else -> Unit // cancelled, or Google Play showed its own error
        }
    }

    /**
     * Takes in Google Play's purchases. [complete] is the full list (the store's own record), so
     * no Premium in it means not owned; an update from the purchase sheet only ever adds.
     */
    private fun take(purchases: List<Purchase>, complete: Boolean) {
        val mine = purchases.filter { Premium.PRODUCT_ID in it.products }
        val bought = mine.filter { it.purchaseState == Purchase.PurchaseState.PURCHASED }
        val pending = mine.any { it.purchaseState == Purchase.PurchaseState.PENDING }
        bought.filter { !it.isAcknowledged }.forEach { purchase ->
            client.acknowledgePurchase(AcknowledgePurchaseParams.newBuilder().setPurchaseToken(purchase.purchaseToken).build()) { r ->
                if (r.responseCode != BillingClient.BillingResponseCode.OK) Log.w(TAG, "acknowledge failed: ${r.responseCode} ${r.debugMessage}")
            }
        }
        val owned = bought.isNotEmpty() || (!complete && _state.value.owned)
        prefs.edit { putBoolean(KEY_OWNED, owned) }
        _state.update { it.copy(owned = owned, pending = pending && !owned) }
    }

    private companion object {
        const val TAG = "Premium"
        const val KEY_OWNED = "owned"
    }
}
