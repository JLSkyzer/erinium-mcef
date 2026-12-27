package fr.eriniumgroup.mcef.client.web;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import fr.eriniumgroup.mcef.client.MCEF;
import fr.eriniumgroup.mcef.client.MCEFBrowser;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.network.chat.Component;
import org.joml.Matrix4f;
import org.lwjgl.glfw.GLFW;

/**
 * Une page embarquée d'un mod affichée plein écran : souris, molette et clavier transmis ; Échap ferme, sauf page non
 * fermable. La page parle au jeu par {@code window.cefQuery} (voir {@link WebBridge}) ; le jeu lui parle par
 * {@link #push}, que la page reçoit dans {@code window.erinium.recevoir(message)}.
 */
public class WebScreen extends Screen {
    /** Ce que l'écran remonte à celui qui l'a ouvert. */
    public interface Listener {
        void onRequest(String request);

        default void onClosed() {
        }
    }

    private final ModPages mod;
    private final String path;
    private final Listener listener;
    private MCEFBrowser browser;

    /**
     * @param mod l'espace de noms du mod propriétaire de la page
     * @param path le chemin de la page sous {@code assets/<namespace>/html/}, en minuscules
     */
    public WebScreen(ModPages mod, Component title, String path, Listener listener) {
        super(title);
        this.mod = mod;
        this.path = path;
        this.listener = listener;
    }

    /** Le navigateur de l'écran, ou {@code null} tant que Chromium n'est pas prêt et après la fermeture. */
    public MCEFBrowser browser() {
        return browser;
    }

    /** Faux pour une page qu'on ne quitte pas à volonté (la connexion) : Échap n'y fait rien. */
    protected boolean closable() {
        return true;
    }

    /** Échap sur une page qu'on ne ferme pas, alors que le navigateur n'existe pas (et que la page n'a donc aucun bouton). */
    protected void escapeWithoutBrowser() {
    }

    /**
     * La seconde ligne affichée tant que la page n'a pas de navigateur. À surcharger quand le mod veut dire ce que fait
     * Échap sur cette page (voir {@link #escapeWithoutBrowser}).
     */
    protected Component unavailableHint() {
        return Component.translatable(closable() ? "erinium_mcef.screen.close" : "erinium_mcef.screen.wait");
    }

    /** Vrai pour une page à fond transparent, par-dessus ce que {@link #renderUnder} dessine. */
    protected boolean transparent() {
        return false;
    }

    /** Ce que le jeu dessine sous la page. */
    protected void renderUnder(GuiGraphics graphics, float partialTick) {
        renderBackground(graphics);
    }

    /** Faux tant que les natifs de Chromium ne sont pas installés et démarrés. */
    protected boolean pagesReady() {
        return MCEF.isInitialized();
    }

    /**
     * Appelle {@code window.erinium.recevoir(...)} dans la page ; sans effet tant qu'elle n'est pas chargée, et si le
     * navigateur a quitté les pages du mod : les données du jeu ne vont pas à une page étrangère.
     */
    public void push(String json) {
        if (browser != null && mod.owns(browser.getURL())) {
            browser.executeJavaScript("window.erinium&&window.erinium.recevoir(" + json + ")", browser.getURL(), 0);
        }
    }

    @Override
    protected void init() {
        openPage();
    }

    @Override
    public void tick() {
        // Les natifs peuvent finir de s'installer pendant que le message est affiché.
        if (browser == null) {
            openPage();
        }
    }

    private void openPage() {
        if (browser == null) {
            if (!pagesReady()) {
                return;
            }
            browser = WebBridge.open(mod, path, transparent(), listener::onRequest);
            browser.setFocus(true);
        }
        int w = minecraft.getWindow().getWidth();
        int h = minecraft.getWindow().getHeight();
        if (w > 0 && h > 0) {
            browser.resize(w, h);
        }
    }

    @Override
    public void removed() {
        if (browser != null) {
            WebBridge.close(browser);
            browser = null;
        }
        listener.onClosed();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderUnder(graphics, partialTick);
        if (browser == null) {
            graphics.drawCenteredString(font, Component.translatable("erinium_mcef.screen.unavailable"),
                    width / 2, height / 2 - 10, 0xFFFFFF);
            graphics.drawCenteredString(font, unavailableHint(), width / 2, height / 2 + 6, 0xAAAAAA);
            return;
        }
        if (browser.getTotalPaints() == 0) {
            return;
        }
        // Ce qui est dessiné dessous part à la carte graphique avant la page.
        graphics.flush();
        Matrix4f pose = graphics.pose().last().pose();
        RenderSystem.disableDepthTest();
        if (transparent()) {
            // Chromium rend des couleurs déjà multipliées par leur opacité.
            RenderSystem.enableBlend();
            RenderSystem.blendFunc(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
        }
        RenderSystem.setShader(GameRenderer::getPositionTexShader);
        RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
        RenderSystem.setShaderTexture(0, browser.getRenderer().getTextureID());
        Tesselator tesselator = Tesselator.getInstance();
        BufferBuilder quad = tesselator.getBuilder();
        quad.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
        quad.vertex(pose, 0, height, 0).uv(0, 1).endVertex();
        quad.vertex(pose, width, height, 0).uv(1, 1).endVertex();
        quad.vertex(pose, width, 0, 0).uv(1, 0).endVertex();
        quad.vertex(pose, 0, 0, 0).uv(0, 0).endVertex();
        tesselator.end();
        if (transparent()) {
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableBlend();
        }
        RenderSystem.enableDepthTest();
    }

    /** Des unités de l'interface du jeu aux pixels de la page. */
    private int pixel(double gui) {
        return (int) Math.round(gui * minecraft.getWindow().getGuiScale());
    }

    @Override
    public void mouseMoved(double x, double y) {
        if (browser != null) {
            browser.sendMouseMove(pixel(x), pixel(y));
        }
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (browser != null) {
            browser.setFocus(true);
            browser.sendMousePress(pixel(x), pixel(y), button);
        }
        return true;
    }

    @Override
    public boolean mouseReleased(double x, double y, int button) {
        if (browser != null) {
            browser.sendMouseRelease(pixel(x), pixel(y), button);
        }
        return true;
    }

    @Override
    public boolean mouseDragged(double x, double y, int button, double dragX, double dragY) {
        mouseMoved(x, y);
        return true;
    }

    @Override
    public boolean mouseScrolled(double x, double y, double amount) {
        if (browser != null) {
            browser.sendMouseWheel(pixel(x), pixel(y), amount, 0);
        }
        return true;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            if (closable()) {
                onClose();
            } else if (browser == null) {
                escapeWithoutBrowser();
            }
        } else if (browser != null) {
            browser.sendKeyPress(keyCode, scanCode, modifiers);
        }
        return true;
    }

    @Override
    public boolean keyReleased(int keyCode, int scanCode, int modifiers) {
        if (browser != null) {
            browser.sendKeyRelease(keyCode, scanCode, modifiers);
        }
        return true;
    }

    @Override
    public boolean charTyped(char c, int modifiers) {
        if (browser != null) {
            // Le caractère arrive déjà composé : les modificateurs (AltGr vaut Ctrl+Alt) n'ont plus à être transmis.
            browser.sendKeyTyped(c, 0);
        }
        return true;
    }
}
