package com.nuvio.tv.core.tools

import com.nuvio.tv.core.player.StreamAutoPlaySelector
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 20/12 (David) : Breeder 2026 → fichiers de 2020, Soy → Bloodline 2018, résumés pas en français. */
class Garde20Dec666Test {
    @Test fun `un fichier d'une autre annee est un autre film`() {
        assertTrue(StreamAutoPlaySelector.otherYear666("Breeder.2020.MULTi.1080p.BluRay.x264", 2026))
        assertFalse(StreamAutoPlaySelector.otherYear666("Breeder.2026.FRENCH.1080p.WEB", 2026))
        assertFalse(StreamAutoPlaySelector.otherYear666("Cat.Cam.2025.TRUEFRENCH.HDLight.1080p", 2026))
        assertFalse(StreamAutoPlaySelector.otherYear666("Breeder FRENCH 1080p WEB", 2026))       // pas d'année : pas jugé
        assertFalse(StreamAutoPlaySelector.otherYear666("Blade.Runner.2049.2017.MULTi.2160p", 2017))
        assertFalse(StreamAutoPlaySelector.otherYear666("Breeder.2020.MULTi.1080p", null))
    }

    @Test fun `fiche TMDB et IMDb de deux annees differentes`() {
        assertTrue(VfCheck666.imdbYearClash(2026, 2018))
        assertFalse(VfCheck666.imdbYearClash(2026, 2025))
        assertFalse(VfCheck666.imdbYearClash(null, 2018))
    }

    @Test fun `langue du resume`() {
        assertEquals("fr", Traduction666.language("Un jeune homme découvre que sa famille cache un secret terrible dans la maison de son enfance."))
        assertEquals("en", Traduction666.language("A young man discovers that his family is hiding a terrible secret in the house where he grew up."))
        assertEquals("es", Traduction666.language("Un joven descubre que su familia esconde un secreto terrible en la casa de su infancia y por eso huye."))
        assertNull(Traduction666.language("Soy"))
    }
}
