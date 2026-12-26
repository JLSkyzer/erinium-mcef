package fr.eriniumgroup.mcef.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ModSchemePathsTest {

    /** Un ClassLoader n'accepte pas de nom de ressource commencant par « / » (il renvoie null). */
    @Test
    void laRessourceSeCherchePasSansBarreInitiale() {
        assertEquals("assets/demo_mod/html/dev/raf.html", ModSchemePaths.resourcePath("demo_mod", "dev/raf.html"));
    }

    @Test
    void lesNomsSontMisEnMinuscules() {
        assertEquals("assets/demo_mod/html/dev/raf.html", ModSchemePaths.resourcePath("Demo_Mod", "Dev/RAF.html"));
    }

    @Test
    void unCheminNeRemontePasLArborescence() {
        assertTrue(ModSchemePaths.isSafe("demo_mod", "menu/index.html"));
        assertFalse(ModSchemePaths.isSafe("demo_mod", "../../autre/html/index.html"));
        assertFalse(ModSchemePaths.isSafe("..", "index.html"));
    }
}
