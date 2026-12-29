/*
 *     MCEF (Minecraft Chromium Embedded Framework)
 *     Copyright (C) 2023 CinemaMod Group
 *
 *     This library is free software; you can redistribute it and/or
 *     modify it under the terms of the GNU Lesser General Public
 *     License as published by the Free Software Foundation; either
 *     version 2.1 of the License, or (at your option) any later version.
 *
 *     This library is distributed in the hope that it will be useful,
 *     but WITHOUT ANY WARRANTY; without even the implied warranty of
 *     MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the GNU
 *     Lesser General Public License for more details.
 *
 *     You should have received a copy of the GNU Lesser General Public
 *     License along with this library; if not, write to the Free Software
 *     Foundation, Inc., 51 Franklin Street, Fifth Floor, Boston, MA  02110-1301
 *     USA
 */

// Fichier de MCEF 2.1.6 (CinemaMod Group) modifié par Erinium en décembre 2026 : voir THIRD_PARTY.md.

package fr.eriniumgroup.mcef.client;

import fr.eriniumgroup.mcef.client.listeners.MCEFInitListener;
import net.minecraft.client.Minecraft;
import org.cef.misc.CefCursorType;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * An API to create Chromium web browsers in Minecraft. Uses
 * a modified version of java-cef (Java Chromium Embedded Framework).
 */
public final class MCEF {
    public static final Logger LOGGER = LoggerFactory.getLogger("MCEF");
    private static MCEFSettings settings;
    private static MCEFApp app;
    private static volatile MCEFClient client;

    private static final ArrayList<MCEFInitListener> awaitingInit = new ArrayList<>();

    // Erinium : navigateurs vivants, pour appliquer la cadence des pages à chaud.
    private static final Set<MCEFBrowser> LIVE_BROWSERS = Collections.newSetFromMap(new ConcurrentHashMap<>());
    /** Vrai si le jeu a démarré en pilotage externe des images (cadence 120) ; décidé une fois, à l'initialisation de CEF. */
    private static volatile boolean externalFrames;

    public static void scheduleForInit(MCEFInitListener task) {
        Objects.requireNonNull(task);
        synchronized(awaitingInit){
            if(!isReady()&&CefStartup.state()!=CefStartup.State.FAILED&&CefStartup.state()!=CefStartup.State.STOPPED){
                awaitingInit.add(task);CefStartup.request();return;
            }
        }
        var mc=Minecraft.getInstance();if(mc!=null)mc.tell(()->notifyOne(task,isReady()));
    }
    private static void notifyOne(MCEFInitListener listener,boolean success){try{listener.onInit(success);}catch(RuntimeException e){LOGGER.warn("MCEF init listener failed",e);}}
    static void notifyStartup(boolean success){
        List<MCEFInitListener> listeners;
        synchronized(awaitingInit){listeners=List.copyOf(awaitingInit);awaitingInit.clear();}
        for(var listener:listeners)notifyOne(listener,success);
    }

    public static Logger getLogger() {
        return LOGGER;
    }

    /**
     * Get access to various settings for MCEF.
     * @return Returns the existing {@link MCEFSettings} or creates a new {@link MCEFSettings} and loads from disk (blocking)
     */
    public static synchronized MCEFSettings getSettings() {
        if (settings == null) {
            settings = new MCEFSettings();
            try {
                settings.load();
            } catch (IOException e) {
                e.printStackTrace();
            }
        }
        return settings;
    }

