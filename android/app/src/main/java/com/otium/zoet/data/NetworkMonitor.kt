package com.otium.zoet.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

class NetworkMonitor(context: Context) {
    private val cm = context.applicationContext
        .getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val released = AtomicBoolean(false)
    private val registered = AtomicBoolean(false)
    private var debounceJob: Job? = null

    private val _isOnline = MutableStateFlow(checkConnected())
    val isOnline: StateFlow<Boolean> = _isOnline.asStateFlow()

    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            scheduleUpdate(checkConnected())
        }

        override fun onLost(network: Network) {
            scheduleUpdate(checkConnected())
        }

        override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
            val active = runCatching { cm?.activeNetwork }.getOrNull()
            val online = if (active != null && active == network) {
                hasValidatedInternet(networkCapabilities)
            } else {
                checkConnected()
            }
            scheduleUpdate(online)
        }
    }

    init {
        cm?.let { manager ->
            runCatching {
                manager.registerDefaultNetworkCallback(callback)
                registered.set(true)
            }
        }
    }

    fun refresh(): Boolean {
        val current = checkConnected()
        debounceJob?.cancel()
        _isOnline.value = current
        return current
    }

    fun release() {
        if (!released.compareAndSet(false, true)) return
        debounceJob?.cancel()
        scope.cancel()
        if (registered.compareAndSet(true, false)) {
            runCatching { cm?.unregisterNetworkCallback(callback) }
        }
    }

    private fun scheduleUpdate(targetOnline: Boolean) {
        if (released.get()) return
        debounceJob?.cancel()
        if (_isOnline.value == targetOnline) return
        val delayMs = if (targetOnline) ONLINE_DEBOUNCE_MS else OFFLINE_DEBOUNCE_MS
        debounceJob = scope.launch {
            delay(delayMs)
            if (!released.get()) {
                _isOnline.value = checkConnected()
            }
        }
    }

    private fun checkConnected(): Boolean {
        val manager = cm ?: return true
        val active = runCatching { manager.activeNetwork }.getOrNull() ?: return false
        val caps = runCatching { manager.getNetworkCapabilities(active) }.getOrNull() ?: return false
        return hasValidatedInternet(caps)
    }

    private fun hasValidatedInternet(caps: NetworkCapabilities): Boolean {
        if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) return false
        if (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL)) return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
            !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_SUSPENDED)
        ) {
            return false
        }
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    private companion object {
        const val ONLINE_DEBOUNCE_MS = 150L
        const val OFFLINE_DEBOUNCE_MS = 650L
    }
}
