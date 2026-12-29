package fr.eriniumgroup.mcef.client.web;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.locale.Language;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.regex.Pattern;

/**
 * L'espace de noms d'un mod : ses pages embarquées ({@code assets/<namespace>/html/}, adresses
 * {@code mod://<namespace>/...}) et les textes que ces pages reçoivent ({@code assets/<namespace>/lang/}).
 * Chaque mod crée le sien, en général avec son identifiant de mod :
 * {@code static final ModPages PAGES = new ModPages("monmod");}
 *
 * @param namespace identifiant du mod (mêmes caractères qu'un identifiant de mod Forge)
 */
public record ModPages(String namespace) {
    private static final Pattern NAMESPACE = Pattern.compile("[a-z][a-z0-9_]{1,63}");

    public ModPages {
        if (namespace == null || !NAMESPACE.matcher(namespace).matches()) {
            throw new IllegalArgumentException("espace de noms invalide : " + namespace);
        }
    }

    /** L'adresse d'une page : {@code url("menu/index.html")} donne {@code mod://monmod/menu/index.html}. */
    public String url(String path) {
        String url="mod://" + namespace + "/" + path.replaceFirst("^/+", "");
        if(!owns(url))throw new IllegalArgumentException("Invalid local page path");return url;
    }

    /** Vrai pour une page embarquée de ce mod, et pour elle seule : le pont ne répond à aucune autre. */
    public boolean owns(String url) {
        return fr.eriniumgroup.mcef.client.ModSchemePaths.owns(namespace,url);
    }

    /** Local development only, explicit opt-in via -Dmcef.dev.resources=true. */
    public void developmentRoot(java.nio.file.Path directory)throws IOException{fr.eriniumgroup.mcef.client.DevPageResources.register(namespace,directory);}
    public void clearDevelopmentRoot(){fr.eriniumgroup.mcef.client.DevPageResources.unregister(namespace);}
    /** Reload the local namespace manually after an edit; execution is deferred to the client thread. */
    public void reloadOpenPages(){WebBridge.reloadNamespace(namespace);}

    /**
     * Les clés de traduction du mod qui commencent par ce préfixe, lues dans son {@code en_us.json} : ajouter une clé
     * suffit, il n'y a pas de liste à tenir.
     */
    public List<String> textKeys(String prefix) {
        String source = "assets/" + namespace + "/lang/en_us.json";
        // Par le chargeur de classes et non Class#getResourceAsStream : sous Forge, chaque mod est un module, et une
        // classe de la bibliothèque n'y verrait que les ressources de la bibliothèque.
        try (InputStream in = ModPages.class.getClassLoader().getResourceAsStream(source)) {
            if (in == null) {
                throw new IllegalStateException("fichier de langue absent : " + source);
            }
            try (Reader reader = new InputStreamReader(in, StandardCharsets.UTF_8)) {
                return JsonParser.parseReader(reader).getAsJsonObject().keySet().stream()
                        .filter(key -> key.startsWith(prefix)).sorted().toList();
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * Ces clés traduites dans la langue du joueur (anglais si la sienne n'est pas fournie), pour les envoyer à une page.
     * Le texte est brut : la page remplit elle-même les {@code %s}.
     */
    public JsonObject texts(String prefix) {
        JsonObject texts = new JsonObject();
        for (String key : textKeys(prefix)) {
            texts.addProperty(key, Language.getInstance().getOrDefault(key));
        }
        return texts;
    }
}
