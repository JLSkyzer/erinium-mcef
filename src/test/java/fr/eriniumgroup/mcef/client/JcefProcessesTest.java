package fr.eriniumgroup.mcef.client;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * Le PC est partagé par plusieurs sessions qui lancent Minecraft : à la fermeture, on ne doit
 * achever que les processus jcef_helper de CE jeu, jamais ceux d'un autre projet.
 */
class JcefProcessesTest {

    @Test
    void reconnaitLeProcessusAideDeChromiumSousWindows() {
        assertTrue(JcefProcesses.isJcefHelper("C:\\Users\\x\\mods\\mcef-libraries\\windows_amd64\\jcef_helper.exe"));
    }

    @Test
    void ignoreLesAutresProcessus() {
        assertFalse(JcefProcesses.isJcefHelper("C:\\Program Files\\Java\\bin\\java.exe"));
        assertFalse(JcefProcesses.isJcefHelper(null));
        assertFalse(JcefProcesses.isJcefHelper(""));
    }

    @Test
    void nAchevePasUnProcessusDontLeNomContientSeulementLeMot() {
        assertFalse(JcefProcesses.isJcefHelper("C:\\outils\\mon_jcef_helper_backup.exe.bak"));
    }
}
