package fr.eriniumgroup.mcef.client;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class PaintRateMeterTest {

    private static final long SECONDE = 1_000_000_000L;

    @Test
    void soixantePeinturesReguliereesDansUneSecondeDonnentSoixante() {
        PaintRateMeter meter = new PaintRateMeter();
        for (int i = 1; i <= 60; i++) {
            meter.onPaint(i * SECONDE / 60);
        }
        assertEquals(60.0, meter.paintsPerSecond(SECONDE), 1.0);
    }

    @Test
    void sansPeintureLeTauxEstZero() {
        assertEquals(0.0, new PaintRateMeter().paintsPerSecond(5 * SECONDE), 0.0);
    }

    @Test
    void lesPeinturesDeplusDUneSecondeNeComptentPlus() {
        PaintRateMeter meter = new PaintRateMeter();
        for (int i = 0; i < 30; i++) {
            meter.onPaint(i * 1000L);
        }
        assertEquals(0.0, meter.paintsPerSecond(2 * SECONDE), 0.0);
    }

    @Test
    void leTotalNOubliePasLesPeinturesSorties() {
        PaintRateMeter meter = new PaintRateMeter();
        for (int i = 0; i < 30; i++) {
            meter.onPaint(i * 1000L);
        }
        meter.paintsPerSecond(2 * SECONDE);
        assertEquals(30L, meter.totalPaints());
    }
}
