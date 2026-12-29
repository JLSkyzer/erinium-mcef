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

        /** Override for typed asynchronous replies or subscriptions; legacy listeners still receive an empty ack. */
        default void onQuery(WebQuery query){onRequest(query.request());query.success("");}
        default boolean allowPersistentQueries(){return false;}

        default void onClosed() {
        }
    }

    private final ModPages mod;
    private final String path;
    private final Listener listener;
    private MCEFBrowser browser;
    private Component failure;private long openedAtNs;
    private final java.util.Set<Integer> blockedKeys=new java.util.HashSet<>();
    protected boolean browserShortcutsEnabled(){return false;}
    /** Opt in only for screens whose owner retains the instance and explicitly disposes it. */
    protected boolean retainPageOnClose(){return false;}
    /** Register scoped local handlers before native navigation. */
    protected void configureOwnedBrowser(MCEFBrowser browser){}
    protected void onPageSuspended(){}
    protected void onPageResumed(MCEFBrowser resumed){}
    /** Permanently close an owned retained page. Call on the Minecraft client thread. */
    public final void disposePage(){
        MCEFBrowser old=browser;browser=null;blockedKeys.clear();
        if(old!=null)WebBridge.close(old);
    }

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

    /** Optional native fallback screen supplied by the owning mod. Null keeps a built-in error message. */
    protected Screen fallbackScreen(Component reason){return null;}
    /** Native layer above Chromium; the existing renderUnder layer remains unchanged. */
    protected void renderOver(GuiGraphics graphics,float partialTick){}
    public Component pageFailure(){return failure;}
    protected void onWebQuery(WebQuery query){listener.onQuery(query);}
    protected void onMainPageLoading(){}
    protected void onMainPageLoaded(MCEFBrowser loaded,String url){}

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
            String safe=new com.google.gson.Gson().toJson(com.google.gson.JsonParser.parseString(json));
            browser.executeJavaScript("window.erinium&&window.erinium.recevoir(" + safe + ")", browser.getURL(), 0);
        }
    }

    @Override
    protected void init() {
        openPage();
    }

    @Override
    public void tick(){
        if(failure!=null)return;
        if(browser==null){
            if(MCEF.initializationState()==fr.eriniumgroup.mcef.client.CefStartup.State.FAILED){failPage(Component.translatable("erinium_mcef.screen.init_failed"));return;}
            openPage();
        }else if(browser.getTotalPaints()==0&&System.nanoTime()-openedAtNs>15_000_000_000L){
            failPage(Component.translatable("erinium_mcef.screen.timeout"));
        }
    }
    private void deferFailure(MCEFBrowser expected,Component reason){
        minecraft.tell(()->{if(browser==expected&&failure==null&&minecraft.screen==this)failPage(reason);});
    }
    private void configureBrowser(MCEFBrowser b){
        configureOwnedBrowser(b);
        var client=MCEF.getClient();
        client.addLoadHandler(b,new org.cef.handler.CefLoadHandlerAdapter(){
            @Override public void onLoadStart(org.cef.browser.CefBrowser ignored,org.cef.browser.CefFrame frame,org.cef.network.CefRequest.TransitionType transition){
                if(frame!=null&&frame.isMain())minecraft.tell(()->{if(browser==b&&failure==null&&minecraft.screen==WebScreen.this)onMainPageLoading();});
            }
            @Override public void onLoadEnd(org.cef.browser.CefBrowser ignored,org.cef.browser.CefFrame frame,int status){
                if(frame!=null&&frame.isMain()){if(status>=400)deferFailure(b,Component.translatable("erinium_mcef.screen.http_failed",status));else {String url=frame.getURL();minecraft.tell(()->{if(browser==b&&failure==null&&minecraft.screen==WebScreen.this&&mod.owns(url)&&url.equals(b.getURL()))onMainPageLoaded(b,url);});}}
            }
            @Override public void onLoadError(org.cef.browser.CefBrowser ignored,org.cef.browser.CefFrame frame,ErrorCode code,String text,String url){
                if(frame!=null&&frame.isMain()&&code!=ErrorCode.ERR_ABORTED)deferFailure(b,Component.translatable("erinium_mcef.screen.load_failed"));
            }
        });
        client.addRequestHandler(b,new org.cef.handler.CefRequestHandlerAdapter(){
            @Override public void onRenderProcessTerminated(org.cef.browser.CefBrowser ignored,TerminationStatus status){
                deferFailure(b,Component.translatable("erinium_mcef.screen.renderer_failed"));
            }
        });
    }
    private void failPage(Component reason){
        if(failure!=null)return;failure=reason;
        MCEFBrowser old=browser;browser=null;blockedKeys.clear();
        if(old!=null)try{WebBridge.close(old);}catch(RuntimeException|LinkageError cleanup){MCEF.LOGGER.warn("Could not close failed page",cleanup);}
        Screen fallback=fallbackScreen(reason);
        if(fallback!=null&&minecraft!=null&&minecraft.screen==this)minecraft.setScreen(fallback);
    }
    private void openPage(){
        if(failure!=null)return;
        try{
            if(browser!=null&&browser.isPageClosed())browser=null;
            if(browser==null){
                if(!pagesReady())return;
                browser=WebBridge.openQueries(mod,path,transparent(),this::onWebQuery,listener.allowPersistentQueries(),this::configureBrowser);
                openedAtNs=System.nanoTime();browser.setFocus(true);
            }else if(browser.isSuspended()){
                if(!browser.resume())throw new IllegalStateException("Could not resume retained page");
                onPageResumed(browser);
            }
            int w=minecraft.getWindow().getWidth(),h=minecraft.getWindow().getHeight();
            if(w>0&&h>0)browser.resize(w,h);
        }catch(RuntimeException|LinkageError error){
            MCEF.LOGGER.warn("Could not open MCEF page",error);failPage(Component.translatable("erinium_mcef.screen.load_failed"));
        }
    }

    @Override
    public void removed() {
        blockedKeys.clear();
        if(browser!=null&&retainPageOnClose()&&browser.suspend())onPageSuspended();
        else disposePage();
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
            graphics.drawCenteredString(font,failure==null?Component.translatable("erinium_mcef.screen.unavailable"):failure,
                    width / 2, height / 2 - 10, 0xFFFFFF);
            graphics.drawCenteredString(font, unavailableHint(), width / 2, height / 2 + 6, 0xAAAAAA);
            return;
        }
        if (browser.getTotalPaints() == 0) {
            graphics.drawCenteredString(font,Component.translatable("erinium_mcef.screen.unavailable"),width/2,height/2,0xffffff);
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
        renderOver(graphics,partialTick);
    }

    /** Des unités de l'interface du jeu aux pixels de la page. */
    private int pixelX(double gui){return (int)Math.floor(gui*minecraft.getWindow().getWidth()/Math.max(1,width));}
    private int pixelY(double gui){return (int)Math.floor(gui*minecraft.getWindow().getHeight()/Math.max(1,height));}

    @Override
    public void mouseMoved(double x, double y) {
        if (browser != null) {
            browser.sendMouseMove(pixelX(x), pixelY(y));
        }
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (browser != null) {
            browser.setFocus(true);
            browser.sendMousePress(pixelX(x), pixelY(y), button);
        }
        return true;
    }

    @Override
    public boolean mouseReleased(double x, double y, int button) {
        if (browser != null) {
            browser.sendMouseRelease(pixelX(x), pixelY(y), button);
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
            browser.sendMouseWheel(pixelX(x), pixelY(y), amount, MCEFBrowser.currentMouseModifiers());
        }
        return true;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if(!browserShortcutsEnabled()&&BrowserShortcutPolicy.blocked(keyCode,modifiers)){blockedKeys.add(keyCode);return true;}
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
        if(blockedKeys.remove(keyCode))return true;
        if (browser != null) {
            browser.sendKeyRelease(keyCode, scanCode, modifiers);
        }
        return true;
    }

    @Override
    public boolean charTyped(char c, int modifiers) {
        if(!browserShortcutsEnabled()&&(modifiers&(GLFW.GLFW_MOD_CONTROL|GLFW.GLFW_MOD_SUPER))!=0&&(modifiers&GLFW.GLFW_MOD_ALT)==0&&("rR+-0=".indexOf(c)>=0))return true;
        if (browser != null) {
            // Le caractère arrive déjà composé : les modificateurs (AltGr vaut Ctrl+Alt) n'ont plus à être transmis.
            browser.sendKeyTyped(c, 0);
        }
        return true;
    }
}
