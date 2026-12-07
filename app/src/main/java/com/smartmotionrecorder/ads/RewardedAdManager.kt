package com.smartmotionrecorder.ads

import android.app.Activity
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.webkit.WebView
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.rewarded.RewardItem
import com.google.android.gms.ads.rewarded.RewardedAd
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback
import com.smartmotionrecorder.BuildConfig

class RewardedAdManager(private val context: Context, private val listener: Listener) {
    interface Listener {
        fun onRewardEarned(amount: Int)
        fun onAdFailed(message: String)
        fun onAdClosed()
        fun onAdLoaded()
        fun onAdLog(message: String) {}
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private var rewardedAd: RewardedAd? = null
    private var isInitialized = false
    private var isInitializing = false
    private var isLoading = false
    private var loadGeneration = 0L
    private var jsEngineRetried = false

    private val timeoutRunnable = Runnable {
        if (isLoading || isInitializing) {
            Log.w(TAG, "AdMob load timed out after ${LOAD_TIMEOUT_MS}ms")
            isInitializing = false
            isLoading = false
            listener.onAdLog("AdMob timeout saat memuat iklan demo")
            listener.onAdFailed("Waktu tunggu muat iklan habis. Periksa koneksi internet atau matikan Private DNS / pemblokir iklan, lalu coba Muat Ulang.")
        }
    }

    fun initialize() {
        mainHandler.post {
            if (isInitialized) {
                loadAd()
                return@post
            }
            if (isInitializing) return@post
            isInitializing = true
            isLoading = true
            scheduleTimeout()
            listener.onAdLog("Menginisialisasi AdMob demo (${BuildConfig.ADMOB_REWARDED_AD_UNIT})")
            try {
                MobileAds.initialize(context.applicationContext) {
                    mainHandler.post {
                        isInitialized = true
                        isInitializing = false
                        isLoading = false
                        listener.onAdLog("AdMob SDK siap, memuat iklan demo...")
                        loadAdInternal(force = true)
                    }
                }
            } catch (t: Throwable) {
                cancelTimeout()
                isInitializing = false
                isLoading = false
                Log.e(TAG, "MobileAds.initialize failed", t)
                val msg = "Gagal inisialisasi AdMob: ${t.localizedMessage ?: t.javaClass.simpleName}"
                listener.onAdLog(msg)
                listener.onAdFailed(msg)
            }
        }
    }

    fun isReady(): Boolean = rewardedAd != null && !isLoading

    fun loadAd(force: Boolean = false) {
        mainHandler.post {
            if (force) {
                jsEngineRetried = false
            }
            if (!isInitialized) {
                initialize()
                return@post
            }
            loadAdInternal(force)
        }
    }

    private fun loadAdInternal(force: Boolean) {
        if (rewardedAd != null && !force) {
            listener.onAdLoaded()
            return
        }
        if (isLoading && !force) return

        cancelTimeout()
        if (force) {
            rewardedAd = null
        }
        isLoading = true
        val currentGen = ++loadGeneration
        scheduleTimeout()

        try {
            val adRequest = AdRequest.Builder().build()
            RewardedAd.load(
                context,
                BuildConfig.ADMOB_REWARDED_AD_UNIT,
                adRequest,
                object : RewardedAdLoadCallback() {
                    override fun onAdFailedToLoad(error: LoadAdError) {
                        if (currentGen != loadGeneration) return
                        cancelTimeout()
                        rewardedAd = null
                        isLoading = false
                        Log.w(TAG, "AdMob failed to load: code=${error.code}, domain=${error.domain}, msg=${error.message}")
                        if (error.message.contains("JavascriptEngine", ignoreCase = true) && !jsEngineRetried) {
                            jsEngineRetried = true
                            listener.onAdLog("WebView/JS Engine belum siap, mencoba muat ulang otomatis...")
                            isLoading = true
                            mainHandler.postDelayed({
                                if (currentGen == loadGeneration) {
                                    isLoading = false
                                    loadAdInternal(force = true)
                                }
                            }, JS_ENGINE_RETRY_DELAY_MS)
                            return
                        }
                        val formatted = formatAdError(error)
                        listener.onAdLog("Iklan gagal dimuat (kode ${error.code}): ${error.message}")
                        listener.onAdFailed(formatted)
                    }

                    override fun onAdLoaded(ad: RewardedAd) {
                        if (currentGen != loadGeneration) return
                        cancelTimeout()
                        jsEngineRetried = false
                        rewardedAd = ad
                        isLoading = false
                        Log.i(TAG, "AdMob demo rewarded ad loaded")
                        listener.onAdLog("Iklan demo AdMob siap ditonton")
                        listener.onAdLoaded()
                    }
                }
            )
        } catch (t: Throwable) {
            if (currentGen != loadGeneration) return
            cancelTimeout()
            rewardedAd = null
            isLoading = false
            Log.e(TAG, "RewardedAd.load threw exception", t)
            val msg = "Gagal meminta iklan: ${t.localizedMessage ?: t.javaClass.simpleName}"
            listener.onAdLog(msg)
            listener.onAdFailed(msg)
        }
    }

