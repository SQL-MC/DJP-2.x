package semmiedev.disc_jockey.wax.core;
import semmiedev.disc_jockey.wax.core.WaxToggle;

import semmiedev.disc_jockey.wax.audio.WaxTracker;
import semmiedev.disc_jockey.wax.core.WaxCreativeTab;
import semmiedev.disc_jockey.wax.core.WaxRegistry;
import semmiedev.disc_jockey.wax.net.WaxNetwork;
import semmiedev.disc_jockey.wax.net.WaxDispatch;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.EndTick;
import net.minecraft.server.level.ServerLevel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class WaxMod implements ModInitializer {
   public static final String MOD_ID = "disc_jockey";
   public static final Logger LOGGER = LoggerFactory.getLogger("disc_jockey");

   public void onInitialize() {
      semmiedev.disc_jockey.wax.net.WaxNetwork.ensureTypes();
      WaxToggle.load();
      WaxRegistry.register();
      WaxCreativeTab.registerModIG();
      WaxNetwork.register();
      ServerTickEvents.END_SERVER_TICK.register((EndTick)server -> {
         WaxDispatch.tick();
         for (ServerLevel level : server.getAllLevels()) {
            WaxTracker.tick(level);
         }
      });
      LOGGER.info("WaxMod mod initialized!");
   }
}
