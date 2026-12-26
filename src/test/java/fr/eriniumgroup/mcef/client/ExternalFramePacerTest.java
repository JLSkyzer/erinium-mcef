package fr.eriniumgroup.mcef.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ExternalFramePacerTest {

    private static final long MS = 1_000_000L;
    private static final long SECONDE = 1_000_000_000L;

    /** Nombre d'images demandées en une seconde simulée, le jeu appelant tous les {@code pasNanos}. */
    private static int demandesEnUneSeconde(ExternalFramePacer pacer, int fps, long pasNanos, long debut) {
        int n = 0;
        for (long t = debut; t < debut + SECONDE; t += pasNanos) {
            if (pacer.tick(t, fps)) n++;
        }
        return n;
    }

    @Test
    void lePremierPassageDemandeUneImage() {
        assertTrue(new ExternalFramePacer().tick(5 * SECONDE, 120));
    }

    @Test
    void uneMillisecondeParPassageDonneCentVingtImagesParSeconde() {
        int n = demandesEnUneSeconde(new ExternalFramePacer(), 120, MS, 0);
        assertEquals(120, n, 1);
    }

    @Test
    void lesCadencesSoixanteEtTrenteSontTenues() {
        assertEquals(60, demandesEnUneSeconde(new ExternalFramePacer(), 60, MS, 0), 1);
        assertEquals(30, demandesEnUneSeconde(new ExternalFramePacer(), 30, MS, 0), 1);
    }

    @Test
    void unJeuPlusLentQueLaCadenceNeDemandeQuUneImageParPassage() {
        // Passages toutes les 20 ms (50 par seconde) pour 120 demandés : une image par passage, jamais deux.
        int n = demandesEnUneSeconde(new ExternalFramePacer(), 120, 20 * MS, 0);
        assertEquals(50, n);
    }

    @Test
    void apresUnGelDUneSecondeAucuneRafaleDeRattrapage() {
        ExternalFramePacer pacer = new ExternalFramePacer();
        assertTrue(pacer.tick(0, 120));
        long reprise = SECONDE;
        assertTrue(pacer.tick(reprise, 120));
        assertFalse(pacer.tick(reprise + MS, 120));
        assertFalse(pacer.tick(reprise + 2 * MS, 120));
    }

    @Test
    void unChangementDeCadenceEstPrisEnCompteDesLePassageSuivant() {
        ExternalFramePacer pacer = new ExternalFramePacer();
        assertEquals(120, demandesEnUneSeconde(pacer, 120, MS, 0), 1);
        assertEquals(30, demandesEnUneSeconde(pacer, 30, MS, SECONDE), 1);
    }
}
