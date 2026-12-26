package fr.eriniumgroup.mcef.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class GuiFrameRateTest {

    @Test
    void trenteSoixanteEtCentVingtSontReconnus() {
        assertEquals(GuiFrameRate.FPS_30, GuiFrameRate.parse("30"));
        assertEquals(GuiFrameRate.FPS_60, GuiFrameRate.parse("60"));
        assertEquals(GuiFrameRate.FPS_120, GuiFrameRate.parse("120"));
    }

    @Test
    void lesEspacesAutourSontIgnores() {
        assertEquals(GuiFrameRate.FPS_30, GuiFrameRate.parse(" 30 "));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"abc", "0", "-5", "45", "240", "30.5", "60fps"})
    void toutAutreContenuDonneLeDefaut(String brut) {
        assertEquals(GuiFrameRate.DEFAULT, GuiFrameRate.parse(brut));
    }

    @Test
    void leDefautEstSoixanteEtChaqueValeurDonneSaCadence() {
        assertEquals(60, GuiFrameRate.DEFAULT.fps());
        assertEquals(30, GuiFrameRate.FPS_30.fps());
        assertEquals(60, GuiFrameRate.FPS_60.fps());
        assertEquals(120, GuiFrameRate.FPS_120.fps());
    }

    @Test
    void seulLeCentVingtDemandeLePilotageExterneDesImages() {
        assertFalse(GuiFrameRate.FPS_30.needsExternalFrames());
        assertFalse(GuiFrameRate.FPS_60.needsExternalFrames());
        assertTrue(GuiFrameRate.FPS_120.needsExternalFrames());
    }

    @Test
    void sansPilotageExterneLeCentVingtRetombeASoixante() {
        assertEquals(GuiFrameRate.FPS_60, GuiFrameRate.effective(GuiFrameRate.FPS_120, false));
        assertEquals(GuiFrameRate.FPS_60, GuiFrameRate.effective(GuiFrameRate.FPS_60, false));
        assertEquals(GuiFrameRate.FPS_30, GuiFrameRate.effective(GuiFrameRate.FPS_30, false));
    }

    @Test
    void avecPilotageExterneLaCadenceDemandeeEstTenue() {
        assertEquals(GuiFrameRate.FPS_120, GuiFrameRate.effective(GuiFrameRate.FPS_120, true));
        assertEquals(GuiFrameRate.FPS_60, GuiFrameRate.effective(GuiFrameRate.FPS_60, true));
        assertEquals(GuiFrameRate.FPS_30, GuiFrameRate.effective(GuiFrameRate.FPS_30, true));
    }
}
