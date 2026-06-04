package com.dianahilton.temper.data.billing

import android.app.Activity
import android.content.Context
import android.util.Log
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
import com.dianahilton.temper.data.repo.SubscriptionRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Google Play Billing for Temper Pro, the Android analogue of iOS `StoreManager`.
 *
 * Per the project's billing rules: Billing's only jobs are to **sell** and
 * **restore** the `temper_pro_monthly` subscription and — critically — to
 * **acknowledge** the purchase (an unacknowledged purchase auto-refunds within a
 * few days). The client's live entitlement ([isPro]) is Play Billing's local
 * `queryPurchases` result; the authoritative server-side entitlement is recorded
 * separately via [SubscriptionRepository] (best-effort) and validated by a
 * server-side Play RTDN webhook.
 *
 * A process-wide singleton initialised once from the Application context; the
 * purchase flow needs an [Activity], passed into [purchase].
 */
object BillingManager {
    const val PRODUCT_ID = "temper_pro_monthly"
    private const val TAG = "BillingManager"

    private var billingClient: BillingClient? = null
    private var proDetails: ProductDetails? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private val _isPro = MutableStateFlow(false)
    val isPro: StateFlow<Boolean> = _isPro.asStateFlow()

    private val _formattedPrice = MutableStateFlow<String?>(null)
    val formattedPrice: StateFlow<String?> = _formattedPrice.asStateFlow()

    private val _isPurchasing = MutableStateFlow(false)
    val isPurchasing: StateFlow<Boolean> = _isPurchasing.asStateFlow()

    private val _purchaseError = MutableStateFlow<String?>(null)
    val purchaseError: StateFlow<String?> = _purchaseError.asStateFlow()

    private val _productLoadError = MutableStateFlow<String?>(null)
    val productLoadError: StateFlow<String?> = _productLoadError.asStateFlow()

    /** Idempotent — safe to call from Application.onCreate / every Activity start. */
    fun init(context: Context) {
        if (billingClient != null) return
        billingClient = BillingClient.newBuilder(context.applicationContext)
            .setListener(purchasesListener)
            .enablePendingPurchases(
                PendingPurchasesParams.newBuilder().enableOneTimeProducts().build(),
            )
            .build()
        connect()
    }

    private fun connect() {
        val client = billingClient ?: return
        client.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(result: BillingResult) {
                if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                    queryProduct()
                    refreshEntitlement()
                }
            }
            override fun onBillingServiceDisconnected() {
                // Reconnect lazily on next purchase/refresh attempt.
            }
        })
    }

    private fun ensureConnected(onReady: () -> Unit) {
        val client = billingClient ?: return
        if (client.isReady) onReady() else client.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(result: BillingResult) {
                if (result.responseCode == BillingClient.BillingResponseCode.OK) onReady()
            }
            override fun onBillingServiceDisconnected() {}
        })
    }

    private fun queryProduct() {
        val client = billingClient ?: return
        val params = QueryProductDetailsParams.newBuilder()
            .setProductList(
                listOf(
                    QueryProductDetailsParams.Product.newBuilder()
                        .setProductId(PRODUCT_ID)
                        .setProductType(BillingClient.ProductType.SUBS)
                        .build(),
                ),
            )
            .build()
        client.queryProductDetailsAsync(params) { result, productDetailsList ->
            if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                proDetails = productDetailsList.firstOrNull()
                _formattedPrice.value = proDetails
                    ?.subscriptionOfferDetails?.firstOrNull()
                    ?.pricingPhases?.pricingPhaseList?.firstOrNull()
                    ?.formattedPrice
                _productLoadError.value = if (proDetails == null) {
                    "Temper Pro isn't available right now."
                } else {
                    null
                }
            } else {
                _productLoadError.value = "Unable to load purchase options. Check your connection."
            }
        }
    }

    /** Launch the Play purchase flow for Temper Pro. */
    fun purchase(activity: Activity) {
        val details = proDetails ?: run {
            _purchaseError.value = "Unable to load purchase info. Please try again."
            queryProduct()
            return
        }
        val offerToken = details.subscriptionOfferDetails?.firstOrNull()?.offerToken ?: run {
            _purchaseError.value = "This subscription isn't available right now."
            return
        }
        val flowParams = BillingFlowParams.newBuilder()
            .setProductDetailsParamsList(
                listOf(
                    BillingFlowParams.ProductDetailsParams.newBuilder()
                        .setProductDetails(details)
                        .setOfferToken(offerToken)
                        .build(),
                ),
            )
            .build()
        _purchaseError.value = null
        _isPurchasing.value = true
        ensureConnected {
            billingClient?.launchBillingFlow(activity, flowParams)
        }
    }

    private val purchasesListener = PurchasesUpdatedListener { result, purchases ->
        _isPurchasing.value = false
        when (result.responseCode) {
            BillingClient.BillingResponseCode.OK ->
                purchases?.forEach { handlePurchase(it, record = true) }
            BillingClient.BillingResponseCode.USER_CANCELED -> { /* silent */ }
            BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED -> refreshEntitlement()
            else -> _purchaseError.value = "Purchase failed. Please try again."
        }
    }

    /** Restore: re-query owned purchases and re-apply entitlement. */
    fun restore() {
        _purchaseError.value = null
        _isPurchasing.value = true
        ensureConnected {
            queryPurchases { anyActive ->
                _isPurchasing.value = false
                if (!anyActive) _purchaseError.value = "No previous purchase found."
            }
        }
    }

    /** Re-check local entitlement (e.g. on app start / return from Play). */
    fun refreshEntitlement() {
        ensureConnected { queryPurchases(null) }
    }

    private fun queryPurchases(onDone: ((Boolean) -> Unit)?) {
        val client = billingClient ?: run { onDone?.invoke(false); return }
        val params = QueryPurchasesParams.newBuilder()
            .setProductType(BillingClient.ProductType.SUBS)
            .build()
        client.queryPurchasesAsync(params) { result, purchases ->
            if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                // Don't re-record on every query (avoids duplicate rows); just
                // acknowledge anything outstanding and set the entitlement.
                purchases.forEach { handlePurchase(it, record = false) }
                val active = purchases.any {
                    it.purchaseState == Purchase.PurchaseState.PURCHASED && PRODUCT_ID in it.products
                }
                _isPro.value = active
                onDone?.invoke(active)
            } else {
                onDone?.invoke(false)
            }
        }
    }

    private fun handlePurchase(purchase: Purchase, record: Boolean) {
        if (purchase.purchaseState != Purchase.PurchaseState.PURCHASED) return
        if (PRODUCT_ID !in purchase.products) return
        _isPro.value = true

        // CRITICAL: acknowledge within the grace window or Play auto-refunds.
        if (!purchase.isAcknowledged) {
            val ackParams = AcknowledgePurchaseParams.newBuilder()
                .setPurchaseToken(purchase.purchaseToken)
                .build()
            billingClient?.acknowledgePurchase(ackParams) { ackResult ->
                if (ackResult.responseCode != BillingClient.BillingResponseCode.OK) {
                    Log.w(TAG, "Acknowledge failed: ${ackResult.debugMessage}")
                }
            }
        }

        // Best-effort: record server-side so feature gates see the entitlement.
        if (record) {
            scope.launch {
                runCatching { SubscriptionRepository.recordActive(PRODUCT_ID, purchase.purchaseTime) }
                    .onFailure { Log.w(TAG, "Subscription record failed: ${it.message}") }
            }
        }
    }
}
