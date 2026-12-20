package com.photosweep.app

import android.app.Activity
import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/** Обычный «Огонёк»: рекламы нет совсем. Настоящая реклама — в src/biz. */
object Ads {
    fun init(context: Context) {}

    @Composable
    fun Banner(modifier: Modifier = Modifier, onLoaded: () -> Unit = {}) {}

    fun rewarded(activity: Activity, onReward: () -> Unit, onFail: () -> Unit) = onFail()
}
