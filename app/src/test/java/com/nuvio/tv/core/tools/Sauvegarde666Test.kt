package com.nuvio.tv.core.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class Sauvegarde666Test {
    @Test fun `16-12 nom de fichier sur pour chaque Shield`() {
        assertEquals("frank-sif.zip", Sauvegarde666.fileName("sif"))
        assertEquals("frank-mdarcy.zip", Sauvegarde666.fileName("mdarcy"))
        assertEquals("frank-etcpasswd.zip", Sauvegarde666.fileName("../../etc/passwd"))
        assertNull(Sauvegarde666.fileName("../"))
    }
}
