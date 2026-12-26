package com.upr.proxy

import java.util.Locale

/**
 * Guías de ayuda para el usuario: ahorro de batería por fabricante y Play
 * Protect. El texto es puro para probarlo en la JVM y se muestra también en
 * «Acerca de».
 */
object DeviceHelp {
    data class ManufacturerGuide(
        val key: String,
        val label: String,
        val steps: List<String>,
    )

    fun manufacturerKey(manufacturer: String?): String {
        val m = manufacturer?.trim()?.lowercase(Locale.US).orEmpty()
        return when {
            m.contains("samsung") -> "samsung"
            m.contains("xiaomi") || m.contains("redmi") || m.contains("poco") -> "xiaomi"
            m.contains("huawei") || m.contains("honor") -> "huawei"
            m.contains("oneplus") -> "oneplus"
            m.contains("oppo") || m.contains("realme") -> "oppo"
            m.contains("vivo") || m.contains("iqoo") -> "vivo"
            m.contains("motorola") || m.contains("moto") -> "motorola"
            else -> "generic"
        }
    }

    fun guide(manufacturer: String?): ManufacturerGuide {
        return when (manufacturerKey(manufacturer)) {
            "samsung" -> ManufacturerGuide(
                key = "samsung",
                label = "Samsung (One UI)",
                steps = listOf(
                    "Ajustes → Cuidado del dispositivo → Batería → Límites de uso en segundo plano → UPR Proxy → Sin restricciones.",
                    "Ruta alternativa: Ajustes → Aplicaciones → UPR Proxy → Batería → Sin restricciones.",
                    "En Ajustes → Aplicaciones → UPR Proxy, revisa que el ahorro de datos esté desactivado.",
                ),
            )
            "xiaomi" -> ManufacturerGuide(
                key = "xiaomi",
                label = "Xiaomi, Redmi o POCO (MIUI/HyperOS)",
                steps = listOf(
                    "Ajustes → Aplicaciones → Permisos → Ahorro de batería → UPR Proxy → Sin restricciones.",
                    "Ajustes → Batería → Ahorro de batería → UPR Proxy → Sin restricciones.",
                    "Seguridad → Autoinicio → activa UPR Proxy.",
                    "En Recientes, desliza la tarjeta de UPR Proxy y pulsa el candado para fijarla.",
                ),
            )
            "huawei" -> ManufacturerGuide(
                key = "huawei",
                label = "Huawei u Honor (EMUI/MagicOS)",
                steps = listOf(
                    "Ajustes → Batería → Inicio de aplicaciones → UPR Proxy → Administrar manualmente.",
                    "Activa Autoinicio, Secundaria y Ejecución en segundo plano.",
                    "Ajustes → Batería → Optimización de batería → UPR Proxy → No optimizar.",
                ),
            )
            "oneplus" -> ManufacturerGuide(
                key = "oneplus",
                label = "OnePlus (OxygenOS)",
                steps = listOf(
                    "Ajustes → Batería → Optimización de batería → UPR Proxy → No optimizar.",
                    "Ajustes → Aplicaciones → UPR Proxy → Batería → Permitir actividad en segundo plano.",
                    "Ajustes → Batería → Ahorro de batería → desactiva la optimización si impide conectar.",
                ),
            )
            "oppo" -> ManufacturerGuide(
                key = "oppo",
                label = "OPPO o Realme (ColorOS)",
                steps = listOf(
                    "Ajustes → Batería → Optimización de batería → UPR Proxy → No optimizar.",
                    "Ajustes → Batería → Consumo en segundo plano → UPR Proxy → Permitir.",
                    "Ajustes → Seguridad → Autoinicio → activa UPR Proxy.",
                ),
            )
            "vivo" -> ManufacturerGuide(
                key = "vivo",
                label = "vivo o iQOO (FuntouchOS)",
                steps = listOf(
                    "Ajustes → Batería → Consumo en segundo plano → UPR Proxy → Permitir.",
                    "Ajustes → Batería → Ahorro de batería → UPR Proxy → Sin restricciones.",
                    "Gestor de aplicaciones → Autoinicio → activa UPR Proxy.",
                ),
            )
            "motorola" -> ManufacturerGuide(
                key = "motorola",
                label = "Motorola",
                steps = listOf(
                    "Ajustes → Aplicaciones → UPR Proxy → Batería → Sin restricciones.",
                    "Ajustes → Batería → Optimización de batería → UPR Proxy → No optimizar.",
                ),
            )
            else -> ManufacturerGuide(
                key = "generic",
                label = "Android",
                steps = listOf(
                    "Ajustes → Aplicaciones → UPR Proxy → Batería → Sin restricciones.",
                    "Ajustes → Batería → Optimización de batería → UPR Proxy → No optimizar.",
                    "En ajustes de batería del fabricante, permite la actividad en segundo plano de UPR Proxy.",
                ),
            )
        }
    }

    fun playProtectSteps(): List<String> = listOf(
        "Si Play Protect muestra un aviso al instalar, pulsa «Más detalles» → «Instalar de todos modos».",
        "Para desactivarlo temporalmente: Play Store → foto de perfil → Play Protect → engranaje → desactiva «Analizar apps con Play Protect».",
        "Play Protect se vuelve a activar solo en unos días.",
        "Vuelve a abrir UPR Proxy e intenta instalar o actualizar de nuevo.",
    )
}
