package com.mochi.twitch

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class EnlacesTest {
    private fun va(texto: String, f: Familia, sitio: String, app: String = f.app) {
        val e = Enlaces.leer(texto)
        assertNotNull(texto, e)
        assertEquals(texto, f, e!!.familia); assertEquals(texto, sitio, e.sitio); assertEquals(texto, app, e.app)
        // la Hija lo lee con java.net.URI: tiene que aceptarlo y ver el mismo sitio
        assertEquals(texto, sitio.substringBefore(':'), java.net.URI(e.url).host.removePrefix("www."))
    }

    private fun url(esperada: String, texto: String) = assertEquals(texto, esperada, Enlaces.leer(texto)?.url)

    @Test fun variosPegadosSinEspacio() {
        url("https://www.facebook.com/share/v/1CeLBhASWk/", "https://www.facebook.com/share/v/1CeLBhASWk/https://www.facebook.com/share/v/1Ebjo3c6n3/https://www.facebook.com/share/v/1AvrJxqDmj/")
        url("https://youtu.be/abc", "https://youtu.be/abcHTTP://vm.tiktok.com/x")
        url("https://sitio.com/ver?url=https://cdn.com/a.m3u8", "https://sitio.com/ver?url=https://cdn.com/a.m3u8")
        url("https://sitio.com/ver?url=https://cdn.com/a.m3u8", "https://sitio.com/ver?url=https://cdn.com/a.m3u8https://youtu.be/b")
    }

    @Test fun textoAlrededor() {
        url("https://youtu.be/dQw4w9WgXcQ?si=a_b-", "Mira esto: https://youtu.be/dQw4w9WgXcQ?si=a_b-. ¿Ya?")
        url("https://vm.tiktok.com/ZMabc/", "(https://vm.tiktok.com/ZMabc/)")
        url("https://es.wikipedia.org/wiki/Frieren_(anime)", "https://es.wikipedia.org/wiki/Frieren_(anime)")
        url("https://x.com/a/status/1", "*https://x.com/a/status/1*, «https://otro.com»")
        url("https://x.com/a", "<https://x.com/a>")
        url("https://youtu.be/a", "uno\nhttps://youtu.be/a\nhttps://youtu.be/b")
    }

    @Test fun familias() {
        va("https://www.youtube.com/watch?v=dQw4w9WgXcQ", Familia.YOUTUBE, "youtube.com")
        va("https://m.youtube.com/shorts/abc", Familia.YOUTUBE, "m.youtube.com")
        va("https://youtu.be/abc", Familia.YOUTUBE, "youtu.be")
        va("https://music.youtube.com/watch?v=abc", Familia.YT_MUSIC, "music.youtube.com")
        va("https://www.twitch.tv/ibai", Familia.TWITCH, "twitch.tv")
        va("https://kick.com/westcol?ref=1", Familia.KICK, "kick.com")
        va("https://kick.com/westcol/videos/9f", Familia.KICK, "kick.com", MOCHI_PLAYER)
        va("https://pluto.tv/latam/live-tv/5f0c8e2b1a2b3c0007a1b2c3", Familia.PLUTO, "pluto.tv")
        va("https://t.me/canal/123", Familia.TELEGRAM, "t.me")
        va("https://www.facebook.com/share/v/1EHo9MC5Fk/", Familia.FACEBOOK, "facebook.com")
        va("https://fb.watch/abc/", Familia.FACEBOOK, "fb.watch")
        va("https://vt.tiktok.com/ZS/", Familia.TIKTOK, "vt.tiktok.com")
        va("https://www.instagram.com/reel/abc/?igsh=x==", Familia.INSTAGRAM, "instagram.com")
        va("https://twitter.com/a/status/1", Familia.X, "twitter.com")
        va("https://vimeo.com/1", Familia.VIMEO, "vimeo.com")
        va("https://dai.ly/x1", Familia.DAILYMOTION, "dai.ly")
        va("http://190.1.2.3:8080/vivo/canal.M3U8?token=a|b", Familia.DIRECTO, "190.1.2.3:8080")
        va("https://cdn.sitio.com/a/manifest.mpd", Familia.DIRECTO, "cdn.sitio.com")
        va("https://video.fbcdn.net/v/a.mp4?x=1", Familia.DIRECTO, "video.fbcdn.net")
        va("https://sitio.com/?v=a.mp4", Familia.WEB, "sitio.com")
        va("HTTPS://WWW.Facebook.COM:443/reel/1", Familia.FACEBOOK, "facebook.com")
    }

    @Test fun nombres() {
        assertEquals("Video de Facebook", Enlaces.leer("https://fb.watch/a")!!.que)
        assertEquals("Canal de Pluto TV", Enlaces.leer("https://pluto.tv/live-tv/tvn")!!.que)
        assertEquals("Video directo", Enlaces.leer("https://a.com/b.m3u8")!!.que)
        assertEquals("Lista de YouTube", Enlaces.leer("https://youtube.com/playlist?list=a")!!.que)
    }

    @Test fun twitchSoloCanales() {
        for (u in listOf("https://www.twitch.tv/ibai", "https://m.twitch.tv/ibai?sr=a", "https://twitch.tv/ibai/about", "https://twitch.tv/videosdeana"))
            assertEquals(u, "Canal de Twitch", Enlaces.leer(u)!!.que)
        for (u in listOf("https://www.twitch.tv/videos/123", "https://clips.twitch.tv/Abc-xyz", "https://www.twitch.tv/ibai/clip/Abc", "https://twitch.tv/directory/game/x",
            "https://twitch.tv/", "https://twitch.tv")) assertEquals(u, TWITCH_SIN_CANAL, Enlaces.leer(u)!!.que)
    }

    /** Otra app puede mandar un texto enorme: se descarta al tiro, sin congelar la pantalla. */
    @Test(timeout = 3000) fun textoEnorme() {
        assertNull(Enlaces.leer("http://a.com" + ")".repeat(200_000)))
        assertNull(Enlaces.leer("http://a.com/" + ".".repeat(200_000)))
    }

    /** Sitios que se hacen pasar por otros: se ven como lo que son. */
    @Test fun tramposos() {
        va("https://evilfacebook.com/share/v/1", Familia.WEB, "evilfacebook.com")
        va("https://facebook.com.evil.com/share/v/1", Familia.WEB, "facebook.com.evil.com")
        va("https://evil.com/https/youtube.com/watch", Familia.WEB, "evil.com")
        va("https://evil.com?youtube.com", Familia.WEB, "evil.com")
        va("https://evil.com#@youtube.com/watch", Familia.WEB, "evil.com")
        va("https://foo.t.me/canal/1", Familia.WEB, "foo.t.me")
        va("https://l.facebook.com/l.php?u=https%3A%2F%2Fevil.com", Familia.WEB, "l.facebook.com")
        va("https://facebook.com\\@evil.com/x", Familia.FACEBOOK, "facebook.com")   // corta en la barra: queda facebook.com a secas
        va("https://fаcebook.com/x", Familia.WEB, "xn--fcebook-2fg.com")   // la «а» es cirílica
        assertNull(Enlaces.leer("https://facebook.com@evil.com/x"))
        assertNull(Enlaces.leer("https://youtube.com:80@evil.com/x"))
        url("https://a.com/", "https://a.com/\u202Emoc.koobecaf")
    }

    @Test fun nadaQueAbrir() {
        for (t in listOf(null, "", "hola", "youtube.com/watch", "https://", "https://https://a.com", "http:///x", "https://localhost/x", "https://[::1]/x",
            "https://a.com:99999/", "ftp://a.com/x", "file:///sdcard/x", "intent://a.com#Intent;end", "https://a b.com", "https://-a.com/", "https://a%2ecom/",
            "https://a.com/" + "x".repeat(5000))) assertNull("$t", Enlaces.leer(t))
    }
}
