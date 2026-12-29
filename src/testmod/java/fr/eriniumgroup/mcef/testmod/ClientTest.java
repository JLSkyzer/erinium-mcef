package fr.eriniumgroup.mcef.testmod;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import fr.eriniumgroup.mcef.client.GuiFrameRate;
import fr.eriniumgroup.mcef.client.MCEF;
import fr.eriniumgroup.mcef.client.MCEFBrowser;
import fr.eriniumgroup.mcef.client.web.ModPages;
import fr.eriniumgroup.mcef.client.web.WebBridge;
import fr.eriniumgroup.mcef.client.web.WebScreen;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.cef.CefSettings;
import org.cef.browser.CefBrowser;
import org.cef.handler.CefDisplayHandlerAdapter;
import org.lwjgl.glfw.GLFW;

/**
 * Essai en jeu de la bibliothèque, vu d'un autre mod : page de son espace de noms, textes traduits, aller-retour, saisie,
 * cadence, second espace de noms avec son propre gestionnaire, page étrangère refusée, Échap, Chromium pas prêt.
 * Sans monde ; écrit result.json et des captures, puis ferme le jeu.
 */
@Mod.EventBusSubscriber(modid = TestMod.MOD_ID, value = Dist.CLIENT)
public final class ClientTest {
    private static final Logger LOG = LogManager.getLogger("erinium-mcef-test");
    private static final ModPages PAGES = new ModPages(TestMod.MOD_ID);
    private static final ModPages OTHER = new ModPages("erinium_mcef_other");
    private static final String PAGE = "test/bridge.html";
    private static final String TYPED = "é à è ç @ # €";
    private static final int TICKS_MAX = 20 * 60;
    private static final int TICKS_MAX_CEF = 20 * 240;

    private enum Step { MENU, READY, BRIDGE, ECHO, CLICK, TYPE, RESULT, RATE, ISOLATION, FOREIGN, AFTER_FOREIGN, ESCAPE, NOT_READY, DONE }

    private static Step step = Step.MENU;
    private static int ticks;
    private static final List<String> received = new ArrayList<>();
    private static final List<String> receivedByOther = new ArrayList<>();
    private static final List<String> console = Collections.synchronizedList(new ArrayList<>());
    private static final List<Double> samples = new ArrayList<>();
    private static final JsonObject results = new JsonObject();
    private static final int[] RATES_60 = {30, 60};
    private static final int[] RATES_120 = {120, 60};
    private static int[] rates;
    private static int rate;
    private static WebScreen screen;
    private static MCEFBrowser background;
    private static boolean closed,requestedStartup;
    private static final boolean MISSING_RUNTIME=Boolean.getBoolean("erinium_mcef.testMissingRuntime");
    private static volatile fr.eriniumgroup.mcef.client.web.WebQuery subscription;
    private static volatile boolean subscriptionClosed;
    private static final List<String> scopedMain=Collections.synchronizedList(new ArrayList<>()),scopedOther=Collections.synchronizedList(new ArrayList<>());

    private ClientTest() {
    }

