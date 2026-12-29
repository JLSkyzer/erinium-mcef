package fr.eriniumgroup.mcef.testmod;

import com.google.gson.*;
import fr.eriniumgroup.mcef.client.*;
import fr.eriniumgroup.mcef.client.web.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.cef.browser.CefBrowser;
import org.cef.handler.CefAudioHandlerAdapter;
import org.cef.misc.CefAudioParameters;
import java.nio.file.*;
import java.util.concurrent.atomic.*;
import java.util.concurrent.atomic.DoubleAdder;

@Mod.EventBusSubscriber(modid=TestMod.MOD_ID,value=Dist.CLIENT)
public final class LifecycleAudioDiagnosticTest {
    private static WebScreen screen;private static MCEFBrowser original;
    private static volatile JsonObject page;private static volatile boolean ready;
    private static final AtomicInteger packets=new AtomicInteger(),legacy=new AtomicInteger(),channels=new AtomicInteger(),rate=new AtomicInteger(),errors=new AtomicInteger();
    private static final DoubleAdder left=new DoubleAdder(),right=new DoubleAdder(),difference=new DoubleAdder();
    private static boolean done;private static int step,ticks,wait;private static long hiddenPaints,beforeResume;
    private static String identity;private static int clicked;
    private static void require(boolean value,String reason){if(!value)throw new IllegalStateException(reason);}
    private static final WebScreen.Listener LISTENER=new WebScreen.Listener(){
        public void onRequest(String request){var j=JsonParser.parseString(request).getAsJsonObject();if(j.has("ready"))ready=true;else if(j.has("identity"))page=j;}
    };
    private static final CefAudioHandlerAdapter AUDIO=new CefAudioHandlerAdapter(){
        @Override public boolean getAudioParameters(CefBrowser b,CefAudioParameters params){return params!=null;}
        @Override public void onAudioStreamStarted(CefBrowser b,CefAudioParameters params,int n){
            if(params==null){errors.incrementAndGet();return;}rate.set(params.sampleRate);channels.set(n);
        }
        @Override public void onAudioStreamPacket(CefBrowser b,float[] data,int frames,long pts){legacy.incrementAndGet();}
        @Override public void onAudioStreamPacketInterleaved(CefBrowser b,float[] data,int frames,int n,long pts){
            if(n!=2||frames<=0||data.length!=(long)frames*n){errors.incrementAndGet();return;}
            for(int f=0;f<frames;f++){float l=data[f*2],r=data[f*2+1];if(!Float.isFinite(l)||!Float.isFinite(r)){errors.incrementAndGet();return;}left.add(l*l);right.add(r*r);double d=l-r;difference.add(d*d);}
            packets.incrementAndGet();
        }
        @Override public void onAudioStreamError(CefBrowser b,String error){errors.incrementAndGet();}
    };
    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent event){
        if(done||!TestFlag.active()||!Boolean.getBoolean("erinium_mcef.testLifecycleAudio")||event.phase!=TickEvent.Phase.END)return;
        var mc=Minecraft.getInstance();
        try{
            if(++ticks>20*120)throw new IllegalStateException("timeout step "+step);
            if(step==0){
                if(!(mc.screen instanceof TitleScreen)||mc.getOverlay()!=null)return;
                MCEF.requestInitialization();if(!MCEF.isReady())return;
                screen=new WebScreen(new ModPages(TestMod.MOD_ID),Component.literal("MCEF native lifecycle"),"test/lifecycle_audio.html",LISTENER){
                    @Override protected boolean retainPageOnClose(){return true;}
                    @Override protected void configureOwnedBrowser(MCEFBrowser b){MCEF.getClient().addAudioHandler(b,AUDIO);}
                };mc.setScreen(screen);step=1;return;
            }
            if(step==1&&ready&&screen.browser()!=null&&screen.browser().getTotalPaints()>3){
                original=screen.browser();int w=mc.getWindow().getWidth(),h=mc.getWindow().getHeight();
                require(original.resize(w,h,2),"native scale unavailable");wait=0;step=2;return;
            }
            if(step==2&&++wait>=30){
                // CSS target occupies [20,100) on both axes at DPR2.
                original.sendMouseMove(80,80);original.sendMousePress(80,80,0);original.sendMouseRelease(80,80,0);
                screen.push("{\"start\":true,\"check\":true}");step=3;return;
            }
            if(step==3&&page!=null&&packets.get()>=10){
                require(errors.get()==0&&legacy.get()==0&&rate.get()>0&&channels.get()==2&&left.sum()>0&&right.sum()>0&&difference.sum()>0,"PCM lost or monophonic");
                require(page.get("dpr").getAsDouble()==2&&page.get("clicks").getAsInt()==1,"native DPI or click mismatch");
                identity=page.get("identity").getAsString();clicked=page.get("clicks").getAsInt();page=null;
                mc.setScreen(new TitleScreen());require(original.isSuspended()&&screen.browser()==original,"retained browser destroyed");
                wait=0;step=4;return;
            }
            if(step==4){
                if(++wait==8)hiddenPaints=original.getTotalPaints();
                if(wait<48)return;
                long delta=original.getTotalPaints()-hiddenPaints;require(delta<=1,"hidden browser continues painting: "+delta);
                beforeResume=original.getTotalPaints();mc.setScreen(screen);require(screen.browser()==original&&!original.isSuspended(),"resume replaced browser");wait=0;step=5;return;
            }
            if(step==5&&original.getTotalPaints()>beforeResume&&++wait>=8){
                screen.push("{\"check\":true}");step=6;return;
            }
            if(step==6&&page!=null){
                require(identity.equals(page.get("identity").getAsString())&&page.get("clicks").getAsInt()==clicked&&page.get("dpr").getAsDouble()==2,"document state reset");
                var result=new JsonObject();result.addProperty("sameBrowser",screen.browser()==original);result.addProperty("sameDocument",true);
                result.addProperty("dpr",page.get("dpr").getAsDouble());result.addProperty("clicks",clicked);
                result.addProperty("hiddenPaintDelta",beforeResume-hiddenPaints);result.addProperty("sampleRate",rate.get());result.addProperty("channels",channels.get());
                result.addProperty("interleavedPackets",packets.get());result.addProperty("legacyPackets",legacy.get());result.addProperty("leftEnergy",left.sum());result.addProperty("rightEnergy",right.sum());result.addProperty("differenceEnergy",difference.sum());
                mc.setScreen(new TitleScreen());screen.disposePage();require(original.isPageClosed(),"explicit disposal failed");result.addProperty("disposed",true);finish(mc,result);
            }
        }catch(Throwable error){var failed=new JsonObject();failed.addProperty("failure",error.toString());failed.addProperty("step",step);failed.addProperty("packets",packets.get());finish(mc,failed);}
    }
    private static void finish(Minecraft mc,JsonObject value){
        done=true;try{Files.writeString(mc.gameDirectory.toPath().resolve("result.json"),new GsonBuilder().setPrettyPrinting().create().toJson(value),StandardOpenOption.CREATE_NEW);}
        catch(Exception ex){throw new RuntimeException(ex);}mc.stop();
    }
}
