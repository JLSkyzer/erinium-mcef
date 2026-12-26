package fr.eriniumgroup.mcef;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** Les textes visibles sont des clés, présentes en français comme en anglais. */
class LangFilesTest {
    private static final Pattern KEY = Pattern.compile("\"(erinium_mcef\\.[a-z_.]+)\"");

    private static Set<String> keys(String language) throws IOException {
        return new TreeSet<>(JsonParser.parseString(Files.readString(
                Path.of("src/main/resources/assets/erinium_mcef/lang", language + ".json"))).getAsJsonObject().keySet());
    }

    @Test
    void lesDeuxLanguesOntLesMemesCles() throws IOException {
        assertEquals(keys("en_us"), keys("fr_fr"));
    }

    @Test
    void chaqueCleDuCodeExiste() throws IOException {
        Set<String> used = new TreeSet<>();
        try (Stream<Path> files = Files.walk(Path.of("src/main/java"))) {
            for (Path file : files.filter(p -> p.toString().endsWith(".java")).toList()) {
                Matcher matcher = KEY.matcher(Files.readString(file));
                while (matcher.find()) {
                    used.add(matcher.group(1));
                }
            }
        }
        assertTrue(used.size() >= 6, "clés trouvées dans le code : " + used);
        assertTrue(keys("en_us").containsAll(used), "clés absentes des fichiers de langue : " + used);
    }
}
