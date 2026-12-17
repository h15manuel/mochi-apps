package com.mochi.player;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Lo que Airi cuenta para acompañar: curiosidades, adivinanzas y comentarios de lo que tienes elegido. Lógica pura, como
 * {@link AiriSabe}: todo cabe en dos líneas de ANCHO letras. En una plantilla, si falta un dato, esa frase no se dice: nunca
 * inventa.
 */
final class AiriCuenta {
    private AiriCuenta() { }

    /** Qué es lo elegido. */
    static final int VIENDO = 0, TERMINADA = 1, CINE = 2, ESTRENO = 3, TENDENCIA = 4;

    /** Rellena una plantilla. [datos]: {campo, valor}; un valor null o vacío = no se sabe. El título se acorta; los datos, nunca. */
    static String llena(String plantilla, String titulo, String[][] datos) {
        if (titulo == null || titulo.trim().isEmpty()) return null;
        StringBuilder b = new StringBuilder();
        for (String linea : plantilla.split("\n")) {
            for (String[] d : datos) if (linea.contains("{" + d[0] + "}")) {
                if (d[1] == null || d[1].isEmpty()) return null;
                linea = linea.replace("{" + d[0] + "}", d[1]);
            }
            int fijo = linea.replace("{titulo}", "").length();
            if (linea.contains("{titulo}")) linea = linea.replace("{titulo}", AiriSabe.corto(titulo, Math.max(6, AiriSabe.ANCHO - fijo)));
            if (linea.contains("{") || linea.length() > AiriSabe.ANCHO) return null;
            b.append(b.length() > 0 ? "\n" : "").append(linea);
        }
        return b.toString();
    }

    /** Lo que puede decir de lo elegido, solo con los datos que hay. No repite la misma cosa en tres horas. */
    static List<AiriSabe.Frase> sobre(int tipo, String clave, String titulo, String[][] datos) {
        List<AiriSabe.Frase> l = new ArrayList<>();
        if (tipo < 0 || tipo >= PLANTILLAS.length) return l;
        for (String p : PLANTILLAS[tipo]) { String t = llena(p, titulo, datos); if (t != null) l.add(new AiriSabe.Frase("so:" + clave, 5, 3 * AiriSabe.HORA, 0, t)); }
        return l;
    }

    /** «2026-12-26» o «sábado, 26 de diciembre de 2026» → «26 de diciembre»; null si no se entiende. */
    static String fecha(String f) {
        if (f == null) return null;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(\\d{1,2}) de (\\p{L}+)").matcher(f);
        if (m.find()) return Integer.parseInt(m.group(1)) + " de " + m.group(2).toLowerCase(java.util.Locale.ROOT);
        m = java.util.regex.Pattern.compile("^\\d{4}-(\\d{2})-(\\d{2})").matcher(f);
        if (!m.find()) return null;
        int mes = Integer.parseInt(m.group(1));
        return mes < 1 || mes > 12 ? null : Integer.parseInt(m.group(2)) + " de " + MESES[mes - 1];
    }
    private static final String[] MESES = { "enero", "febrero", "marzo", "abril", "mayo", "junio", "julio", "agosto", "septiembre", "octubre", "noviembre", "diciembre" };

    /** Una al azar que no sea la de la última vez. */
    static String una(String[] l, String antes, Random r) {
        String x = l[r.nextInt(l.length)];
        return x.equals(antes) && l.length > 1 ? l[(java.util.Arrays.asList(l).indexOf(x) + 1) % l.length] : x;
    }

    /** Las curiosidades como frases: cada una vuelve recién al mes. La clave sale del texto, así agregar otras no las mezcla. */
    static List<AiriSabe.Frase> curiosidades() {
        List<AiriSabe.Frase> l = new ArrayList<>();
        for (String x : CURIOSIDADES) l.add(new AiriSabe.Frase("cu:" + Integer.toHexString(x.hashCode()), 3, 30 * AiriSabe.DIA, 0, x));
        return l;
    }
    static List<AiriSabe.Frase> preguntas() {
        List<AiriSabe.Frase> l = new ArrayList<>();
        for (String[] x : ADIVINANZAS) l.add(new AiriSabe.Frase("ad:" + Integer.toHexString(x[0].hashCode()), 3, 15 * AiriSabe.DIA, 0, x[0]));
        return l;
    }
    static String respuesta(String pregunta) { for (String[] x : ADIVINANZAS) if (x[0].equals(pregunta)) return x[1]; return null; }

