package com.smartmotionrecorder.ads

import android.app.Activity
import android.content.Context
import com.smartmotionrecorder.BuildConfig
import com.startapp.sdk.adsbase.Ad
import com.startapp.sdk.adsbase.StartAppAd
import com.startapp.sdk.adsbase.StartAppSDK
import com.startapp.sdk.adsbase.adlisteners.AdDisplayListener
import com.startapp.sdk.adsbase.adlisteners.AdEventListener
import com.startapp.sdk.adsbase.adlisteners.VideoListener

class RewardedAdManager(private val context: Context, private val listener: Listener) {
    interface Listener {
        fun onRewardEarned(amount: Int)
        fun onAdFailed(message: String)
        fun onAdClosed()
        fun onAdLoaded()
    }

    private var rewardedAd: StartAppAd? = null
    private var isLoading = false
    private var isAdLoaded = false
    private var initialized = false

    fun initialize() {
        if (!initialized) {
            StartAppSDK.init(context.applicationContext, APP_ID, false)
            StartAppSDK.setTestAdsEnabled(BuildConfig.DEBUG)
            initialized = true
        }
        loadAd()
    }

    fun isReady(): Boolean = rewardedAd != null && isAdLoaded && !isLoading

    fun loadAd() {
        if (isLoading) return
        if (!initialized) {
            StartAppSDK.init(context.applicationContext, APP_ID, false)
            StartAppSDK.setTestAdsEnabled(BuildConfig.DEBUG)
            initialized = true
        }
        isLoading = true
        isAdLoaded = false
        val ad = StartAppAd(context)
        rewardedAd = ad
        ad.loadAd(StartAppAd.AdMode.REWARDED_VIDEO, object : AdEventListener {
            override fun onReceiveAd(ad: Ad) {
                isLoading = false
                isAdLoaded = true
                listener.onAdLoaded()
            }

            override fun onFailedToReceiveAd(ad: Ad?) {
                rewardedAd = null
                isLoading = false
                isAdLoaded = false
                val detail = ad?.errorMessage?.takeIf { it.isNotBlank() }
                val message = if (detail != null) {
                    "Iklan Start.io belum tersedia ($detail)."
                } else {
                    "Iklan Start.io belum tersedia saat ini."
                }
                listener.onAdFailed(message)
            }
        })
    }

    fun show(activity: Activity) {
        val ad = rewardedAd
        if (ad == null || !isAdLoaded) {
            listener.onAdFailed("Iklan belum siap, sedang memuat ulang.")
            loadAd()
            return
        }
        isAdLoaded = false
        rewardedAd = null

        var rewardGranted = false
        ad.setVideoListener(VideoListener {
            if (!rewardGranted) {
                rewardGranted = true
                listener.onRewardEarned(REWARD_COINS)
            }
        })

        ad.showAd(object : AdDisplayListener {
            override fun adHidden(ad: Ad) {
                listener.onAdClosed()
                loadAd()
            }

            override fun adDisplayed(ad: Ad) {
                // Ad displayed
            }

            override fun adClicked(ad: Ad) {
                // Ad clicked
            }

            override fun adNotDisplayed(ad: Ad) {
                val reason = ad.errorMessage?.takeIf { it.isNotBlank() } ?: "Gagal menampilkan iklan"
                listener.onAdFailed(reason)
                loadAd()
            }
        })
    }

    companion object {
        private const val APP_ID = "211933644"
        private const val REWARD_COINS = 5
    }
}
