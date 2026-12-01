package com.nuvio.tv.core.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 01/12 : surveillance de chaque source de Comet666 (C411, YggReborn, compte TorBox, AllDebrid). */
class PluginHealthSources666Test {
    @Test fun `panne ou vide = mauvais, le reste non`() {
        assertTrue(PluginHealth666.isBadSource("panne (HTTP 502)"))
        assertTrue(PluginHealth666.isBadSource("vide"))
        assertFalse(PluginHealth666.isBadSource("ok 30"))
        assertFalse(PluginHealth666.isBadSource("sans clé"))
        assertFalse(PluginHealth666.isBadSource("pas interrogé"))
    }

    @Test fun `la cloche sonne au 2e jour d'affilee`() {
        assertFalse(PluginHealth666.shouldAlertSource(1))
        assertTrue(PluginHealth666.shouldAlertSource(2))
    }

    @Test fun `texte de la cloche`() {
        assertEquals("C411 en panne depuis 2 jours (HTTP 502) : dis-le à Claude",
            PluginHealth666.sourceAlertText(PluginHealth666.Source("C411", "panne (HTTP 502)", 2)))
        assertEquals("AllDebrid ne donne plus rien depuis 3 jours : dis-le à Claude",
            PluginHealth666.sourceAlertText(PluginHealth666.Source("AllDebrid", "vide", 3)))
    }
}