    fun show(activity: Activity) {
        mainHandler.post {
            val ad = rewardedAd
            if (ad == null) {
                listener.onAdFailed("Iklan belum siap, sedang memuat ulang.")
                loadAd(force = true)
                return@post
            }
            rewardedAd = null
            var rewardEarned = false
            ad.fullScreenContentCallback = object : FullScreenContentCallback() {
                override fun onAdShowedFullScreenContent() {
                    Log.i(TAG, "AdMob rewarded ad showed")
                    listener.onAdLog("Iklan demo AdMob ditampilkan")
                }

                override fun onAdDismissedFullScreenContent() {
                    Log.i(TAG, "AdMob rewarded ad dismissed (rewardEarned=$rewardEarned)")
                    listener.onAdClosed()
                    loadAd(force = true)
                }

                override fun onAdFailedToShowFullScreenContent(adError: AdError) {
                    Log.w(TAG, "AdMob failed to show: code=${adError.code}, msg=${adError.message}")
                    val msg = "Iklan gagal ditampilkan (kode ${adError.code}): ${adError.message}"
                    listener.onAdLog(msg)
                    listener.onAdFailed(msg)
                    loadAd(force = true)
                }
            }
            try {
                ad.show(activity) { rewardItem: RewardItem ->
                    rewardEarned = true
                    Log.i(TAG, "AdMob reward earned: ${rewardItem.amount}")
                    listener.onRewardEarned(rewardItem.amount)
                }
            } catch (t: Throwable) {
                Log.e(TAG, "ad.show failed", t)
                val msg = "Gagal membuka iklan: ${t.localizedMessage ?: t.javaClass.simpleName}"
                listener.onAdLog(msg)
                listener.onAdFailed(msg)
                loadAd(force = true)
            }
        }
    }

    fun destroy() {
        cancelTimeout()
        loadGeneration++
        rewardedAd = null
        isLoading = false
        isInitializing = false
    }

    private fun scheduleTimeout() {
        mainHandler.removeCallbacks(timeoutRunnable)
        mainHandler.postDelayed(timeoutRunnable, LOAD_TIMEOUT_MS)
    }

    private fun cancelTimeout() {
        mainHandler.removeCallbacks(timeoutRunnable)
    }

    private fun webViewStatusSummary(): String {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return "WebView API <26"
        val pkg = try {
            WebView.getCurrentWebViewPackage()
        } catch (_: Throwable) {
            null
        }
        return if (pkg == null) {
            "WebView: TIDAK AKTIF/HILANG"
        } else {
            "WebView: ${pkg.packageName} (${pkg.versionName ?: "?"})"
        }
    }

    private fun formatAdError(error: LoadAdError): String {
        val cleaned = error.message.replace(Regex("<https?://[^>]+>"), "").trim()
        if (cleaned.contains("JavascriptEngine", ignoreCase = true)) {
            val webViewInfo = webViewStatusSummary()
            listener.onAdLog(webViewInfo)
            return "Gagal membuat JavascriptEngine AdMob (kode ${error.code}, $webViewInfo).\n\n" +
                "Solusi di HP:\n" +
                "1. Matikan Private DNS / AdBlocker / VPN (mis. AdGuard DNS) atau coba ganti jaringan ke Data Seluler.\n" +
                "2. Update/aktifkan Android System WebView, Google Chrome, dan Google Play Services di Play Store."
        }
        return when (error.code) {
            AdRequest.ERROR_CODE_NETWORK_ERROR ->
                "Gagal memuat iklan karena jaringan/DNS terblokir (kode ${error.code}). Pastikan internet aktif dan matikan Private DNS / AdBlocker."
            AdRequest.ERROR_CODE_NO_FILL ->
                "Stok iklan demo sementara kosong (kode ${error.code}: No fill). Tekan Muat Ulang beberapa saat lagi."
            AdRequest.ERROR_CODE_INVALID_REQUEST ->
                "Permintaan iklan tidak valid (kode ${error.code}): $cleaned"
            AdRequest.ERROR_CODE_APP_ID_MISSING ->
                "App ID AdMob belum terpasang di manifest (kode ${error.code})."
            else -> {
                if (cleaned.contains("Publisher data not found", ignoreCase = true)) {
                    "Iklan belum aktif di AdMob (kode ${error.code})."
                } else {
                    "Iklan belum tersedia (kode ${error.code}): $cleaned"
                }
            }
        }
    }

    companion object {
        private const val TAG = "RewardedAdManager"
        private const val LOAD_TIMEOUT_MS = 15_000L
        private const val JS_ENGINE_RETRY_DELAY_MS = 2_500L
    }
}
