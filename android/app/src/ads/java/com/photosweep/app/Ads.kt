package com.photosweep.app

import android.app.Activity
import android.content.Context
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import com.yandex.mobile.ads.banner.BannerAdEventListener
import com.yandex.mobile.ads.banner.BannerAdSize
import com.yandex.mobile.ads.banner.BannerAdView
import com.yandex.mobile.ads.common.AdError
import com.yandex.mobile.ads.common.AdRequest
import com.yandex.mobile.ads.common.AdRequestError
import com.yandex.mobile.ads.common.ImpressionData
import com.yandex.mobile.ads.common.YandexAds
import com.yandex.mobile.ads.rewarded.Reward
import com.yandex.mobile.ads.rewarded.RewardedAd
import com.yandex.mobile.ads.rewarded.RewardedAdEventListener
import com.yandex.mobile.ads.rewarded.RewardedAdLoadListener
import com.yandex.mobile.ads.rewarded.RewardedAdLoader

/*
 * Реклама Яндекса в «Огонёк Бизнес» (biz) и в версии для RuStore (rustore).
 * biz всегда показывает демонстрационные блоки Яндекса (demo-*-yandex): пробная реклама, денег не приносит.
 * rustore берёт настоящие номера блоков из signing/store.properties (их выдаёт кабинет РСЯ брата),
 * а пока их нет — те же демо-блоки.
 * Реклама показывается только там, где человек и так остановился: на итоге удаления
 * и по собственному желанию (ролик за искорку). Никогда — во время свайпов и удаления.
 */
object Ads {
    private val BANNER = BuildConfig.AD_BANNER
    private val REWARDED = BuildConfig.AD_REWARDED

    /** personal — согласие на персональную рекламу. Без него Яндекс показывает обычную, без учёта интересов. */
    fun init(context: Context, personal: Boolean) {
        YandexAds.setLocationTracking(false)
        YandexAds.setUserConsent(personal)
        if (BuildConfig.AD_AGE_RESTRICTED) YandexAds.setAgeRestricted(true)
        YandexAds.initialize(context.applicationContext) {}
    }

    fun consent(personal: Boolean) = YandexAds.setUserConsent(personal)

    /** Баннер по ширине экрана. Не загрузился (нет интернета) — места не занимает. */
    @Composable
    fun Banner(modifier: Modifier = Modifier, onLoaded: () -> Unit = {}) {
        var failed by remember { mutableStateOf(false) }
        if (failed) return
        BoxWithConstraints(modifier.fillMaxWidth()) {
            val width = maxWidth.value.toInt()
            AndroidView(
                modifier = Modifier.fillMaxWidth(),
                factory = { ctx ->
                    BannerAdView(ctx).apply {
                        setAdSize(BannerAdSize.inline(ctx, width, 120))
                        setBannerAdEventListener(object : BannerAdEventListener {
                            override fun onAdLoaded() { onLoaded() }
                            override fun onAdFailedToLoad(error: AdRequestError) { failed = true }
                            override fun onAdClicked() {}
                            override fun onImpression(impressionData: ImpressionData?) {}
                        })
                        loadAd(AdRequest.Builder(BANNER).build())
                    }
                },
            )
        }
    }

    /** Ролик по желанию человека. onReward — досмотрел до конца, onFail — ролик не загрузился. */
    fun rewarded(activity: Activity, onReward: () -> Unit, onFail: () -> Unit) {
        RewardedAdLoader(activity).loadAd(AdRequest.Builder(REWARDED).build(), object : RewardedAdLoadListener {
            override fun onAdLoaded(rewarded: RewardedAd) {
                var rewardedOnce = false
                rewarded.setAdEventListener(object : RewardedAdEventListener {
                    override fun onAdShown() {}
                    override fun onAdFailedToShow(adError: AdError) { onFail() }
                    override fun onAdDismissed() {}
                    override fun onAdClicked() {}
                    override fun onAdImpression(impressionData: ImpressionData?) {}
                    override fun onRewarded(reward: Reward) {
                        if (!rewardedOnce) { rewardedOnce = true; onReward() }
                    }
                })
                rewarded.show(activity)
            }

            override fun onAdFailedToLoad(error: AdRequestError) { onFail() }
        })
    }
}