    /** Internal first-use startup on the Minecraft client thread. Does not retry a failed native initialization. */
    public static boolean initialize() {
        if(isReady())return true;
        if(CefStartup.state()!=CefStartup.State.STARTING||!Minecraft.getInstance().isSameThread()){CefStartup.request();return false;}
        try{
            LOGGER.info("Initializing CEF on {}...",MCEFPlatform.getPlatform().getNormalizedName());
            if(!CefUtil.init())throw new IllegalStateException("CEF startup returned false");
            app=new MCEFApp(CefUtil.getCefApp());client=new MCEFClient(CefUtil.getCefClient());
            if(!app.getHandle().registerSchemeHandlerFactory("mod","",(browser,frame,url,request)->new ModScheme(request.getURL())))
                throw new IllegalStateException("Could not register local scheme factory");
            MCEFPlatform platform=MCEFPlatform.getPlatform();
            if(platform.isLinux()||platform.isWindows())Runtime.getRuntime().addShutdownHook(new Thread(MCEF::shutdown,"MCEF-Shutdown"));
            else if(platform.isMacOS())CefUtil.getCefApp().macOSTerminationRequestRunnable=()->{shutdown();Minecraft.getInstance().stop();};
            LOGGER.info("Chromium Embedded Framework initialized");
            return true;
        }catch(RuntimeException|LinkageError failure){
            LOGGER.error("Chromium initialization failed; retaining native Minecraft UI.",failure);
            try{CefUtil.shutdown();}catch(RuntimeException|LinkageError cleanup){failure.addSuppressed(cleanup);}
            client=null;app=null;return false;
        }
    }

    /**
     * Will assert that MCEF has been initialized; throws a {@link RuntimeException} if not.
     * @return the {@link MCEFApp} instance
     */
    public static MCEFApp getApp() {
        assertInitialized();
        return app;
    }

    /**
     * Will assert that MCEF has been initialized; throws a {@link RuntimeException} if not.
     * @return the {@link MCEFClient} instance
     */
    public static MCEFClient getClient() {
        assertInitialized();
        return client;
    }

    /**
     * Cadence maximale des pages web des GUI. Valable avant l'initialisation de MCEF : la valeur est
     * enregistrée dans la configuration et appliquée aux navigateurs créés ensuite.
     */
    public static GuiFrameRate getGuiFrameRate() {
        return getSettings().getGuiFrameRate();
    }

    /**
     * Change la cadence des pages web des GUI, à chaud pour tous les navigateurs vivants.
     * Sans effet sur un navigateur dont le natif ne fournit pas la méthode (il reste à 30).
     */
    public static void setGuiFrameRate(GuiFrameRate rate) {
        Objects.requireNonNull(rate, "rate");
        getSettings().setGuiFrameRate(rate);
        if (needsRestartForGuiFrameRate()) {
            getLogger().info("GUI frame rate " + rate.fps() + " : redemarrage du jeu requis pour changer de mode ; "
                    + GuiFrameRate.effective(rate, externalFrames).fps() + " applique en attendant");
        }
        // Copie : un navigateur peut se fermer (donc se retirer du registre) pendant l'application.
        for (MCEFBrowser browser : new ArrayList<>(LIVE_BROWSERS)) {
            browser.applyGuiFrameRate(GuiFrameRate.effective(rate, externalFrames));
        }
    }

    static void setExternalFrames(boolean value) {
        externalFrames = value;
    }

    /** @return vrai si les images des pages sont demandées par le jeu (cadence 120), faux si CEF les cadence seul. */
    public static boolean isExternalFrames() {
        return externalFrames;
    }

    /**
     * @return vrai si la cadence enregistrée demande un autre mode que celui du démarrage : le 120 n'est tenu qu'après
     * un redémarrage du jeu, et repasser de 120 à 60 ne rend le processeur qu'après un redémarrage.
     */
    public static boolean needsRestartForGuiFrameRate() {
        return getGuiFrameRate().needsExternalFrames() != externalFrames;
    }

    /** À appeler à chaque rendu du jeu (mixin) : demande une image à chaque page vivante en pilotage externe. */
    public static void pumpExternalFrames(long nowNanos) {
        if (!externalFrames) return;
        int fps = getGuiFrameRate().fps();
        for (MCEFBrowser browser : LIVE_BROWSERS) {
            browser.pumpExternalFrame(nowNanos, fps);
        }
    }

    static synchronized void register(MCEFBrowser browser) {
        if(LIVE_BROWSERS.size()>=128)throw new IllegalStateException("MCEF browser capacity");
        LIVE_BROWSERS.add(browser);
    }

    static synchronized void unregister(MCEFBrowser browser) {
        LIVE_BROWSERS.remove(browser);
    }

