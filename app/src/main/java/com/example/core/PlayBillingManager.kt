package com.example.core

import android.app.Activity
import android.content.Context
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

sealed interface PlayBillingStatus {
    data object Idle : PlayBillingStatus
    data object Connecting : PlayBillingStatus
    data class ProductReady(val productId: String, val formattedPrice: String) : PlayBillingStatus
    data class Unavailable(val reason: String) : PlayBillingStatus
    data class Pending(val message: String) : PlayBillingStatus
    data class VerifiedPurchase(val orderId: String, val purchaseToken: String, val productId: String) : PlayBillingStatus
    data class Error(val message: String) : PlayBillingStatus
}

/**
 * Real Google Play Billing 7.1.1 client for the one-time Remote Access License (INAPP).
 * - Never fakes a purchase or unlocks paid features without PurchaseState.PURCHASED.
 * - Automatically acknowledges valid purchases as required by Google Play policy.
 * - Supports Restore Purchases via queryPurchasesAsync.
 */
class PlayBillingManager(
    context: Context,
    private val onVerifiedPurchase: (orderId: String, purchaseToken: String, productId: String) -> Unit,
    private val onMessage: (String) -> Unit
) : PurchasesUpdatedListener {

    private val _status = MutableStateFlow<PlayBillingStatus>(PlayBillingStatus.Idle)
    val status: StateFlow<PlayBillingStatus> = _status.asStateFlow()

    private var currentProductDetails: ProductDetails? = null
    private var lastRequestedProductId: String = "parkwatch_remote_lifetime"

    private val billingClient: BillingClient = BillingClient.newBuilder(context.applicationContext)
        .setListener(this)
        .enablePendingPurchases(
            PendingPurchasesParams.newBuilder()
                .enableOneTimeProducts()
                .build()
        )
        .build()

    fun connectAndQuery(productId: String) {
        lastRequestedProductId = productId.trim().ifBlank { "parkwatch_remote_lifetime" }
        if (billingClient.isReady) {
            queryProduct(lastRequestedProductId)
            return
        }
        _status.value = PlayBillingStatus.Connecting
        billingClient.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(result: BillingResult) {
                if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                    queryProduct(lastRequestedProductId)
                } else {
                    val msg = "Play Billing unavailable (${result.debugMessage.ifBlank { "code ${result.responseCode}" }})"
                    _status.value = PlayBillingStatus.Unavailable(msg)
                    onMessage(msg)
                }
            }

            override fun onBillingServiceDisconnected() {
                _status.value = PlayBillingStatus.Unavailable("Play Billing disconnected — retry when online.")
            }
        })
    }

    private fun queryProduct(productId: String) {
        val productList = listOf(
            QueryProductDetailsParams.Product.newBuilder()
                .setProductId(productId)
                .setProductType(BillingClient.ProductType.INAPP)
                .build()
        )
        val params = QueryProductDetailsParams.newBuilder()
            .setProductList(productList)
            .build()

        billingClient.queryProductDetailsAsync(params) { result, detailsList ->
            if (result.responseCode == BillingClient.BillingResponseCode.OK && detailsList.isNotEmpty()) {
                val details = detailsList.first()
                currentProductDetails = details
                val price = details.oneTimePurchaseOfferDetails?.formattedPrice ?: "Play Price"
                _status.value = PlayBillingStatus.ProductReady(details.productId, price)
            } else {
                currentProductDetails = null
                _status.value = PlayBillingStatus.Unavailable(
                    "Product '$productId' not found on Play Console yet. Configure it as a one-time INAPP product to enable live checkout."
                )
            }
        }
    }

    fun launchOneTimePurchase(activity: Activity, productId: String) {
        val details = currentProductDetails
        if (details == null || details.productId != productId) {
            connectAndQuery(productId)
            onMessage("Checking Google Play Store for '$productId'…")
            return
        }
        val productParams = BillingFlowParams.ProductDetailsParams.newBuilder()
            .setProductDetails(details)
            .build()
        val flowParams = BillingFlowParams.newBuilder()
            .setProductDetailsParamsList(listOf(productParams))
            .build()

        val result = billingClient.launchBillingFlow(activity, flowParams)
        if (result.responseCode != BillingClient.BillingResponseCode.OK) {
            val msg = "Unable to open Play Billing: ${result.debugMessage.ifBlank { "code ${result.responseCode}" }}"
            _status.value = PlayBillingStatus.Error(msg)
            onMessage(msg)
        }
    }

    fun restorePurchases() {
        if (!billingClient.isReady) {
            connectAndQuery(lastRequestedProductId)
            onMessage("Connecting to Google Play to restore purchases…")
            return
        }
        val params = QueryPurchasesParams.newBuilder()
            .setProductType(BillingClient.ProductType.INAPP)
            .build()
        billingClient.queryPurchasesAsync(params) { result, purchases ->
            if (result.responseCode != BillingClient.BillingResponseCode.OK) {
                onMessage("Restore failed: ${result.debugMessage.ifBlank { "code ${result.responseCode}" }}")
                return@queryPurchasesAsync
            }
            if (purchases.isEmpty()) {
                onMessage("No verified Play purchases found for this account.")
                return@queryPurchasesAsync
            }
            purchases.forEach { handlePurchase(it) }
        }
    }

    override fun onPurchasesUpdated(result: BillingResult, purchases: MutableList<Purchase>?) {
        when (result.responseCode) {
            BillingClient.BillingResponseCode.OK -> {
                purchases?.forEach { handlePurchase(it) }
            }
            BillingClient.BillingResponseCode.USER_CANCELED -> {
                onMessage("Purchase canceled.")
            }
            else -> {
                val msg = "Billing error: ${result.debugMessage.ifBlank { "code ${result.responseCode}" }}"
                _status.value = PlayBillingStatus.Error(msg)
                onMessage(msg)
            }
        }
    }

    private fun handlePurchase(purchase: Purchase) {
        when (purchase.purchaseState) {
            Purchase.PurchaseState.PURCHASED -> {
                val productId = purchase.products.firstOrNull() ?: lastRequestedProductId
                val orderId = purchase.orderId ?: "GPA-PENDING"
                val token = purchase.purchaseToken

                if (!purchase.isAcknowledged) {
                    val ackParams = AcknowledgePurchaseParams.newBuilder()
                        .setPurchaseToken(token)
                        .build()
                    billingClient.acknowledgePurchase(ackParams) { ackResult ->
                        if (ackResult.responseCode == BillingClient.BillingResponseCode.OK) {
                            _status.value = PlayBillingStatus.VerifiedPurchase(orderId, token, productId)
                            onVerifiedPurchase(orderId, token, productId)
                        } else {
                            onMessage("Purchase received, awaiting acknowledgment (${ackResult.debugMessage}).")
                        }
                    }
                } else {
                    _status.value = PlayBillingStatus.VerifiedPurchase(orderId, token, productId)
                    onVerifiedPurchase(orderId, token, productId)
                }
            }
            Purchase.PurchaseState.PENDING -> {
                val msg = "Play payment is PENDING. Remote access stays locked until payment clears."
                _status.value = PlayBillingStatus.Pending(msg)
                onMessage(msg)
            }
            else -> Unit
        }
    }

    fun release() {
        runCatching { billingClient.endConnection() }
    }
}