    // ---------------------------------------------------------------- textos

    static final String[] CURIOSIDADES = {
        // Ghibli y Toei
        "Studio Ghibli nació en 1985 en Japón.\n¿Cuál de sus películas te gusta más?",
        "«Ghibli» viene de una palabra para un\nviento cálido del desierto 🌬",
        "El Museo Ghibli está en Mitaka, Tokio,\ny abrió en 2001 🏛",
        "El Parque Ghibli abrió en 2022,\nen la región de Aichi 🌳",
        "En 1988, «Totoro» y «La tumba de las\nluciérnagas» se estrenaron juntas.",
        "«Chihiro» ganó el Oso de Oro de Berlín\nen 2002. Lo compartió con otra peli 🐻",
        "«El viaje de Chihiro» se llevó el Óscar\na la mejor película animada 🏆",
        "Miyazaki ganó otro Óscar en 2024 con\n«El niño y la garza» 🕊",
        "«Kiki, entregas a domicilio» está\nbasada en una novela de Eiko Kadono 📚",
        "«El castillo vagabundo» se basa en una\nnovela de Diana Wynne Jones 📖",
        "Joe Hisaishi compone la música de las\npelis de Miyazaki en Ghibli 🎼",
        "«Nausicaä» es de 1984: salió antes de\nque existiera Studio Ghibli 🍃",
        "El logo de Studio Ghibli es nada menos\nque Totoro 🌰",
        "Miyazaki entró a Toei en 1963,\nmucho antes de crear Ghibli ✏",
        "Takahata, cofundador de Ghibli, había\nentrado a Toei en 1959 🎬",
        "«Hakujaden», de 1958, se considera el\nprimer largo de anime a color 🐍",
        "El gato del logo de Toei se llama Pero:\nes el Gato con Botas 🐱",
        // anime y manga
        "«Heidi» (1974) la dirigió Isao Takahata\ny Miyazaki también trabajó en ella ⛰",
        "«Astro Boy» partió en la tele en 1963:\npionero del anime semanal 🤖",
        "Mushi Production, el estudio de Tezuka,\nhizo el primer «Astro Boy» 🚀",
        "«Sazae-san» se emite desde 1969: récord\nGuinness de serie animada más larga 📺",
        "«Golgo 13» tiene un récord Guinness:\nmás de 200 tomos de un solo manga 📚",
        "«Kochikame» salió 40 años seguidos en la\nShonen Jump, sin saltarse semanas 👮",
        "«One Piece» tiene un Guinness: el cómic\nde un solo autor con más copias 🏴",
        "La autora de «Sailor Moon» estudió\nfarmacia antes de ser mangaka 🌙",
        "En «Se levanta el viento», a Jiro le\npone la voz el creador de «Evangelion»",
        "Doraemon tiene cumpleaños: nace el\n3 de septiembre de 2112 🎂",
        "En 2008, Japón nombró a Doraemon su\nprimer «embajador del anime» 🔔",
        "La voz japonesa de Pikachu, Ikue Otani,\ntambién es la de Chopper ⚡",
        "Pikachu y Mitsuhiko, de «Conan», tienen\nla misma voz japonesa 🎧",
        "«Detective Conan» empezó como manga\nen 1994. ¡Cuántos casos! 🔍",
        "El anime de «Pokémon» se estrenó en\nJapón el 1 de abril de 1997 ⚡",
        "«Dragon Ball», de Toriyama, debutó en\n1984 en la Shonen Jump 🐉",
        "Toriyama se inspiró en «Viaje al Oeste»,\nun clásico chino, para crear a Goku 🐒",
        "Goku se llama así por el Rey Mono: es\nla lectura japonesa de «Wukong» 🐒",
        "«Akira» se estrenó en 1988 y ayudó a que\nel anime se conociera afuera 🏍",
        "El manga se lee de derecha a izquierda.\n¡Al revés que un cómic de acá! 📖",
        // doblaje
        "En Latinoamérica, la voz de Goku adulto\nes la de Mario Castañeda 🎙",
        "Laura Torres dio voz al Goku niño\nen el doblaje latino 🐵",
        "Humberto Vélez es la voz clásica de\nHomero Simpson en latino 🍩",
        "«Seiyū» es como se llama en japonés a\nquienes actúan con la voz 🎤",
        // cine
        "El primer largometraje animado conocido\nse hizo en Argentina, en 1917 🎞",
        "«El apóstol», ese largo de 1917, se\nperdió en un incendio. Qué pena 🔥",
        "Los Lumière hicieron su famosa función\npagada en París en 1895 🎥",
        "Los primeros Óscar se entregaron en\n1929. Ganó «Alas», de aviones ✈",
        "El Óscar a película animada empezó en\n2002, y lo ganó «Shrek» 💚",
        "«Historia de un oso» le dio a Chile su\nprimer Óscar, en 2016 🐻",
        "En 2018, «Una mujer fantástica» ganó el\nÓscar a mejor película extranjera 🇨🇱",
        "«Godzilla Minus One» le dio a Godzilla\nsu primer Óscar: efectos visuales 🦖",
        "«Los siete samuráis» (1954) inspiró el\nwestern «Los siete magníficos» ⚔",
        "En «Los siete magníficos», Kurosawa no\napareció en los créditos 🎬",
        // Japón, tradiciones y comida
        "El Shinkansen, el tren bala japonés,\ncorre desde 1964 🚄",
        "El mochi se hace con arroz glutinoso.\nEn Año Nuevo lo machacan a golpes 🍡",
        "El «kagami mochi» son pasteles de arroz\napilados para el Año Nuevo 🍊",
        "En Año Nuevo, en Japón, se regala plata\na los niños: el «otoshidama» 🧧",
        "El 5 de mayo, en Japón, flamean carpas\nde tela por el Día de los Niños 🎏",
        "En Tanabata la gente escribe deseos y\nlos cuelga en ramas de bambú 🎋",
        "En Japón muchas familias cenan pollo de\nKFC en Navidad. ¡En serio! 🍗",
        "La torta navideña japonesa clásica es\nun bizcocho con crema y frutillas 🍰",
        "El «hanami» es salir a disfrutar\nlos cerezos en flor 🌸",
    };
    static final String[][] ADIVINANZAS = {
        {"¿Qué ratón amarillo guarda electricidad\nen los cachetes?", "¡Pikachu! ⚡"},
        {"¿Qué gato azul sin orejas tiene un\nbolsillo mágico?", "Doraemon 🔔"},
        {"¿Qué pirata de sombrero de paja se\nestira como chicle?", "Luffy, de «One Piece» 🏴"},
        {"¿Qué ninja rubio quiere ser Hokage?", "Naruto 🍥"},
        {"¿Qué detective genio quedó con cuerpo\nde niño?", "Conan Edogawa 🔍"},
        {"¿Qué guerrero hace el Kamehameha?", "Goku 🐉"},
        {"¿Qué espíritu gordito del bosque conocen\nMei y Satsuki?", "Totoro 🌳"},
        {"¿Qué joven bruja reparte pedidos\nen su escoba?", "Kiki 🧹"},
        {"¿Qué niña trabaja en una casa de baños\npara espíritus?", "Chihiro ♨"},
        {"¿Qué heroína pelea en nombre de la Luna?", "Sailor Moon 🌙"},
        {"¿Qué ogro verde vive en un pantano?", "Shrek 💚"},
        {"¿Qué vaquero de juguete es de Andy?", "Woody, de «Toy Story» 🤠"},
        {"¿Qué monstruo gigante del cine japonés\nsale del mar desde 1954?", "Godzilla 🦖"},
        {"¿Cuál es la capital de Japón?", "Tokio 🗼"},
        {"¿Cuál es el monte más alto de Japón?", "El monte Fuji 🗻"},
        {"¿Qué premio de cine es una estatuilla\ndorada?", "El Óscar 🏆"},
        {"¿Qué instrumento tiene teclas blancas\ny negras?", "El piano 🎹"},
        {"¿Cuántos colores se nombran en el\narcoíris?", "Siete 🌈"},
        {"¿Qué planeta es famoso por sus anillos?", "Saturno 🪐"},
        {"¿Qué niño mago tiene una cicatriz en\nforma de rayo?", "Harry Potter ⚡"},
    };
    /** Al entrar a Explorar, Calendario y Biblioteca (en ese orden) y a En vivo. */
    static final String[][] LLEGA = {
        { "A explorar: algo nuevo nos espera 🔎", "Aquí se encuentran joyitas ✨" },
        { "Veamos qué sale esta semana 📅", "Anoto las fechas en mi cabecita 📌" },
        { "Tus tesoros, bien ordenaditos 📚", "¿Retomamos algo de tu colección? 💜" },
        { "¡En vivo! A ver qué están dando 📡", "Zapping juntos, ¿te tinca? 📺" },
    };
    static final String[] RATO = {
        "¿Te cuesta elegir? A mí también 😅",
        "Yo espero. Sin apuro, ¿eh? 😌",
        "Esa te quedó gustando, parece 👀",
        "Si la miras más, se sonroja 😳",
        "¿La ponemos o le das otra vuelta? 🤔",
        "Tómate tu tiempo, yo te acompaño 💜",
    };
    static final String[] NOCHE = {
        "¡Buenas noches! ¿Vemos algo? 🌙",
        "Noche, tele y yo. Buen plan 😌",
        "Shh… empieza la función nocturna 🤫",
        "Salieron las estrellas y yo también ✨",
        "¿Una antes de dormir? 🍿",
        "Qué rica la noche para un capítulo 🌙",
    };
    static final String[] LLAMADA = {
        "¿Me llamaste? ¡Aquí estoy! 💜",
        "¡Presente! ¿Qué necesitas? ✨",
        "A tus órdenes… bueno, casi 😌",
        "¿Sí? Justo estaba pensando en ti 😳",
        "No es que te esperara, ¿eh? 🙄",
        "¡Aparecí! ¿Te cuento algo? 🎀",
    };
    static final String[] DESPIDE = {
        "Ya, vuelvo a lo mío. ¡Disfruta! 🍿",
        "Te dejo elegir en paz. ¡Chaíto! 👋",
        "Si me necesitas, me llamas 😉",
        "Me voy calladita. ¡Que la goces! ✨",
    };
    static final String[][] PLANTILLAS = {
        {
            "«{titulo}»\nVas en el {n} de {total}. ¡Sigue así!",
            "Con «{titulo}»\nte toca el capítulo {n} ▶",
            "¿Seguimos con «{titulo}»?\nCapítulo {n}, cuando quieras 🍿",
            "«{titulo}»\nPor ver: {quedan}. ¡Tú puedes! 💪",
            "Tu marcador en «{titulo}»:\ncapítulo {n} 💜",
            "«{titulo}», nota {nota}.\nY tú vas en el {n} 👀",
        },
        {
            "«{titulo}»: ¡fin! 🎉\n{total} capítulos. ¡Qué viaje!",
            "Viste entera «{titulo}».\n¿Te gustó? 💜",
            "«{titulo}» completa ✨\n¿Buscamos otra para seguir?",
            "{total} de {total} en «{titulo}».\nMe siento un poquito orgullosa 😌",
        },
        {
            "«{titulo}»\nestá en cartelera. ¿Vamos? 🍿",
            "En cines: «{titulo}».\nNota {nota}. ¿Qué dices? 🎬",
            "«{titulo}»\nllegó a cines el {fecha} 🎟",
            "Pantalla grande: «{titulo}».\nYo pido las cabritas 🍿",
        },
        {
            "«{titulo}»\nse estrena el {fecha} 📅",
            "Anota: {fecha}\nllega «{titulo}» ✨",
            "«{titulo}»\nDías que faltan: {quedan} ⏳",
            "Se viene «{titulo}».\nYo marqué el {fecha} 📌",
        },
        {
            "«{titulo}» está en tendencia.\n¿Por qué será? 👀",
            "«{titulo}» suena harto.\nTiene nota {nota} ✨",
            "En tendencia: «{titulo}».\n¿Le damos una mirada? 🍿",
        },
    };
}
