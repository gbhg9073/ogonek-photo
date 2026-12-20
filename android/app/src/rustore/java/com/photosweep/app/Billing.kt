package com.photosweep.app

import android.app.Activity
import android.content.Intent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import ru.rustore.sdk.pay.RuStorePayClient
import ru.rustore.sdk.pay.model.AcknowledgementState
import ru.rustore.sdk.pay.model.PreferredPurchaseType
import ru.rustore.sdk.pay.model.ProductId
import ru.rustore.sdk.pay.model.ProductPurchase
import ru.rustore.sdk.pay.model.ProductPurchaseParams
import ru.rustore.sdk.pay.model.ProductPurchaseStatus
import ru.rustore.sdk.pay.model.PurchaseAvailabilityResult
import ru.rustore.sdk.pay.model.RuStorePaymentException
import ru.rustore.sdk.pay.model.SdkTheme
import ru.rustore.sdk.pay.model.SubscriptionPurchase
import ru.rustore.sdk.pay.model.SubscriptionPurchaseStatus

/*
 * Настоящая оплата в версии для RuStore (RuStore Pay SDK 11.x).
 *
 * Товары заводятся в консоли RuStore → Монетизация с такими кодами (см. Plan и Treat в Support.kt):
 *   plus_month, plus_year — подписки; plus_forever — разовый, не расходуемый;
 *   treat_log, treat_armful, treat_bonfire — расходуемые (угощения).
 *
 * Раздел покупок показывается, только если RuStore сказал «оплата доступна» и отдал цены. Пока у аккаунта
 * нет монетизации (её дают только ИП и юрлицам), getPurchaseAvailability вернёт Unavailable — и человек
 * просто не увидит покупок: остаются реклама, ролик за искорку и ссылки на донаты. Обновлять приложение,
 * когда монетизацию подключат, не нужно.
 *
 * Чеки (54-ФЗ) RuStore формирует и отправляет сам.
 */
object Billing {
    var ready by mutableStateOf(false)
        private set
    private val prices = mutableStateMapOf<String, String>()
    private var started = false

    private val enabled get() = BuildConfig.RUSTORE_APP_ID.isNotEmpty()
    private val client get() = RuStorePayClient.instance
    private val ids get() = Plan.entries.map { it.productId } + Treat.entries.map { it.productId }

    fun init(activity: Activity) {
        if (!enabled || started) return
        started = true
        safely {
            client.getPurchaseInteractor().getPurchaseAvailability()
                .addOnSuccessListener { result ->
                    if (result is PurchaseAvailabilityResult.Available) { loadProducts(); refresh() }
                }
        }
    }

    private fun loadProducts() = safely {
        client.getProductInteractor().getProducts(ids.map { ProductId(it) })
            .addOnSuccessListener { products ->
                for (p in products) p.amountLabel?.value?.let { prices[p.productId.value] = it }
                // Без цен не показываем ничего: значит, товары в консоли ещё не заведены.
                ready = Plan.entries.any { it.productId in prices }
            }
    }

    fun price(productId: String): String? = prices[productId]

    /** Сверить «Огонёк+» с RuStore: при запуске, при возврате в программу и после покупки. */
    fun refresh() {
        if (!enabled || !started) return
        safely {
            client.getPurchaseInteractor().getPurchases()
                .addOnSuccessListener { list ->
                    var best: Plan? = null
                    var until = 0L
                    val ended = mutableSetOf<Plan>()
                    for (p in list) {
                        when (p) {
                            is SubscriptionPurchase -> {
                                val plan = Plan.entries.firstOrNull { it.productId == p.productId.value } ?: continue
                                if (p.status == SubscriptionPurchaseStatus.ACTIVE) {
                                    if (best == null || plan.rank > best.rank) { best = plan; until = p.expirationDate?.time ?: 0L }
                                    acknowledge(p.purchaseId, p.acknowledgementState)
                                } else if (p.status in END_SUB) ended += plan
                            }
                            is ProductPurchase -> {
                                val plan = Plan.entries.firstOrNull { it.productId == p.productId.value }
                                val paid = p.status == ProductPurchaseStatus.CONFIRMED || p.status == ProductPurchaseStatus.PAID
                                if (paid) acknowledge(p.purchaseId, p.acknowledgementState)
                                if (plan == null) continue
                                if (paid && (best == null || plan.rank > best.rank)) { best = plan; until = 0L }
                                else if (p.status == ProductPurchaseStatus.REFUNDED || p.status == ProductPurchaseStatus.REVERSED) ended += plan
                            }
                            else -> {}
                        }
                    }
                    if (best != null) Support.setPlan(best, until)
                    else Support.plan?.let { current ->
                        // Ничего активного не нашли. Снимаем «Огонёк+» только при явном признаке: подписка
                        // кончилась (или срок прошёл больше трёх дней назад), «навсегда» вернули деньгами.
                        // Пустой список без таких признаков (например, нет связи с аккаунтом) рекламу не возвращает.
                        val expired = current != Plan.Forever && Support.plusUntil > 0 &&
                            System.currentTimeMillis() > Support.plusUntil + 3 * 24 * 3600 * 1000L
                        if (current in ended || expired) Support.setPlan(null)
                    }
                }
        }
    }

    private fun acknowledge(id: ru.rustore.sdk.pay.model.PurchaseId, state: AcknowledgementState?) {
        if (state != AcknowledgementState.PENDING) return
        safely { client.getPurchaseInteractor().updateAcknowledgementState(id, AcknowledgementState.ACKNOWLEDGED, null) }
    }

    fun buy(activity: Activity, productId: String, onResult: (PayResult) -> Unit) {
        if (!ready) { onResult(PayResult.Failed); return }
        val dark = (activity.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES
        val launched = safely {
            client.getPurchaseInteractor()
                .purchase(ProductPurchaseParams(productId = ProductId(productId)), PreferredPurchaseType.ONE_STEP, theme(dark), null)
                .addOnSuccessListener { onResult(PayResult.Ok); refresh() }
                .addOnFailureListener { e ->
                    onResult(if (e is RuStorePaymentException.ProductPurchaseCancelled) PayResult.Cancelled else PayResult.Failed)
                }
        }
        if (!launched) onResult(PayResult.Failed)
    }

    /** Возврат из приложения банка (оплата по СБП) приходит в MainActivity по схеме payScheme. */
    fun handleIntent(intent: Intent?, dark: Boolean) {
        if (!enabled || intent == null) return
        safely { client.getIntentInteractor().proceedIntent(intent, theme(dark)) }
    }

    private fun theme(dark: Boolean) = if (dark) SdkTheme.DARK else SdkTheme.LIGHT

    /** Сбой SDK не должен ронять программу: без оплаты Огонёк остаётся полностью рабочим. */
    private inline fun safely(block: () -> Unit): Boolean =
        try { block(); true } catch (e: Throwable) { android.util.Log.w("Billing", "RuStore Pay", e); false }

    private val END_SUB = setOf(
        SubscriptionPurchaseStatus.EXPIRED, SubscriptionPurchaseStatus.TERMINATED,
        SubscriptionPurchaseStatus.CLOSED, SubscriptionPurchaseStatus.CANCELLED, SubscriptionPurchaseStatus.PAUSED,
    )
}
