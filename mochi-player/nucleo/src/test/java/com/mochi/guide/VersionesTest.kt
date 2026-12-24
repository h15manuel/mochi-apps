package com.mochi.guide

import com.mochi.guide.domain.Versiones
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VersionesTest {
    private fun r(tag: String, url: String = Versiones.DESDE + "$tag/MochiPlay.apk", sha: String = "sha256:" + "ab".repeat(32), draft: Boolean = false) =
        """{"tag_name":"$tag","draft":$draft,"body":"Commit abc\n- Sincroniza tus aparatos\n- Otra cosa","assets":[{"browser_download_url":"$url","size":1000,"digest":"$sha"}]}"""
    private fun json(vararg x: String) = x.joinToString(",", "[", "]")

    @Test fun gananElNumeroMasAltoYSoloMochiPlay() {
        val v = Versiones.elegir(json(r("mochi-player-6.0-b190"), r("mochi-player-6.0-b201"), r("mochi-tv-3.0-b900"), r("mochi-player-6.0-b185")), 183, false)!!
        assertEquals(201, v.numero); assertEquals("6.0", v.nombre); assertEquals("- Sincroniza tus aparatos\n- Otra cosa", v.novedades)
    }

    @Test fun lasDePruebaSoloSiLasPediste() {
        val j = json(r("prueba-mochi-player-6.0-b210"), r("mochi-player-6.0-b200"))
        assertEquals(200, Versiones.elegir(j, 183, false)!!.numero); assertEquals(210, Versiones.elegir(j, 183, true)!!.numero)
    }

    @Test fun nuncaUnaMasViejaNiLaMisma() { assertNull(Versiones.elegir(json(r("mochi-player-6.0-b183"), r("mochi-player-5.7-b100")), 183, true)) }

    @Test fun soloDelRepositorioYConSuHuella() {
        assertNull(Versiones.elegir(json(r("mochi-player-6.0-b300", url = "https://otro.cl/a.apk")), 1, true))
        assertNull(Versiones.elegir(json(r("mochi-player-6.0-b300", sha = "")), 1, true))
        assertNull(Versiones.elegir(json(r("mochi-player-6.0-b300", draft = true)), 1, true))
    }
}
