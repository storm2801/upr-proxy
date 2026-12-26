package com.upr.proxy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceHelpTest {

    @Test
    fun manufacturerKeyMapsCommonBrands() {
        assertEquals("samsung", DeviceHelp.manufacturerKey("samsung"))
        assertEquals("samsung", DeviceHelp.manufacturerKey("SAMSUNG"))
        assertEquals("xiaomi", DeviceHelp.manufacturerKey("Xiaomi"))
        assertEquals("xiaomi", DeviceHelp.manufacturerKey("Redmi"))
        assertEquals("xiaomi", DeviceHelp.manufacturerKey("POCO"))
        assertEquals("huawei", DeviceHelp.manufacturerKey("HUAWEI"))
        assertEquals("huawei", DeviceHelp.manufacturerKey("HONOR"))
        assertEquals("oneplus", DeviceHelp.manufacturerKey("OnePlus"))
        assertEquals("oppo", DeviceHelp.manufacturerKey("OPPO"))
        assertEquals("oppo", DeviceHelp.manufacturerKey("realme"))
        assertEquals("vivo", DeviceHelp.manufacturerKey("vivo"))
        assertEquals("vivo", DeviceHelp.manufacturerKey("iQOO"))
        assertEquals("motorola", DeviceHelp.manufacturerKey("motorola"))
        assertEquals("generic", DeviceHelp.manufacturerKey("Google"))
        assertEquals("generic", DeviceHelp.manufacturerKey(""))
        assertEquals("generic", DeviceHelp.manufacturerKey(null))
    }

    @Test
    fun guidesHaveLabelAndUsefulSteps() {
        val manufacturers = listOf(
            "samsung", "Xiaomi", "HUAWEI", "OnePlus", "OPPO", "vivo", "motorola", "Google",
        )
        for (manufacturer in manufacturers) {
            val guide = DeviceHelp.guide(manufacturer)
            assertTrue("Etiqueta vacía para $manufacturer", guide.label.isNotBlank())
            assertTrue("Pocos pasos para $manufacturer", guide.steps.size >= 2)
            assertTrue(guide.steps.all { it.isNotBlank() })
            assertTrue(
                "Sin mención a la app para $manufacturer",
                guide.steps.any { it.contains("UPR Proxy") },
            )
        }
        assertEquals("samsung", DeviceHelp.guide("Samsung").key)
        assertEquals("generic", DeviceHelp.guide("Nokia").key)
    }

    @Test
    fun playProtectGuideIsComplete() {
        val steps = DeviceHelp.playProtectSteps()
        assertEquals(4, steps.size)
        assertTrue(steps.all { it.isNotBlank() })
        assertTrue(steps.first().contains("Play Protect"))
        assertTrue(steps.any { it.contains("Instalar de todos modos") })
        assertFalse(steps.any { it.contains("contraseña") || it.contains("token") })
    }
}
