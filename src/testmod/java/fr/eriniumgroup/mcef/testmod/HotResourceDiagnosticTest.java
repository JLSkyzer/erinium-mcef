package fr.eriniumgroup.mcef.testmod;
import com.google.gson.*;
import com.mojang.logging.LogUtils;
import fr.eriniumgroup.mcef.client.*;
import fr.eriniumgroup.mcef.client.web.*;
import net.minecraft.client.*;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import java.net.URI;
import java.net.http.*;
import java.nio.file.*;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;

@Mod.EventBusSubscriber(modid=TestMod.MOD_ID,value=Dist.CLIENT)
public final class HotResourceDiagnosticTest {
 static final ModPages PAGES=new ModPages(TestMod.MOD_ID);
 static final AtomicReference<String> message=new AtomicReference<>();
 static final JsonObject PROOF=new JsonObject();
 static MCEFBrowser browser;static Path dev;static int stage,ticks,wait;static boolean done;static long paints;
 static CompletableFuture<Void> reload; static CompletableFuture<HttpResponse<String>> devtoolsHttp; static CompletableFuture<String> bindProof;
 static void require(boolean b,String why){if(!b)throw new IllegalStateException(why);}
 static String html(String value){return "<!doctype html><meta charset=utf-8><body>"+value+"<script>window.cefQuery({request:'"+value+"',onSuccess:()=>{},onFailure:()=>{}})</script>";}
 static MCEFBrowser open(String resource){message.set(null);var b=WebBridge.open(PAGES,resource,false,message::set);b.resize(320,180);return b;}
 static void next(int n){stage=n;wait=0;LogUtils.getLogger().info("MCEF_HOT_STAGE {}",n);}
 @SubscribeEvent public static void tick(TickEvent.ClientTickEvent e){
  if(done||!TestFlag.active()||!Boolean.getBoolean("erinium_mcef.testHotResource")||e.phase!=TickEvent.Phase.END)return;
  var mc=Minecraft.getInstance();
  try{
   if(++ticks>20*210)throw new IllegalStateException("Hot QA timeout "+stage);
   switch(stage){
    case 0 -> {if(!(mc.screen instanceof TitleScreen)||mc.getOverlay()!=null)return;if(++wait<40){require(CefStartup.state()==CefStartup.State.IDLE&&!MCEF.isReady(),"eager Chromium startup");return;}PROOF.addProperty("lazyIdle",true);MCEF.requestInitialization();next(1);}
    case 1 -> {if(!MCEF.isReady())return;dev=mc.gameDirectory.toPath().resolve("hot-dev");Files.createDirectories(dev.resolve("test"));Files.writeString(dev.resolve("test/hot.html"),html("DEV_V1"),StandardOpenOption.CREATE_NEW);PAGES.developmentRoot(dev);browser=open("test/hot.html");next(2);}
    case 2 -> {if(!"DEV_V1".equals(message.get())||browser.getTotalPaints()<1)return;require(browser.suspend(),"could not suspend");paints=browser.getTotalPaints();message.set(null);Files.writeString(dev.resolve("test/hot.html"),html("DEV_V2"));PAGES.reloadOpenPages();next(3);}
    case 3 -> {if(++wait<40)return;require(message.get()==null&&browser.isSuspended()&&browser.getTotalPaints()-paints<=1,"hidden reload ran");PROOF.addProperty("hiddenReloadDeferred",true);require(browser.resume(),"resume failed");next(4);}
    case 4 -> {if(!"DEV_V2".equals(message.get()))return;PROOF.addProperty("devHotReload",true);WebBridge.close(browser);PAGES.clearDevelopmentRoot();browser=open("test/hotpack.html");next(5);}
    case 5 -> {if(!"PACK_BUNDLED".equals(message.get()))return;WebBridge.reloadOnResourcePack(browser,true);message.set(null);
      Path pack=mc.gameDirectory.toPath().resolve("resourcepacks/skynet-hot-r1");Path target=pack.resolve("assets/"+TestMod.MOD_ID+"/html/test/hotpack.html");Files.createDirectories(target.getParent());
      Files.writeString(pack.resolve("pack.mcmeta"),"{\"pack\":{\"pack_format\":15,\"description\":\"QA override\"}}",StandardOpenOption.CREATE_NEW);Files.writeString(target,html("PACK_REPLACED"),StandardOpenOption.CREATE_NEW);
      var repo=mc.getResourcePackRepository();repo.reload();var selected=new ArrayList<>(repo.getSelectedIds());require(repo.getAvailableIds().contains("file/skynet-hot-r1"),"QA pack not discovered");selected.add("file/skynet-hot-r1");repo.setSelected(selected);reload=mc.reloadResourcePacks();next(6);}
    case 6 -> {if(!reload.isDone()||!"PACK_REPLACED".equals(message.get()))return;reload.join();PROOF.addProperty("resourcePackHotReload",true);
      int port=Integer.getInteger("mcef.devtools.port",0);require(port>0,"devtools not requested");
      String uri="http://127.0.0.1:"+port+"/json/version";var request=HttpRequest.newBuilder(URI.create(uri)).timeout(Duration.ofSeconds(3)).GET().build();
      // CEF's external message loop advances on the client thread. Never wait for DevTools there.
      devtoolsHttp=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build().sendAsync(
        HttpRequest.newBuilder(URI.create(uri)).timeout(Duration.ofSeconds(12)).GET().build(),HttpResponse.BodyHandlers.ofString());
      next(7);}
    case 7 -> {if(!devtoolsHttp.isDone())return;
      var response=devtoolsHttp.join();require(response.statusCode()==200&&response.body().contains("Browser"),"DevTools HTTP endpoint unavailable");
      int port=Integer.getInteger("mcef.devtools.port",0);
      bindProof=CompletableFuture.supplyAsync(()->{
        try{var bind=new ProcessBuilder("powershell","-NoProfile","-Command","Get-NetTCPConnection -State Listen -LocalPort "+port+" | Select-Object -ExpandProperty LocalAddress").redirectErrorStream(true).start();
          if(!bind.waitFor(10,TimeUnit.SECONDS))throw new IllegalStateException("bind check timeout");
          String bound=new String(bind.getInputStream().readNBytes(4096)).trim();
          require(bind.exitValue()==0&&!bound.isEmpty()&&bound.lines().allMatch(x->Set.of("127.0.0.1","::1").contains(x.trim())),"DevTools not loopback-only");
          return bound;
        }catch(Exception ex){throw new CompletionException(ex);}
      });next(8);}
    case 8 -> {if(!bindProof.isDone())return;String bound=bindProof.join();
      PROOF.addProperty("devToolsLoopback",true);PROOF.addProperty("bind",bound);WebBridge.close(browser);require(browser.isPageClosed(),"browser not closed");PROOF.addProperty("closed",true);
      Files.writeString(mc.gameDirectory.toPath().resolve("result.json"),new GsonBuilder().setPrettyPrinting().create().toJson(PROOF));LogUtils.getLogger().info("MCEF_HOT_RESOURCE_COMPLETE {}",PROOF);done=true;mc.stop();}
    default -> throw new IllegalStateException();
   }
  }catch(Throwable x){LogUtils.getLogger().error("MCEF_HOT_RESOURCE_FAILED stage="+stage,x);done=true;if(browser!=null&&!browser.isPageClosed())WebBridge.close(browser);PAGES.clearDevelopmentRoot();mc.stop();}
 }
}
