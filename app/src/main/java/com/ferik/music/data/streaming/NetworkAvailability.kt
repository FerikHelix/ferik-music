package com.ferik.music.data.streaming

import android.content.Context
import android.net.ConnectivityManager

/**
 * Whether the device currently has a connected network. Used only to fail
 * streaming requests immediately when offline (airplane mode etc.); a
 * connected-but-dead network is covered by the repository's timeout.
 */
@Suppress("DEPRECATION") // activeNetworkInfo works on API 26 through current
fun isNetworkAvailable(context: Context): Boolean {
    val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        ?: return true // cannot tell: let the request try
    return manager.activeNetworkInfo?.isConnected == true
}
