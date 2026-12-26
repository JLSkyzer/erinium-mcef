package fr.eriniumgroup.mcef.client.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class ModPagesTest {
    private final ModPages pages = new ModPages("demo_mod");

    @Test
    void lAdresseDUnePageEstDansLEspaceDuMod() {
        assertEquals("mod://demo_mod/menu/index.html", pages.url("menu/index.html"));
        assertEquals("mod://demo_mod/menu/index.html", pages.url("/menu/index.html"));
    }

    @Test
    void seulesLesPagesDuModPeuventParlerAuJeu() {
        assertTrue(pages.owns("mod://demo_mod/menu/index.html"));
        assertFalse(pages.owns("https://exemple.org/"));
        assertFalse(pages.owns("mod://autre_mod/menu/index.html"));
        assertFalse(pages.owns("mod://demo_mod.exemple.org/x"));
        assertFalse(pages.owns("https://exemple.org/mod://demo_mod/x"));
        assertFalse(pages.owns("mod://demo_mod"));
        assertFalse(pages.owns("mod://demo_mod/../autre_mod/html/x.html"));
        assertFalse(pages.owns(""));
        assertFalse(pages.owns(null));
    }

    @Test
    void unEspaceDeNomsInvalideEstRefuse() {
        for (String mauvais : new String[] {null, "", "a", "Demo", "demo/x", "demo.mod", "../x"}) {
            assertThrows(IllegalArgumentException.class, () -> new ModPages(mauvais), String.valueOf(mauvais));
        }
    }

    @Test
    void lesClesViennentDuFichierAnglaisDuMod() {
        assertEquals(List.of("demo.page.a", "demo.page.b"), pages.textKeys("demo.page."));
        assertThrows(IllegalStateException.class, () -> new ModPages("sans_langue").textKeys("x"));
    }
}
