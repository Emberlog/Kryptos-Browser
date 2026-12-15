package com.kryptos.browser.tor

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.webkit.ProxyConfig
import androidx.webkit.ProxyController
import org.torproject.jni.TorService
import java.util.concurrent.CopyOnWriteArrayList

/**
 * TorManager — V6 Tor integration ka core.
 *
 * Orbot-free: tor-android library ke andar embedded `TorService` (libtor.so)
 * ko start/stop karta hai, SOCKS port detect karta hai, aur WebView ke saare
 * traffic ko us SOCKS5 proxy pe bhejta hai.
 *
 * Public API:
 *   - startTor(context) / stopTor(context)
 *   - addListener(l) / removeListener(l)
 *   - applyProxy(context, socksPort) / clearProxy(context)
 *   - isTorRunning()
 */
object TorManager {

    private const val TAG = "TorManager"
    private const val LOCALHOST = "127.0.0.1"
    private const val POLL_INTERVAL_MS = 1000L
    private const val START_TIMEOUT_MS = 90_000L // 90s — Tor bootstrap kabhi kabhi slow hota hai

    interface TorStatusListener {
        fun onStarting()
        fun onConnected(socksPort: Int)
        fun onStopped()
        fun onFailed(reason: String)
    }

    private val listeners = CopyOnWriteArrayList<TorStatusListener>()
    private var isRunning = false
    private val mainHandler = Handler(Looper.getMainLooper())
    private var pollRunnable: Runnable? = null

    fun addListener(l: TorStatusListener) {
        listeners.addIfAbsent(l)
    }

    fun removeListener(l: TorStatusListener) {
        listeners.remove(l)
    }

    fun isTorRunning(): Boolean = isRunning

    // ============================================================
    // Start / Stop
    // ============================================================

    fun startTor(context: Context): Boolean {
        // Agar Tor pehle se chal raha hai (app restart ke baad bhi service zinda ho sakti hai)
        val existingPort = safeSocksPort()
        if (existingPort > 0) {
            isRunning = true
            notifyListeners { it.onConnected(existingPort) }
            return true
        }

        try {
            val appContext = context.applicationContext
            val intent = Intent(appContext, TorService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                ContextCompat.startForegroundService(appContext, intent)
            } else {
                appContext.startService(intent)
            }
            notifyListeners { it.onStarting() }
            pollUntilReady()
            return true
        } catch (e: Throwable) {
            Log.e(TAG, "startTor error", e)
            notifyListeners { it.onFailed(e.message ?: "Failed to start Tor") }
            return false
        }
    }

    fun stopTor(context: Context) {
        pollRunnable?.let { mainHandler.removeCallbacks(it) }
        pollRunnable = null
        try {
            context.applicationContext.stopService(
                Intent(context.applicationContext, TorService::class.java)
            )
        } catch (e: Throwable) {
            Log.e(TAG, "stopTor error", e)
        }
        isRunning = false
        notifyListeners { it.onStopped() }
    }

    // ============================================================
    // Port polling
    // ============================================================

    private fun pollUntilReady() {
        val startTime = System.currentTimeMillis()
        pollRunnable = object : Runnable {
            override fun run() {
                val port = safeSocksPort()
                if (port > 0) {
                    isRunning = true
                    notifyListeners { it.onConnected(port) }
                    pollRunnable = null
                    return
                }
                if (System.currentTimeMillis() - startTime >= START_TIMEOUT_MS) {
                    notifyListeners { it.onFailed("Tor didn't start in time") }
                    pollRunnable = null
                    return
                }
                mainHandler.postDelayed(this, POLL_INTERVAL_MS)
            }
        }
        mainHandler.postDelayed(pollRunnable!!, POLL_INTERVAL_MS)
    }

    private fun safeSocksPort(): Int = try {
        TorService.getSocksPort()
    } catch (e: Throwable) {
        0
    }

    private fun notifyListeners(action: (TorStatusListener) -> Unit) {
        mainHandler.post { listeners.forEach(action) }
    }

    // ============================================================
    // WebView proxy
    // ============================================================

    /**
     * Saare WebView traffic ko Tor ke SOCKS5 port pe force karta hai.
     * No direct fallback — kuch bhi bypass nahi karega. Agar Tor down hua
     * toh requests fail hongi (jo Tor-mode ke liye chahiye).
     */
    fun applyProxy(context: Context, socksPort: Int) {
        if (socksPort <= 0) {
            Log.w(TAG, "applyProxy: invalid port $socksPort")
            return
        }
        try {
            val config = ProxyConfig.Builder()
                .addProxyRule("socks5://$LOCALHOST:$socksPort")
                .build()
            ProxyController.getInstance().setProxyOverride(
                config,
                ContextCompat.getMainExecutor(context.applicationContext),
                Runnable { Log.d(TAG, "Proxy override applied: socks5://$LOCALHOST:$socksPort") }
            )
        } catch (e: Throwable) {
            Log.e(TAG, "applyProxy error", e)
        }
    }

    fun clearProxy(context: Context) {
        try {
            ProxyController.getInstance().clearProxyOverride(
                ContextCompat.getMainExecutor(context.applicationContext),
                Runnable { Log.d(TAG, "Proxy override cleared") }
            )
        } catch (e: Throwable) {
            Log.e(TAG, "clearProxy error", e)
        }
    }
}
