package fr.eriniumgroup.mcef.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

class MCEFDownloaderCommitTest {

    @Test
    void unCommitAbsentEstUneErreurClaire() {
        // Avant : NullPointerException dans formatURL, qui tuait le fil de telechargement sans le declarer en echec.
        MCEFPlatform p = MCEFPlatform.getPlatform();
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> new MCEFDownloader("https://h", null, p));
        assertEquals("commit java-cef inconnu", e.getMessage());
    }

    @Test
    void unMiroirAbsentEstUneErreurClaire() {
        MCEFPlatform p = MCEFPlatform.getPlatform();
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> new MCEFDownloader(null, "abc", p));
        assertEquals("miroir de telechargement inconnu", e.getMessage());
    }

    @Test
    void leCommitEmbarqueEstCeluiDesSources() throws IOException {
        assertEquals(Files.readString(Path.of("src", "jcef", "java-cef-commit.txt")).trim(), MCEF.getJavaCefCommit());
    }
}
