package fr.eriniumgroup.mcef.testmod;
import com.google.gson.*;
import fr.eriniumgroup.mcef.client.MCEF;
import fr.eriniumgroup.mcef.client.web.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;
import java.nio.file.*;
@Mod.EventBusSubscriber(modid=TestMod.MOD_ID,value=Dist.CLIENT)
public final class InputDiagnosticTest {
 private static WebScreen screen;private static volatile boolean ready;private static volatile JsonObject report;private static boolean done;private static int step,ticks,wait;
 private static WebScreen.Listener listener=new WebScreen.Listener(){public void onRequest(String payload){var j=JsonParser.parseString(payload).getAsJsonObject();if(j.has("ready"))ready=true;else if(j.has("result"))report=j;}};
 @SubscribeEvent public static void tick(TickEvent.ClientTickEvent e){if(done||!TestFlag.active()||!Boolean.getBoolean("erinium_mcef.testInput")||e.phase!=TickEvent.Phase.END)return;var mc=Minecraft.getInstance();try{if(++ticks>20*90)throw new IllegalStateException("timeout step "+step);if(step==0){if(!(mc.screen instanceof TitleScreen)||mc.getOverlay()!=null)return;MCEF.requestInitialization();if(!MCEF.isReady())return;screen=new WebScreen(new ModPages(TestMod.MOD_ID),Component.literal("MCEF input proof"),"test/input.html",listener);mc.setScreen(screen);step=1;return;}if(step==1&&ready&&screen.browser()!=null){var b=screen.browser();b.setFocus(true);b.sendMouseMove(40,40,GLFW.GLFW_MOD_SHIFT);b.sendMousePress(40,40,0,GLFW.GLFW_MOD_SHIFT);b.sendMouseRelease(40,40,0,GLFW.GLFW_MOD_SHIFT);b.sendMousePress(41,40,0,GLFW.GLFW_MOD_SHIFT);b.sendMouseRelease(41,40,0,GLFW.GLFW_MOD_SHIFT);screen.keyPressed(GLFW.GLFW_KEY_ENTER,28,0);screen.keyReleased(GLFW.GLFW_KEY_ENTER,28,0);screen.keyPressed(GLFW.GLFW_KEY_KP_ENTER,284,0);screen.keyReleased(GLFW.GLFW_KEY_KP_ENTER,284,0);screen.keyPressed(GLFW.GLFW_KEY_KP_1,79,0);screen.charTyped('1',0);screen.keyReleased(GLFW.GLFW_KEY_KP_1,79,0);step=2;return;}if(step==2&&++wait>=30){screen.push("{\"check\":true}");step=3;}if(step==3&&report!=null){var array=report.getAsJsonArray("result");boolean db=false,shift=false,enter=false,kpEnter=false,kp1=false;for(var row:array){var j=row.getAsJsonObject();String type=j.get("type").getAsString();if(type.equals("dblclick")&&j.get("detail").getAsInt()==2)db=true;if(type.equals("mousedown")&&j.get("shift").getAsBoolean())shift=true;if(type.equals("keydown")&&!j.get("code").isJsonNull()){String code=j.get("code").getAsString(),key=j.get("key").getAsString();int loc=j.get("location").getAsInt();enter|=code.equals("Enter")&&key.equals("Enter")&&loc==0;kpEnter|=code.equals("NumpadEnter")&&key.equals("Enter")&&loc==3;kp1|=code.equals("Numpad1")&&loc==3;}}report.addProperty("doubleClick",db);report.addProperty("shiftClick",shift);report.addProperty("enter",enter);report.addProperty("keypadEnter",kpEnter);report.addProperty("keypadOne",kp1);report.addProperty("functionalText",report.has("text")&&report.get("text").getAsString().equals("\n\n1"));report.addProperty("physicalIdentityComplete",enter&&kpEnter&&kp1);finish(mc,report);}}catch(Throwable t){var j=new JsonObject();j.addProperty("failure",t.toString());finish(mc,j);}}
 private static void finish(Minecraft mc,JsonObject j){done=true;try{Files.writeString(mc.gameDirectory.toPath().resolve("result.json"),new GsonBuilder().setPrettyPrinting().create().toJson(j),StandardOpenOption.CREATE_NEW);}catch(Exception ex){throw new RuntimeException(ex);}mc.stop();}
}
