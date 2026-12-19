package io.github.workbydivyanshu.vpngui

import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class VpnTileService : TileService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onStartListening() {
        super.onStartListening()
        scope.launch { updateTile() }
    }

    override fun onClick() {
        super.onClick()
        val app = application as VpnApplication
        scope.launch {
            val running = app.wireGuard.runningTunnelNames()
            if (running.isNotEmpty()) {
                app.wireGuard.disconnect(running.first()) {}
                updateTile()
                return@launch
            }
            if (app.wireGuard.prepareIntent() != null || app.profileStore.list().isEmpty()) {
                openApp()
                return@launch
            }
            val tile = qsTile
            if (tile != null) {
                tile.state = Tile.STATE_UNAVAILABLE
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    tile.subtitle = "Connecting…"
                }
                tile.updateTile()
            }
            app.reconnectLastProfile()
            updateTile()
        }
    }

    private suspend fun updateTile() {
        val tile = qsTile ?: return
        val app = application as VpnApplication
        val profiles = app.profileStore.list()
        val running = app.wireGuard.runningTunnelNames()
        val active = profiles.firstOrNull { it.tunnelName in running }
        if (active != null) {
            tile.state = Tile.STATE_ACTIVE
            tile.label = active.label
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                tile.subtitle = "Connected"
            }
        } else {
            tile.state = Tile.STATE_INACTIVE
            tile.label = "VPN"
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                tile.subtitle = if (profiles.isEmpty()) "Add config" else "Off"
            }
        }
        tile.updateTile()
    }

    private fun openApp() {
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        startActivityAndCollapseCompat(intent)
    }

    @Suppress("DEPRECATION")
    private fun startActivityAndCollapseCompat(intent: Intent) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startActivityAndCollapse(
                android.app.PendingIntent.getActivity(
                    this,
                    0,
                    intent,
                    android.app.PendingIntent.FLAG_IMMUTABLE,
                ),
            )
        } else {
            startActivityAndCollapse(intent)
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