    private static final WebScreen.Listener LISTENER = new WebScreen.Listener() {
        @Override
        public void onRequest(String request) {
            received.add(request);
        }

        @Override public boolean allowPersistentQueries(){return true;}
        @Override public void onQuery(fr.eriniumgroup.mcef.client.web.WebQuery query){
            JsonObject request=JsonParser.parseString(query.request()).getAsJsonObject();
            if(!request.has("bridgeProbe")){onRequest(query.request());query.success("");return;}
            switch(request.get("bridgeProbe").getAsString()){
                case "once" -> java.util.concurrent.CompletableFuture.delayedExecutor(150,java.util.concurrent.TimeUnit.MILLISECONDS).execute(()->query.success("real-reply"));
                case "failure" -> query.failure(422,"intentional");
                case "stream" -> {subscription=query;query.onClosed(()->subscriptionClosed=true);query.success("first");
                    java.util.concurrent.CompletableFuture.delayedExecutor(150,java.util.concurrent.TimeUnit.MILLISECONDS).execute(()->query.success("second"));}
                default -> query.failure(400,"unknown probe");
            }
        }
        @Override
        public void onClosed() {
            closed = true;
        }
    };

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (Boolean.getBoolean("erinium_mcef.testHotResource") || Boolean.getBoolean("erinium_mcef.testLifecycleAudio") || Boolean.getBoolean("erinium_mcef.testInput") || Boolean.getBoolean("erinium_mcef.testResourceDiagnostic") || Boolean.getBoolean("erinium_mcef.testLayout") || !TestFlag.active() || event.phase != TickEvent.Phase.END || step == Step.DONE) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        try {
            advance(minecraft);
        } catch (Throwable t) {
            LOG.error("[test] echec a l'etape {}", step, t);
            results.addProperty("echec", step + " : " + t);
            finish(minecraft);
        }
    }

    private static void advance(Minecraft minecraft) {
        ticks++;
        if (ticks > (step == Step.MENU ? TICKS_MAX_CEF : TICKS_MAX)) {
            throw new IllegalStateException("etape trop longue ; recu " + received + ", autre " + receivedByOther
                    + ", console " + console);
        }
        switch (step) {
            case MENU -> {
                if (minecraft.screen instanceof TitleScreen && minecraft.getOverlay() == null) {
                    if(!requestedStartup){
                        note("Chromium inactif avant première demande",MCEF.initializationState()==fr.eriniumgroup.mcef.client.CefStartup.State.IDLE&&!MCEF.isReady());
                        requestedStartup=true;MCEF.requestInitialization();return;
                    }
                    if(MISSING_RUNTIME){
                        if(MCEF.initializationState()!=fr.eriniumgroup.mcef.client.CefStartup.State.FAILED)return;
                        note("runtime absent sans crash Minecraft",!MCEF.isReady()&&minecraft.screen instanceof TitleScreen);
                        screen=new WebScreen(PAGES,Component.literal("missing runtime"),PAGE,LISTENER);
                        minecraft.setScreen(screen);next(Step.NOT_READY);return;
                    }
                    if(!MCEF.isReady())return;
                    minecraft.options.pauseOnLostFocus = false;
                    listenToConsole();
                    background = WebBridge.open(OTHER, "other.html", false, receivedByOther::add);
                    background.resize(400, 300);
                    screen = new WebScreen(PAGES, Component.literal("test"), PAGE, LISTENER);
                    minecraft.setScreen(screen);
                    next(Step.READY);
                }
            }
            case READY -> {
                if (received.stream().anyMatch(r->r.contains("\"ready\"")) && received.stream().anyMatch(r->r.contains("\"resourceProbe\"")) && receivedByOther.stream().anyMatch(r -> r.contains("other-ready"))) {
                    first(received,"ready");
                    JsonObject probe=first(received,"resourceProbe").getAsJsonObject("resourceProbe");
                    results.add("resourceProbe",probe);
                    note("origine standard mod isolée",probe.has("origin")&&probe.get("origin").getAsString().equals("mod://"+TestMod.MOD_ID));
                    note("requête locale avec query string",probe.has("existing")&&probe.get("existing").getAsInt()==200);
                    note("ressource absente retourne 404",probe.has("missing")&&probe.get("missing").getAsInt()==404);
                    note("fetch inter-origine refuse",probe.has("crossDenied")&&probe.get("crossDenied").getAsBoolean());
                    var range=probe.getAsJsonObject("range");var unsatisfied=probe.getAsJsonObject("unsatisfied");
                    note("Range 206 exact",range!=null&&range.get("status").getAsInt()==206&&range.get("body").getAsString().equals("2345")&&range.get("contentRange").getAsString().equals("bytes 2-5/10"));
                    note("Range 416 exact",unsatisfied!=null&&unsatisfied.get("status").getAsInt()==416&&unsatisfied.get("contentRange").getAsString().equals("bytes */10"));
                    MCEF.getClient().addDisplayHandler(screen.browser(),scopedConsole(scopedMain));
                    MCEF.getClient().addDisplayHandler(background,scopedConsole(scopedOther));
                    screen.browser().executeJavaScript("console.log('scoped-main')",screen.browser().getURL(),0);
                    background.executeJavaScript("console.log('scoped-other')",background.getURL(),0);
                    screen.push("{\"probeAsync\":true}");
                    next(Step.BRIDGE);
                }
            }
            case BRIDGE -> {
                if(subscriptionClosed&&scopedMain.contains("scoped-main")&&scopedOther.contains("scoped-other")){
                    var result=first(received,"bridgeProbeResult");if(result==null)break;
                    var proof=result.getAsJsonObject("bridgeProbeResult");
                    results.add("bridgeProbeResult",proof);
                    note("réponse asynchrone réelle",proof.get("reply").getAsString().equals("real-reply"));
                    note("échec de requête transmis",proof.get("failure").getAsInt()==422);
                    var updates=proof.getAsJsonArray("updates");
                    note("requête persistante deux réponses",updates.size()==2&&updates.get(0).getAsString().equals("first")&&updates.get(1).getAsString().equals("second"));
                    note("annulation JS ferme abonnement",subscriptionClosed&&subscription!=null&&!subscription.isActive()&&!subscription.success("late"));
                    note("répartiteur par navigateur isolé",!scopedMain.contains("scoped-other")&&!scopedOther.contains("scoped-main"));
                    JsonObject message = new JsonObject();message.addProperty("ping",42);message.add("texts",PAGES.texts("testmod."));
                    screen.push(message.toString());next(Step.ECHO);
                }
            }
            case ECHO -> {
                JsonObject echo = first(received, "echo");
                if (echo != null) {
                    JsonObject message = echo.getAsJsonObject("echo");
                    note("aller-retour", message.get("ping").getAsInt() == 42);
                    String hello = message.getAsJsonObject("texts").get("testmod.hello").getAsString();
                    results.addProperty("texte traduit", hello);
                    note("texte du mod dans la langue du joueur", hello.equals("Bonjour depuis le mod d'essai : %s"));
                    next(Step.CLICK);
                }
            }
            case CLICK -> {
                if (ticks == 20) {
                    click(minecraft, 340, 65);
                    next(Step.TYPE);
                }
            }
            case TYPE -> {
                if (ticks == 10) {
                    // Un caractere de trop, que Retour arriere doit oter.
                    for (char c : (TYPED + "x").toCharArray()) {
                        screen.charTyped(c, 0);
                    }
                } else if (ticks == 15) {
                    key(GLFW.GLFW_KEY_BACKSPACE);
                } else if (ticks == 20) {
                    key(GLFW.GLFW_KEY_ENTER);
                } else if (ticks == 30) {
                    click(minecraft, 140, 145);
                    next(Step.RESULT);
                }
            }
            case RESULT -> {
                JsonObject typed = first(received, "typed");
                if (typed != null) {
                    note("saisie identique", TYPED.equals(typed.get("typed").getAsString()));
                    JsonObject enter = first(received, "enter");
                    note("entree et retour arriere", enter != null && TYPED.equals(enter.get("enter").getAsString()));
                    capture(minecraft, "bridge");
                    boolean mode120 = MCEF.getGuiFrameRate() == GuiFrameRate.FPS_120;
                    note("pilotage externe des images conforme au reglage", MCEF.isExternalFrames() == mode120);
                    results.addProperty("mode", mode120 ? "120" : "60");
                    rates = mode120 ? RATES_120 : RATES_60;
                    rate = 0;
                    next(Step.RATE);
                }
            }
            case RATE -> {
                if (ticks == 1) {
                    MCEF.setGuiFrameRate(GuiFrameRate.parse(Integer.toString(rates[rate])));
                    samples.clear();
                } else if (ticks >= 80 && ticks % 20 == 0) {
                    samples.add(screen.browser().getPaintsPerSecond());
                    if (samples.size() == 5) {
                        double median = samples.stream().sorted().toList().get(2);
                        results.addProperty("peintures a " + rates[rate], median);
                        note("cadence " + rates[rate] + " tenue a 15 % pres", Math.abs(median - rates[rate]) <= rates[rate] * 0.15);
                        if (++rate < rates.length) {
                            next(Step.RATE);
                        } else {
                            MCEF.setGuiFrameRate(GuiFrameRate.parse(Integer.toString(rates[0] == 120 ? 120 : 60)));
                            next(Step.ISOLATION);
                        }
                    }
                }
            }
            case ISOLATION -> {
                note("le second mod ne recoit que ses demandes",
                        receivedByOther.size() == 1 && receivedByOther.get(0).contains("other-ready"));
                note("le premier mod ne recoit rien du second", received.stream().noneMatch(r -> r.contains("other")));
                JsonObject message = new JsonObject();
                message.addProperty("goto", OTHER.url("foreign.html"));
                screen.push(message.toString());
                next(Step.FOREIGN);
            }
            case FOREIGN -> {
                if (console.contains("foreign-refused:403") || console.contains("foreign-accepted")) {
                    note("page d'un autre espace de noms refusee par le pont", console.contains("foreign-refused:403"));
                    screen.push("{\"secret\":1}");
                    next(Step.AFTER_FOREIGN);
                }
            }
            case AFTER_FOREIGN -> {
                if (ticks == 40) {
                    note("aucune demande de la page etrangere", received.stream().noneMatch(r -> r.contains("intruder")));
                    note("le jeu ne pousse rien vers la page etrangere", !console.contains("foreign-received"));
                    next(Step.ESCAPE);
                }
            }
            case ESCAPE -> {
                screen.keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0);
                note("echap ferme et libere le navigateur", minecraft.screen != screen && closed && screen.browser() == null);
                minecraft.setScreen(new WebScreen(PAGES, Component.literal("not-ready"), PAGE, LISTENER) {
                    @Override
                    protected boolean pagesReady() {
                        return false;
                    }
                });
                next(Step.NOT_READY);
            }
            case NOT_READY -> {
                if (ticks == 20) {
                    if(MISSING_RUNTIME)note("secours natif après échec",screen.browser()==null&&screen.pageFailure()!=null);
                    capture(minecraft, "not-ready");
                } else if (ticks >= 40) {
                    Screen before = minecraft.screen;
                    before.keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0);
                    note("sans Chromium pret : echap ferme", minecraft.screen != before);
                    finish(minecraft);
                }
            }
            default -> {
            }
        }
    }

    private static CefDisplayHandlerAdapter scopedConsole(List<String> target){
        return new CefDisplayHandlerAdapter(){
            @Override public boolean onConsoleMessage(CefBrowser browser,CefSettings.LogSeverity level,String message,String source,int line){target.add(message);return false;}
        };
    }
    private static void listenToConsole() {
        MCEF.getClient().addDisplayHandler(new CefDisplayHandlerAdapter() {
            @Override
            public boolean onConsoleMessage(CefBrowser browser, CefSettings.LogSeverity level, String message,
                                            String source, int line) {
                console.add(message);
                LOG.info("[test] console de la page : {}", message);
                return false;
            }
        });
    }

    private static void next(Step following) {
        step = following;
        ticks = 0;
    }

    /** La premiere demande recue qui porte ce champ, retiree de la liste, ou null. */
    private static JsonObject first(List<String> requests, String field) {
        for (String request : requests) {
            JsonObject object = JsonParser.parseString(request).getAsJsonObject();
            if (object.has(field)) {
                requests.remove(request);
                return object;
            }
        }
        return null;
    }

    private static void key(int key) {
        int code = GLFW.glfwGetKeyScancode(key);
        screen.keyPressed(key, code, 0);
        screen.keyReleased(key, code, 0);
    }

    /** Clic aux pixels de la page, par les methodes de l'ecran (la vraie souris est coupee). */
    private static void click(Minecraft minecraft, int x, int y) {
        double scale = minecraft.getWindow().getGuiScale();
        screen.mouseMoved(x / scale, y / scale);
        screen.mouseClicked(x / scale, y / scale, 0);
        screen.mouseReleased(x / scale, y / scale, 0);
    }

    private static void note(String name, boolean ok) {
        results.addProperty(name, ok);
        LOG.info("[test] {} : {}", name, ok);
    }

    private static void capture(Minecraft minecraft, String name) {
        Screenshot.grab(minecraft.gameDirectory, name + ".png", minecraft.getMainRenderTarget(),
                message -> LOG.info("[test] capture {}", name));
    }

    private static void finish(Minecraft minecraft) {
        step = Step.DONE;
        if (background != null) {
            WebBridge.close(background);
        }
        try {
            Files.writeString(new File(minecraft.gameDirectory, "result.json").toPath(),
                    new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create().toJson(results),
                    StandardCharsets.UTF_8);
        } catch (IOException e) {
            LOG.error("[test] result.json non ecrit", e);
        }
        LOG.info("[test] fini : {}", results);
        minecraft.stop();
    }
}
