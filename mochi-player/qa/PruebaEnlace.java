package com.mochi.player;

/** Pruebas de Enlace sin Android: javac -d /tmp/x src/com/mochi/player/Enlace.java qa/PruebaEnlace.java && java -cp /tmp/x com.mochi.player.PruebaEnlace [red] */
final class PruebaEnlace {
    static int mal, van;
    static void es(String que, Object quiero, Object sale) {
        van++;
        if (!String.valueOf(quiero).equals(String.valueOf(sale))) { mal++; System.out.println("MAL " + que + "\n   quería " + quiero + "\n   salió  " + sale); }
    }
    static void video(String u, Enlace.Red r, String id) { Enlace e = Enlace.de(u); es(u, r + " " + id, e == null ? null : e.red + " " + e.id); if (e != null && !e.falta()) es("reproductor de " + u, true, e.reproductor.startsWith("https://") && e.reproductor.contains(id)); }
    static void corto(String u, Enlace.Red r) { Enlace e = Enlace.de(u); es(u, r + " corto", e == null ? null : e.red + (e.falta() ? " corto" : " " + e.id)); }
    static void no(String u) { Enlace e = Enlace.de(u); es(u, null, e == null ? null : e.red + " " + e.pagina); }

    public static void main(String[] a) throws Exception {
        Enlace.Red F = Enlace.Red.FACEBOOK, T = Enlace.Red.TIKTOK, I = Enlace.Red.INSTAGRAM;
        corto("https://www.facebook.com/share/v/1EHo9MC5Fk/", F); corto("https://facebook.com/share/r/1EHo9MC5Fk", F); corto("https://m.facebook.com/share/1EHo9MC5Fk/?mibextid=x", F);
        corto("https://fb.watch/abCD_12-x/", F); corto("http://fb.watch/abCD_12-x/", F);
        video("https://www.facebook.com/reel/1728925295455964/?rdid=x&share_url=https%3A%2F%2Fwww.facebook.com", F, "1728925295455964");
        video("https://web.facebook.com/watch/?v=10153231379946729&x=1", F, "10153231379946729"); video("https://www.facebook.com/watch/live/?ref=a&v=10153231379946729", F, "10153231379946729");
        video("https://www.facebook.com/facebook/videos/10153231379946729/", F, "10153231379946729"); video("https://www.facebook.com/facebook/videos/un-titulo/10153231379946729", F, "10153231379946729");
        video("https://www.facebook.com/plugins/video.php?href=https%3A%2F%2Fwww.facebook.com%2Freel%2F1728925295455964&show_text=false", F, "1728925295455964");
        no("https://www.facebook.com/"); no("https://www.facebook.com/zuck"); no("https://www.facebook.com/plugins/video.php?href=https%3A%2F%2Fevil.com%2Freel%2F1728925295455964");
        es("mismo video, misma página", Enlace.de("https://m.facebook.com/reel/1728925295455964?a=1").pagina, Enlace.de("https://www.facebook.com/reel/1728925295455964/").pagina);

        video("https://www.tiktok.com/@scout2015/video/6718335390845095173?is_from_webapp=1", T, "6718335390845095173"); video("https://m.tiktok.com/v/6718335390845095173.html", T, "6718335390845095173");
        video("https://www.tiktok.com/player/v1/6718335390845095173", T, "6718335390845095173"); video("https://www.tiktok.com/@/video/6718335390845095173", T, "6718335390845095173");
        corto("https://vm.tiktok.com/ZMabc123/", T); corto("https://vt.tiktok.com/ZSabc123", T); corto("https://www.tiktok.com/t/ZTabc123/", T); no("https://www.tiktok.com/@scout2015"); no("https://www.tiktok.com/");

        video("https://www.instagram.com/reel/C0Zq0YgO1rL/?igsh=abc==", I, "C0Zq0YgO1rL"); video("https://instagr.am/p/C0Zq0YgO1rL/", I, "C0Zq0YgO1rL"); video("https://www.instagram.com/reels/C0Zq0YgO1rL/", I, "C0Zq0YgO1rL");
        video("https://www.instagram.com/alguien.x/reel/C0Zq0YgO1rL/", I, "C0Zq0YgO1rL"); video("https://www.instagram.com/tv/C0Zq0YgO1rL/", I, "C0Zq0YgO1rL"); corto("https://www.instagram.com/share/reel/BAdqkFRDvM", I);
        no("https://www.instagram.com/alguien/"); no("https://www.instagram.com/stories/alguien/123456789/");

        video("https://x.com/SpaceX/status/1732824684683784516?s=20", Enlace.Red.X, "1732824684683784516"); video("https://mobile.twitter.com/i/web/status/1732824684683784516", Enlace.Red.X, "1732824684683784516");
        no("https://vimeo.com/76979871"); no("https://player.vimeo.com/video/76979871");   // su reproductor no partía: va al navegador de Mochi
        no("https://www.dailymotion.com/video/x8jnovx"); video("https://streamable.com/moo", Enlace.Red.STREAMABLE, "moo"); no("https://streamable.com/login");

        // salidas de la red: ni se reconocen ni se siguen
        for (String u : new String[] { "https://l.facebook.com/l.php?u=https%3A%2F%2Fwww.facebook.com%2Freel%2F1728925295455964", "https://lm.facebook.com/l.php?u=x", "https://www.facebook.com/l.php?u=x", "https://l.instagram.com/?u=x", "https://l.facebook.com/reel/1728925295455964" }) { no(u); es("salida " + u, true, Enlace.salida(u)); es("no se sigue", null, Enlace.seguir(F, u)); }
        es("no es salida", false, Enlace.salida("https://www.facebook.com/reel/1728925295455964"));

        es("otra página", "https://www.facebook.com/watch/?v=1728925295455964", Enlace.de("https://www.facebook.com/reel/1728925295455964").otraPagina());
        es("nombre de TikTok", "@scout2015 · TikTok", Enlace.de("https://www.tiktok.com/@scout2015/video/6718335390845095173").titulo()); es("sin nombre", "Video de TikTok", Enlace.de("https://m.tiktok.com/v/6718335390845095173.html").titulo());

        // sitios que se hacen pasar por otros
        no("https://evilfacebook.com/reel/1728925295455964"); no("https://facebook.com.evil.com/reel/1728925295455964"); no("https://facebook.com@evil.com/reel/1728925295455964"); no("https://evil.com/facebook.com/reel/1728925295455964");
        no("https://user:x@facebook.com/reel/1728925295455964"); no("https://facebook.com:8080/reel/1728925295455964"); no("https://evil.com\\@facebook.com/reel/1728925295455964"); no("ftp://facebook.com/reel/1728925295455964"); no("javascript:https://facebook.com/reel/1728925295455964");
        no("https://mifb.watch/abcdefg/"); no("https://notx.com/a/status/1732824684683784516"); no(null); no("");
        es("no sale de la red", null, Enlace.seguir(F, "https://evil.com/reel/1728925295455964")); es("un salto a otra red tampoco", null, Enlace.seguir(T, "https://www.facebook.com/reel/1728925295455964"));
        es("sesión: se sabe qué video era", "1728925295455964", Enlace.seguir(F, "https://www.facebook.com/login/?next=https%3A%2F%2Fwww.facebook.com%2Freel%2F1728925295455964%2F").id);
        es("sesión con destino ajeno", null, Enlace.seguir(F, "https://www.facebook.com/login/?next=https%3A%2F%2Fevil.com%2Freel%2F1728925295455964%2F")); es("portada", null, Enlace.seguir(F, "https://www.facebook.com/watch/"));

        // lo que viene pegado
        String S = "https://www.facebook.com/share/v/1CeLBhASWk/";
        es("tres pegados", S, Enlace.primero(S + "https://www.facebook.com/share/v/1Ebjo3c6n3/https://www.facebook.com/share/v/1AvrJxqDmj/ Mira, ahora te explico"));
        es("tres pegados como dato", S, Enlace.limpiar(S + "https://www.facebook.com/share/v/1Ebjo3c6n3/")); es("texto antes", S, Enlace.limpiar("Mira esto: " + S + " jaja")); es("texto pegado con salto", S, Enlace.limpiar(S + "\nMira"));
        es("punto final", "https://vm.tiktok.com/ZMabc123/", Enlace.primero("(míralo en https://vm.tiktok.com/ZMabc123/).")); es("comillas", "https://a.cl/v.mp4", Enlace.primero("«https://a.cl/v.mp4»"));
        es("sin enlace", null, Enlace.primero("hola")); es("paréntesis propios", "https://a.cl/v_(1)", Enlace.primero("https://a.cl/v_(1)"));
        for (String u : new String[] { "https://proxy.cl/https://b.cl/a.m3u8", "https://a.cl/x?url=https://b.cl/a.m3u8", "https://a.cl/Mi video.mp4", "https://a.cl/a.m3u8|User-Agent=Uno (dos) https://x", "rtsp://a.cl/1", "udp://@239.0.0.1:1234", "www.a.cl/v.mp4", "ftp://a.cl/Mi video.mkv" }) es("no se toca", u, Enlace.limpiar(u));
        for (String u : new String[] { "https://a.cl/get?http://b.cl/x.m3u8", "https://a.cl/timeshift/https://a.cl/x", "https://a.cl/p?x=1,http://b.cl" }) es("enlace adentro", u, Enlace.limpiar(u));
        es("dos directos pegados", "https://a.cl/a.m3u8", Enlace.limpiar("https://a.cl/a.m3u8https://b.cl/b.m3u8"));

        if (a.length > 0) for (String c : new String[] { "1EHo9MC5Fk", "1CeLBhASWk", "1Ebjo3c6n3", "1AvrJxqDmj" }) { Enlace e = Enlace.resolver(Enlace.de("https://www.facebook.com/share/v/" + c + "/")); System.out.println(c + " → " + (e == null ? null : e.pagina) + "   [" + Enlace.rastro + "]"); es(c, false, e == null || e.falta()); }
        System.out.println(van - mal + " de " + van + " bien");
        if (mal > 0) System.exit(1);
    }
}
