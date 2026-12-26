package fr.eriniumgroup.mcef.testmod;

import com.google.gson.JsonObject;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/** Sur un serveur dédié avec la bibliothèque : il démarre, tourne quelques secondes, écrit result.json et s'arrête. */
@Mod.EventBusSubscriber(modid = TestMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class ServerTest {
    private static final Logger LOG = LogManager.getLogger("erinium-mcef-test");
    private static int ticks;

    private ServerTest() {
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (!TestFlag.active() || event.phase != TickEvent.Phase.END || ++ticks != 200) {
            return;
        }
        JsonObject result = new JsonObject();
        result.addProperty("ticks", ticks);
        result.addProperty("library loaded", ModList.get().isLoaded("erinium_mcef"));
        try {
            Files.writeString(Path.of("result.json"), result.toString(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            LOG.error("result.json non ecrit", e);
        }
        LOG.info("[test] serveur : {}", result);
        event.getServer().halt(false);
    }
}
