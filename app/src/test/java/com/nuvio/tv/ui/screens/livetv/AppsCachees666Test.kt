package com.nuvio.tv.ui.screens.livetv

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppsCachees666Test {
    @Test fun `16-12 applis cachees meme avec leur nom francais`() {
        assertTrue(hiddenApp666("Input Viewer", "com.nvidia.inputviewer"))
        assertTrue(hiddenApp666("Fichiers", "com.android.documentsui"))
        assertTrue(hiddenApp666("Mise à niveau du système", "com.nvidia.ota"))
        assertTrue(hiddenApp666("Localisateur de télécommande", "com.nvidia.remotelocator"))
        assertTrue(hiddenApp666("Remote Locator", "com.nvidia.remotelocator"))
        assertTrue(hiddenApp666("GeForce NOW", "com.nvidia.geforcenow"))
        assertTrue(hiddenApp666("Galerie", "com.android.gallery3d"))
        assertTrue(hiddenApp666("Live Channels", "com.google.android.tv"))
        assertTrue(hiddenApp666("Chaînes en direct", "com.google.android.tv"))
        assertFalse(hiddenApp666("Plex", "com.plexapp.android"))
        assertFalse(hiddenApp666("Android TV Remote Service", "com.google.android.tv.remote.service"))
        assertFalse(hiddenApp666("Profils", "com.example.profiles"))
        assertFalse(hiddenApp666("YouTube", "com.google.android.youtube.tv"))
    }
}
