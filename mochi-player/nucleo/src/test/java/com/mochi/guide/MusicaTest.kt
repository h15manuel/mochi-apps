package com.mochi.guide

import com.mochi.guide.domain.Musica
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MusicaTest {
    @Test fun temaSimple() = assertEquals("Yuusha" to "YOASOBI", Musica.parseTheme("#1: \"Yuusha (勇者)\" by YOASOBI (eps 1-16)"))
    @Test fun artistaConJapones() = assertEquals(
        "Hana ni Natte" to "Ryokuoushoku Shakai",
        Musica.parseTheme("\"Hana ni Natte (花になって)\" by Ryokuoushoku Shakai (緑黄色社会) (eps 1-12)"),
    )
    @Test fun sinComillas() = assertNull(Musica.parseTheme("Sin tema"))
    @Test fun covers() {
        assertTrue(Musica.isCover("Hana ni natte - Be a flower (Orgel) [Cover]"))
        assertFalse(Musica.isCover("勇者"))
    }
    @Test fun artista() {
        assertTrue(Musica.sameArtist("YOASOBI", "yoasobi"))
        assertTrue(Musica.sameArtist("Hiroaki Tommy Tominaga", "Hiroaki \"Tommy\" Tominaga"))
        assertFalse(Musica.sameArtist("RiNG-O.Tune", "Ryokuoushoku Shakai"))
    }
}
