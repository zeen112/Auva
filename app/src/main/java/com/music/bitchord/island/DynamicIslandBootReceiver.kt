package com.music.bitchord.island

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Brings the island back after a reboot, when it was on before the phone
 * went down.
 *
 * A receiver runs in a fresh process, so the switch is read straight from
 * the persisted preferences it is backed by rather than from the in-memory
 * flow. Starting goes through [DynamicIsland.sync], which re-checks the
 * overlay permission and swallows a refused foreground-service start, so a
 * boot with the permission revoked just leaves the island off instead of
 * crashing the boot.
 *
 * The Application's onCreate — [com.music.bitchord.BitChordApplication],
 * which loads AppSettings — always runs before any receiver in the
 * process, so the flow [DynamicIsland.sync] reads is loaded by the time
 * it runs; the persisted read here is what decides at boot, independent
 * of that ordering.
 */
class DynamicIslandBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != Intent.ACTION_BOOT_COMPLETED) return
        runCatching {
            val enabled = context
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_DYNAMIC_ISLAND_ENABLED, false)
            if (enabled) DynamicIsland.sync(context.applicationContext)
        }
    }

    companion object {
        // Mirrors AppSettings' backing store — see AppSettings.init and
        // setDynamicIslandEnabled.
        private const val PREFS_NAME = "bitchord_settings"
        private const val KEY_DYNAMIC_ISLAND_ENABLED = "dynamic_island_enabled"
    }
}
