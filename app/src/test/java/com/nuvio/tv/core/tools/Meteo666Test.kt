package com.nuvio.tv.core.tools

import org.junit.Assert.assertEquals
import org.junit.Test

class Meteo666Test {
    @Test fun `pas de soleil quand il pleut ou que le ciel est couvert`() {
        assertEquals(61, Meteo666.coherentCode(0, 0.4, 0.0, 100))   // photo de David : « ciel dégagé » sous la pluie
        assertEquals(63, Meteo666.coherentCode(0, 3.0, 0.0, 100))
        assertEquals(80, Meteo666.coherentCode(80, 0.5, 0.0, 90))   // averse déjà bien dite : gardée
        assertEquals(71, Meteo666.coherentCode(0, 0.2, 0.3, 100))   // neige
        assertEquals(3, Meteo666.coherentCode(0, 0.0, 0.0, 95))     // couvert, sec
        assertEquals(45, Meteo666.coherentCode(45, 0.0, 0.0, 100))  // brouillard gardé
        assertEquals(2, Meteo666.coherentCode(0, 0.0, 0.0, 60))
        assertEquals(0, Meteo666.coherentCode(0, 0.0, 0.0, 5))      // vrai ciel dégagé
        assertEquals(0, Meteo666.coherentCode(0, 0.0, 0.0, -1))     // pas de mesure : code d'origine
    }
}
