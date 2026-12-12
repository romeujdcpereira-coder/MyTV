package com.romeu.mytv.player

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities

object Vpn {
    const val WINDSCRIBE = "com.windscribe.vpn"

    fun isActive(context: Context): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        @Suppress("DEPRECATION")
        return cm.allNetworks.any { n ->
            cm.getNetworkCapabilities(n)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
        }
    }

    /** Opens Windscribe. Returns false if it isn't installed. */
    fun openWindscribe(context: Context): Boolean {
        val pm = context.packageManager
        val intent: Intent = pm.getLeanbackLaunchIntentForPackage(WINDSCRIBE)
            ?: pm.getLaunchIntentForPackage(WINDSCRIBE)
            ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        return true
    }
}
