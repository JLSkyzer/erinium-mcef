package fr.eriniumgroup.mcef.client.web;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterClientReloadListenersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
@Mod.EventBusSubscriber(modid="erinium_mcef",bus=Mod.EventBusSubscriber.Bus.MOD,value=Dist.CLIENT)
public final class LocalPageReloadRegistration {
 private LocalPageReloadRegistration(){}
 @SubscribeEvent public static void register(RegisterClientReloadListenersEvent e){e.registerReloadListener((ResourceManagerReloadListener) manager->WebBridge.resourcesReloaded());}
}
