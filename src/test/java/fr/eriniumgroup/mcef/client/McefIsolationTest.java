package fr.eriniumgroup.mcef.client;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * Garde d'isolation : MCEF et java-cef (org.cef) ne se chargent que du côté client.
 * Une référence depuis le code commun ferait planter le serveur dédié.
 */
class McefIsolationTest {

    private static final Path SOURCES = Path.of("src", "main", "java");

    @Test
    void lesSourcesMcefSontSousLePaquetClient() {
        assertTrue(Files.isRegularFile(SOURCES.resolve("fr/eriniumgroup/mcef/client/MCEF.java")),
                "MCEF.java doit se trouver sous client/");
    }

    @Test
    void aucuneReferenceAMcefHorsDuCodeClient() throws IOException {
        List<String> fautifs;
        try (Stream<Path> fichiers = Files.walk(SOURCES)) {
            fautifs = fichiers
                    .filter(p -> p.toString().endsWith(".java"))
                    .filter(p -> !estCoteClient(p))
                    .filter(McefIsolationTest::referenceLeClient)
                    .map(Path::toString)
                    .collect(Collectors.toList());
        }
        assertTrue(fautifs.isEmpty(), "Références à MCEF/org.cef hors du code client : " + fautifs);
    }

    /** Un serveur dédié applique les mixins des listes « mixins » et « server » : elles doivent rester vides. */
    @Test
    void aucunMixinNeSAppliqueAuServeur() throws IOException {
        JsonObject config = JsonParser.parseString(Files.readString(
                Path.of("src", "main", "resources", "erinium_mcef.mixins.json"))).getAsJsonObject();
        assertTrue(!config.has("mixins") || config.getAsJsonArray("mixins").isEmpty());
        assertTrue(!config.has("server") || config.getAsJsonArray("server").isEmpty());
        assertTrue(!config.getAsJsonArray("client").isEmpty());
    }

    private static boolean estCoteClient(Path p) {
        String chemin = p.toString().replace('\\', '/');
        return chemin.contains("/mcef/client/") || chemin.contains("/mcef/mixin/client/");
    }

    private static boolean referenceLeClient(Path p) {
        try {
            String texte = Files.readString(p);
            return texte.contains("import org.cef") || texte.contains("import fr.eriniumgroup.mcef.client")
                    || texte.contains("import net.minecraft.client");
        } catch (IOException e) {
            throw new IllegalStateException(p.toString(), e);
        }
    }
}
