package com.upr.proxy

import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat

/**
 * Quick Settings Tile para Android 7+.
 * Aparece en el panel de notificaciones rápidas y permite
 * conectar/desconectar la VPN con un solo toque.
 */
@RequiresApi(api = Build.VERSION_CODES.N)
class VpnTileService : TileService() {

    private val ui = Handler(Looper.getMainLooper())

    override fun onStartListening() {
        super.onStartListening()
        updateTile()
    }

    override fun onTileAdded() {
        super.onTileAdded()
        L.i("VpnTile", "Tile añadido al panel")
        updateTile()
    }

    override fun onClick() {
        super.onClick()
        val running = ProxyStatus.vpnRunning.get()

        // Si hay una conexión/desconexión en curso, no encolamos otra orden.
        if (ProxyStatus.desiredConnected.get() != running) {
            L.i("VpnTile", "Toque ignorado: transición en curso")
            updateTile()
            return
        }

        if (running) {
            L.i("VpnTile", "Deteniendo VPN desde Tile")
            val stop = Intent(this, ProxyVpnService::class.java)
            stop.action = ProxyVpnService.ACTION_STOP
            startService(stop)
        } else {
            L.i("VpnTile", "Iniciando VPN desde Tile")
            val prefs = SecurePrefs.get(this)
            val start = Intent(this, ProxyVpnService::class.java)
            start.putExtra("server", prefs.getString("server", "proxy.upr.edu.cu"))
            start.putExtra("port", prefs.getString("port", "8080"))
            start.putExtra("user", prefs.getString("user", ""))
            start.putExtra("password", prefs.getString("password", ""))
            ContextCompat.startForegroundService(this, start)
        }

        // Actualizar el icono inmediatamente y revalidar cuando el servicio
        // haya cambiado realmente de estado.
        updateTile()
        ui.postDelayed({ updateTile() }, 1200)
    }

    private fun updateTile() {
        val tile = qsTile ?: return

        val running = ProxyStatus.vpnRunning.get()
        val iconRes = R.drawable.ic_notification
        val subtitle = if (running) "Conectado" else "Desconectado"

        tile.icon = Icon.createWithResource(this, iconRes)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = subtitle
            tile.contentDescription = "UPR Proxy · $subtitle"
        }
        tile.state = if (running) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.updateTile()
    }
}