    /**
     * Will assert that MCEF has been initialized; throws a {@link RuntimeException} if not.
     * Creates a new Chromium web browser with some starting URL. Can set it to be transparent rendering.
     * @return the {@link MCEFBrowser} web browser instance
     */
    public static MCEFBrowser createBrowser(String url, boolean transparent) {
        assertInitialized();
        MCEFBrowser browser = new MCEFBrowser(client, url, transparent);
        browser.setCloseAllowed();
        browser.createImmediately();
        return browser;
    }

    /**
     * Will assert that MCEF has been initialized; throws a {@link RuntimeException} if not.
     * Creates a new Chromium web browser with some starting URL, width, and height.
     * Can set it to be transparent rendering.
     * @return the {@link MCEFBrowser} web browser instance
     */
    public static MCEFBrowser createBrowser(String url, boolean transparent, int width, int height) {
        assertInitialized();
        MCEFBrowser browser = new MCEFBrowser(client, url, transparent);
        browser.setCloseAllowed();
        browser.createImmediately();
        browser.resize(width, height);
        return browser;
    }

    /**
     * Check if MCEF is initialized.
     * @return true if MCEF is initialized correctly, false if not
     */
    /** Compatibility for older consumers that poll before opening a page: polling counts as demand. */
    public static boolean isInitialized(){if(!isReady())CefStartup.request();return isReady();}
    /** Pure non-starting status; use in render loops or when merely displaying diagnostics. */
    public static boolean isReady(){return client!=null&&CefStartup.state()==CefStartup.State.READY;}
    public static CefStartup.State initializationState(){return CefStartup.state();}
    public static void requestInitialization(){CefStartup.request();}

    /**
     * Request a shutdown of MCEF/CEF. Nothing will happen if not initialized.
     */
    public static void shutdown(){
        CefStartup.stop();
        fr.eriniumgroup.mcef.client.web.WebBridge.shutdown();
        try{CefUtil.shutdown();}catch(RuntimeException|LinkageError failure){LOGGER.warn("MCEF shutdown incomplete",failure);}
        finally{LIVE_BROWSERS.clear();client=null;app=null;}
    }

    /**
     * Check if MCEF has been initialized, throws a {@link RuntimeException} if not.
     */
    private static void assertInitialized() {
        if(!isReady()){CefStartup.request();throw new IllegalStateException("Chromium is not ready: "+CefStartup.state());}
    }

    /** Ressource de la bibliothèque qui porte le commit du fork de java-cef (copiée de {@code src/jcef} au build). */
    private static final String JAVA_CEF_COMMIT = "/assets/erinium_mcef/java-cef-commit.txt";

    /**
     * Le commit du fork de java-cef dont les classes sont embarquées : il désigne les natifs à télécharger. La propriété
     * système {@code mcef.java.cef.commit} le remplace (essais).
     */
    public static String getJavaCefCommit() throws IOException {
        String forced = System.getProperty("mcef.java.cef.commit");
        if (forced != null) {
            return forced;
        }
        // Class et non ClassLoader : sous Forge le mod est un module, on lit ainsi sa propre ressource et aucune autre.
        try (InputStream in = MCEF.class.getResourceAsStream(JAVA_CEF_COMMIT)) {
            if (in == null) {
                throw new IOException("commit java-cef introuvable : ressource " + JAVA_CEF_COMMIT + " absente");
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8).trim();
        }
    }

    /**
     * Helper method to get a GLFW cursor handle for the given {@link CefCursorType} cursor type
     */
    static long getGLFWCursorHandle(CefCursorType cursorType) {
        if (CEF_TO_GLFW_CURSORS.containsKey(cursorType)) return CEF_TO_GLFW_CURSORS.get(cursorType);
        long glfwCursorHandle = GLFW.glfwCreateStandardCursor(cursorType.glfwId);
        CEF_TO_GLFW_CURSORS.put(cursorType, glfwCursorHandle);
        return glfwCursorHandle;
    }
    private static final HashMap<CefCursorType, Long> CEF_TO_GLFW_CURSORS = new HashMap<>();
}
