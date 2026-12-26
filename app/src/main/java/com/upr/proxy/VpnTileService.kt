package com.upr.proxy

import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.widget.Toast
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
            try {
                startService(stop)
            } catch (e: Exception) {
                L.w("VpnTile", "No se pudo pedir STOP al servicio: ${e.javaClass.simpleName}")
                runCatching { stopService(Intent(this, ProxyVpnService::class.java)) }
            }
        } else {
            val prefs = SecurePrefs.get(this)
            val host = prefs.getString("server", "proxy.upr.edu.cu") ?: "proxy.upr.edu.cu"
            val user = prefs.getString("user", "") ?: ""
            val pass = prefs.getString("password", "") ?: ""
            if (user.isBlank() || pass.isEmpty()) {
                L.w("VpnTile", "Inicio rechazado: faltan credenciales")
                Toast.makeText(this, ConnectionMessages.MISSING_CREDENTIALS, Toast.LENGTH_LONG).show()
                updateTile()
                return
            }
            if (NetworkProbe.allowedWifiNetwork(this, host) == null) {
                L.w("VpnTile", "Inicio rechazado: sin WiFi permitida para $host")
                Toast.makeText(this, ConnectionMessages.noNetworkFor(host), Toast.LENGTH_LONG).show()
                updateTile()
                return
            }
            L.i("VpnTile", "Iniciando VPN desde Tile")
            val start = Intent(this, ProxyVpnService::class.java)
            start.putExtra("server", host)
            start.putExtra("port", prefs.getString("port", "8080"))
            start.putExtra("user", user)
            start.putExtra("password", pass)
            try {
                ContextCompat.startForegroundService(this, start)
            } catch (e: Exception) {
                L.w("VpnTile", "No se pudo iniciar el servicio desde Tile: ${e.javaClass.simpleName}")
                Toast.makeText(
                    this,
                    "No se pudo iniciar la VPN desde el panel. Abre UPR Proxy e inténtalo de nuevo.",
                    Toast.LENGTH_LONG,
                ).show()
            }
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
