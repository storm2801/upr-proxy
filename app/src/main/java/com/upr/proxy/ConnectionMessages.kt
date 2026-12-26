package com.upr.proxy

/**
 * Mensajes de conexión para el usuario.
 *
 * Son instructivos, en español y sin detalles técnicos crudos. Los detalles
 * (clase de error, código HTTP, red) se escriben solo en el registro con [L].
 */
object ConnectionMessages {
    const val MISSING_CREDENTIALS = "Faltan el usuario o la contraseña. Escríbelos e inténtalo de nuevo."
    const val AUTH_FAILED = "Usuario o contraseña incorrectos. Revisa tus datos e inténtalo de nuevo."
    const val PROXY_VERIFIED = "El proxy responde y acepta tus credenciales."
    const val PROXY_REJECTED = "El proxy respondió, pero rechazó la solicitud. Espera unos minutos e inténtalo de nuevo."
    const val PROXY_UNREACHABLE =
        "No se pudo contactar el proxy de la UPR. Comprueba que estás en la WiFi de la UPR e inténtalo de nuevo."
    const val VERIFY_ERROR =
        "No se pudo comprobar la conexión con el proxy. Revisa tus datos e inténtalo de nuevo."
    const val NO_UPR_WIFI =
        "Conéctate a la WiFi de la UPR para usar la VPN. No se usaron datos móviles."
    const val NO_WIFI_CUSTOM =
        "Conéctate a una red WiFi para usar la VPN. No se usaron datos móviles."
    const val NETWORK_LOST =
        "Se perdió la conexión con la WiFi de la UPR. La VPN se detuvo para no usar datos móviles. " +
            "Vuelve a conectarte cuando estés en la WiFi de la UPR."
    const val NETWORK_LOST_CUSTOM =
        "Se perdió la conexión WiFi. La VPN se detuvo para no usar datos móviles. " +
            "Vuelve a conectarte cuando tengas WiFi."
    const val NETWORK_CHANGED =
        "La red WiFi cambió. La VPN se detuvo. Vuelve a conectarte en la WiFi de la UPR."
    const val NETWORK_CHANGED_CUSTOM =
        "La red WiFi cambió. La VPN se detuvo. Vuelve a conectarte cuando tengas una conexión estable."
    const val VPN_TUNNEL_ERROR = "No se pudo iniciar el túnel de la VPN. Inténtalo de nuevo."
    const val VPN_START_ERROR = "No se pudo iniciar la VPN. Revisa tus datos e inténtalo de nuevo."
    const val VPN_STOPPED = "La VPN se detuvo de forma inesperada. Vuelve a intentarlo."
    const val PORTAL_NO_WIFI = "No estás conectado a la WiFi de la UPR. Conéctate y vuelve a intentarlo."
    const val PORTAL_NETWORK_ERROR = "No se pudo consultar el estado de la red. Inténtalo de nuevo."
    const val PORTAL_REJECTED = "El portal rechazó tu usuario o contraseña. Revísalos e inténtalo de nuevo."
    const val PORTAL_ERROR = "El portal de la UPR no respondió correctamente. Inténtalo de nuevo en unos minutos."
    const val PORTAL_UNREACHABLE =
        "No se pudo contactar el portal de la UPR. Comprueba que estás en la WiFi e inténtalo de nuevo."
    const val PORTAL_SESSION_PENDING =
        "El portal no confirmó el inicio de sesión. Abre la intranet e inicia sesión manualmente."
    const val PORTAL_ALREADY_ACTIVE = "El acceso a internet ya está activo."
    const val PORTAL_LOGIN_ERROR = "No se pudo iniciar sesión en el portal. Inténtalo de nuevo o abre la intranet manualmente."
    const val PORTAL_NETWORK_NOT_ACCESSIBLE =
        "La red tiene acceso, pero el proxy no respondió. Vuelve a intentarlo en unos segundos."

    fun noNetworkFor(serverHost: String?): String =
        if (UprNetworkPolicy.requiresUprWifi(serverHost)) NO_UPR_WIFI else NO_WIFI_CUSTOM

    fun networkStopMessage(reason: UprNetworkPolicy.StopReason?, serverHost: String?): String {
        val uprRequired = UprNetworkPolicy.requiresUprWifi(serverHost)
        return when (reason) {
            UprNetworkPolicy.StopReason.NETWORK_CHANGED ->
                if (uprRequired) NETWORK_CHANGED else NETWORK_CHANGED_CUSTOM
            else -> if (uprRequired) NETWORK_LOST else NETWORK_LOST_CUSTOM
        }
    }
}
