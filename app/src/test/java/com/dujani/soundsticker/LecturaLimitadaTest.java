package com.dujani.soundsticker;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

public class LecturaLimitadaTest {

    @Test
    public void respetaElTope() throws IOException {
        byte[] datos = "0123456789".getBytes(StandardCharsets.UTF_8);
        assertEquals(4, LecturaLimitada.leerHasta(
                new ByteArrayInputStream(datos), 4).length);
        assertEquals(10, LecturaLimitada.leerHasta(
                new ByteArrayInputStream(datos), 100).length);
        assertEquals(0, LecturaLimitada.leerHasta(
                new ByteArrayInputStream(datos), 0).length);
    }
}
