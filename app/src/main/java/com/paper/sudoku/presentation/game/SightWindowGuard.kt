package com.paper.sudoku.presentation.game

import android.view.Window
import android.view.WindowManager.LayoutParams.FLAG_SECURE
import androidx.core.view.doOnDetach
import java.util.WeakHashMap

/**
 * Main-thread only. The solution is drawn exclusively into the separate SecureOn
 * dialog window. Protect the host too, including while Android takes task snapshots.
 */
internal class SightWindowGuard(private val host: Window) {
    private var dialog: Window? = null
    private var closed = false
    private val ownsFlag = host in owners || !host.isSecure()

    init {
        if (ownsFlag) {
            host.addFlags(FLAG_SECURE)
            owners[host] = (owners[host] ?: 0) + 1
        }
    }

    fun bind(window: Window): Boolean {
        if (closed || window === host) return false
        dialog = window
        return isProtected()
    }

    fun isProtected(): Boolean = !closed && host.isSecure() && dialog?.isSecure() == true

    fun close() {
        if (closed) return
        closed = true
        val decor = dialog?.decorView
        dialog = null
        if (!ownsFlag) return
        // Compose and WindowManager can dispose in either order. Never clear the
        // dialog's flag, even while its final surface is being torn down.
        if (decor != null && decor.isAttachedToWindow) {
            decor.doOnDetach { releaseHost() }
        } else {
            releaseHost()
        }
    }

    private fun releaseHost() {
        val count = owners[host] ?: return
        if (count > 1) owners[host] = count - 1
        else {
            owners.remove(host)
            host.clearFlags(FLAG_SECURE)
        }
    }

    private companion object {
        // A second activation can start while an earlier dialog is detaching.
        val owners = WeakHashMap<Window, Int>()
        fun Window.isSecure() = attributes.flags and FLAG_SECURE != 0
    }
}
