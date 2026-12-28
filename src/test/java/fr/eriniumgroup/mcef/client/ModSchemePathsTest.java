package fr.eriniumgroup.mcef.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ModSchemePathsTest {

    @Test void queryAndFragmentAreNotPartOfAssetPath(){
        var p=ModSchemePaths.parse("mod://demo_mod/assets/main.js?v=2#part").orElseThrow();
        assertEquals("assets/main.js",p.path());assertEquals("demo_mod",p.namespace());
        assertTrue(ModSchemePaths.owns("demo_mod","mod://demo_mod/index.html?version=2"));
        for(String bad:new String[]{"mod://demo_mod/%2e%2e/x","mod://demo_mod/a//b","mod://demo_mod/a/./b","mod://demo_mod:80/x","mod://user@demo_mod/x","https://demo_mod/x","mod://demo_mod/a%2Fb"})
            assertFalse(ModSchemePaths.parse(bad).isPresent(),bad);
    }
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
