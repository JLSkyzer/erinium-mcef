package fr.eriniumgroup.mcef.testmod;

import com.google.gson.JsonObject;
import fr.eriniumgroup.mcef.client.MCEF;
import fr.eriniumgroup.mcef.client.web.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import java.nio.file.*;
import java.util.*;

/** A separate no-focus native CEF fixture. No player account or world is needed. */
@Mod.EventBusSubscriber(modid=TestMod.MOD_ID,value=Dist.CLIENT)
public final class MappedLayoutTest {
 private static final JsonObject proof=new JsonObject();private static int step,ticks,front,behind;private static ScreenProbe screen;private static long revision;private static int readyTicks;private static boolean done;
 private static class ScreenProbe extends NativeMappedWebScreen{
  ScreenProbe(){super(new ModPages(TestMod.MOD_ID),Component.literal("Native layout test"),"test/native-layout.html",request->{});}
  @Override protected void drawNative(GuiGraphics g,NativeLayout.Element e,float partial){var b=e.bounds();g.fill((int)Math.floor(b.x()),(int)Math.floor(b.y()),(int)Math.ceil(b.x()+b.width()),(int)Math.ceil(b.y()+b.height()),e.layer()==NativeLayout.Layer.FRONT?0xff33ff77:0xffff5555);}
  @Override protected void nativePressed(NativeLayout.Element e,double x,double y,int button){if(e.layer()==NativeLayout.Layer.FRONT)front++;else behind++;}
 }
 private static void must(String key,boolean ok){proof.addProperty(key,ok);if(!ok)throw new IllegalStateException(key);}
 private static NativeLayout.Element kind(NativeLayout l,String kind){return l.elements().stream().filter(e->e.kind().equals(kind)).findFirst().orElseThrow();}
 private static boolean near(double a,double b){return Math.abs(a-b)<1.1;}
 private static void click(NativeLayout l,double x,double y){double gx=x*screen.width/l.viewportWidth(),gy=y*screen.height/l.viewportHeight();screen.mouseMoved(gx,gy);screen.mouseClicked(gx,gy,0);screen.mouseReleased(gx,gy,0);}
 @SubscribeEvent public static void tick(TickEvent.ClientTickEvent e){if(done||!TestFlag.active()||!Boolean.getBoolean("erinium_mcef.testLayout")||e.phase!=TickEvent.Phase.END)return;var mc=Minecraft.getInstance();try{
  if(++ticks>20*180)throw new IllegalStateException("layout timeout step "+step);
  if(step==0){if(!(mc.screen instanceof TitleScreen)||mc.getOverlay()!=null)return;MCEF.requestInitialization();if(!MCEF.isReady())return;screen=new ScreenProbe();mc.setScreen(screen);step=1;return;}
  var maybe=screen.nativeLayout();if(maybe.isEmpty()||screen.browser()==null||screen.browser().getTotalPaints()==0)return;var l=maybe.get();var f=kind(l,"eri-item");var b=kind(l,"eri-slot");
  if(step==1){if(++readyTicks<10)return;must("two native tags with layers",l.elements().size()==2&&f.layer()==NativeLayout.Layer.FRONT&&b.layer()==NativeLayout.Layer.BEHIND);must("initial nested clip",near(f.bounds().y(),110)&&near(f.bounds().height(),70)&&near(f.clip().height(),30));must("native attributes",f.attributes().get("id").equals("minecraft:diamond")&&b.attributes().get("index").equals("0"));click(l,f.clip().x()+5,f.clip().y()+5);click(l,f.bounds().x()+5,f.clip().y()+f.clip().height()+5);must("front hit clipped",front==1);click(l,b.clip().x()+5,b.clip().y()+5);revision=l.revision();step=2;return;}
  if(step==2){if(behind!=1)return;must("behind DOM hit",true);Screenshot.grab(mc.gameDirectory,"native-layout-initial.png",mc.getMainRenderTarget(),m->{});screen.browser().executeJavaScript("document.getElementById('scroll').scrollTop=50;document.querySelector('eri-item').style.width='100px'",screen.browser().getURL(),0);step=3;return;}
  if(step==3&&l.revision()>revision){if(!near(f.bounds().y(),60)||!near(f.bounds().width(),100))return;must("scroll repositioned CSS rect",near(f.clip().y(),60)&&near(f.clip().height(),70));must("resize follows CSS",near(f.clip().width(),100));must("not truncated",!l.truncated());Screenshot.grab(mc.gameDirectory,"native-layout-scrolled.png",mc.getMainRenderTarget(),m->{});screen.onClose();must("close releases browser",screen.browser()==null);finish(mc);}
 }catch(Throwable failure){proof.addProperty("failure",failure.toString());finish(mc);}}
 private static void finish(Minecraft mc){done=true;try{Files.writeString(mc.gameDirectory.toPath().resolve("result.json"),proof.toString(),StandardOpenOption.CREATE_NEW);}catch(Exception ex){throw new RuntimeException(ex);}mc.stop();}
}
