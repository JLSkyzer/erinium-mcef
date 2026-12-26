package fr.eriniumgroup.mcef.client.web;

import fr.eriniumgroup.mcef.client.MCEF;
import fr.eriniumgroup.mcef.client.MCEFBrowser;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.cef.browser.CefBrowser;
import org.cef.browser.CefFrame;
import org.cef.browser.CefMessageRouter;
import org.cef.callback.CefQueryCallback;
import org.cef.handler.CefMessageRouterHandlerAdapter;

/**
 * Le chemin d'une page vers le jeu : {@code window.cefQuery({request: "..."})}. La réponse est immédiate et vide ;
 * ce que le jeu a à dire à la page passe par {@link WebScreen#push}.
 *
 * <p>Chaque navigateur ouvert ici appartient à un mod : ses demandes ne vont qu'au gestionnaire de ce mod, et seulement
 * tant que la page affichée est une page {@code mod://} de ce mod. {@link WebScreen} s'en sert ; un mod qui dessine
 * lui-même une page (superposition en jeu, bloc écran) peut l'utiliser directement.
 */
public final class WebBridge {
    private static final Logger LOG = LogManager.getLogger("erinium-mcef");
    private static final Map<CefBrowser, Page> PAGES = new ConcurrentHashMap<>();
    private static CefMessageRouter router;

    private record Page(ModPages mod, Consumer<String> listener) {
    }

    private WebBridge() {
    }

    /**
     * Ouvre un navigateur sur une page du mod et branche son gestionnaire de demandes, appelé sur le fil du client.
     * À appeler sur ce fil, quand {@link MCEF#isInitialized()} est vrai ; à refermer par {@link #close}.
     */
    public static MCEFBrowser open(ModPages mod, String path, boolean transparent, Consumer<String> listener) {
        // Avant la création du navigateur : java-cef ne transmet que les routeurs déjà connus du client à ce moment-là.
        install();
        MCEFBrowser browser = MCEF.createBrowser(mod.url(path), transparent);
        PAGES.put(browser, new Page(mod, listener));
        return browser;
    }

    public static void close(MCEFBrowser browser) {
        PAGES.remove(browser);
        browser.close();
    }

    private static void install() {
        if (router == null) {
            router = CefMessageRouter.create(new Handler());
            MCEF.getClient().getHandle().addMessageRouter(router);
        }
    }

    private static final class Handler extends CefMessageRouterHandlerAdapter {
        @Override
        public boolean onQuery(CefBrowser browser, CefFrame frame, long queryId, String request, boolean persistent,
                               CefQueryCallback callback) {
            Page page = PAGES.get(browser);
            if (page == null) {
                // Un navigateur que la bibliothèque n'a pas ouvert : à son propriétaire de répondre.
                return false;
            }
            if (frame == null || !page.mod().owns(frame.getURL())) {
                LOG.warn("Demande refusée : elle ne vient pas d'une page de {}", page.mod().namespace());
                callback.failure(403, "page refused");
                return true;
            }
            // tell et non execute : execute joue la tâche sur place quand on est déjà sur le fil du client, donc
            // dans ce rappel de CEF. Une page qui se ferme elle-même fermerait alors son navigateur à l'intérieur de
            // son propre rappel, ce qui arrête la JVM.
            Minecraft.getInstance().tell(() -> {
                Page current = PAGES.get(browser);
                if (current != null) {
                    current.listener().accept(request);
                }
            });
            callback.success("");
            return true;
        }
    }
}
