package com.photosweep.app

import android.app.Activity
import android.content.Intent

/**
 * Понарошечная оплата для обычного «Огонька» (free) и пробного «Огонёк Бизнес» (biz).
 * В free экрана поддержки нет вовсе; в biz покупка «проходит» после тестового окна подтверждения
 * (его показывает сам экран, пока BuildConfig.PAY_TEST). Настоящая оплата — src/rustore/Billing.kt.
 */
object Billing {
    val ready: Boolean get() = BuildConfig.PAY_TEST

    fun init(activity: Activity) {}
    fun refresh() {}
    fun handleIntent(intent: Intent?, dark: Boolean) {}
    fun price(productId: String): String? = null
    fun buy(activity: Activity, productId: String, onResult: (PayResult) -> Unit) = onResult(PayResult.Ok)
}
