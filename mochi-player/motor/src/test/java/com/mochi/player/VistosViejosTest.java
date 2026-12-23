package com.mochi.player;

import static org.junit.Assert.*;
import org.junit.Test;
import java.util.Arrays;
import java.util.Map;
import java.util.List;

/** Los vistos de Mochi Player 5.x se leen completos; lo que no se entiende se salta sin perder lo demás. */
public class VistosViejosTest {
    @Test public void leeTodo() throws Exception {
        Map<String, List<String>> m = VistosViejos.leer("{\"frieren\":[\"1\",\"2\",\"12.5\"],\"af:one-piece\":[\"1000\"]}");
        assertEquals(Arrays.asList("1", "2", "12.5"), m.get("frieren"));
        assertEquals(Arrays.asList("1000"), m.get("af:one-piece"));
        assertEquals(2, m.size());
    }

    @Test public void saltaLoRaro() throws Exception {
        Map<String, List<String>> m = VistosViejos.leer("{\"a\":[],\"b\":\"no\",\"c\":[\"\",\"3\"],\"\":[\"1\"]}");
        assertEquals(1, m.size());
        assertEquals(Arrays.asList("3"), m.get("c"));
    }

    @Test public void vacio() throws Exception {
        assertTrue(VistosViejos.leer(null).isEmpty());
        assertTrue(VistosViejos.leer("").isEmpty());
        assertTrue(VistosViejos.leer("{}").isEmpty());
    }
}
