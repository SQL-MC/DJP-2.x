package semmiedev.disc_jockey.wax.core;
import semmiedev.disc_jockey.wax.core.WaxToggle;

import semmiedev.disc_jockey.wax.audio.WaxPlayer;
import semmiedev.disc_jockey.wax.core.WaxRegistry;
import semmiedev.disc_jockey.wax.net.WaxNetwork;
import java.util.List;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.StartTick;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents.Disconnect;
import net.minecraft.ChatFormatting;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;

public class WaxClient implements ClientModInitializer {

   public void onInitializeClient() {
      semmiedev.disc_jockey.wax.net.WaxNetwork.ensureTypes();
      WaxToggle.load();
      ItemTooltipCallback.EVENT.register((ItemTooltipCallback)(stack, context, type, lines) -> {
         if (stack.is(WaxRegistry.BLANK_DISC)) {
            addTooltip(lines, "tooltip.wax.blank_disc");
         }
      });
      ClientTickEvents.START_CLIENT_TICK.register((StartTick)client -> { WaxPlayer.tick(); semmiedev.disc_jockey.wax.audio.WaxNbsBridge.tick(); semmiedev.disc_jockey.wax.audio.WaxVanillaPlay.tick(); semmiedev.disc_jockey.wax.audio.WaxNbsSoundEmitter.tick(); });
      ClientPlayConnectionEvents.DISCONNECT.register((Disconnect)(handler, client) -> WaxPlayer.stopAll());

      WaxNetwork.registerClient();
   }

   private static void addTooltip(List<Component> lines, String key) {
      String raw = Language.getInstance().getOrDefault(key);

      for (String line : raw.split("\n")) {
         lines.add(Component.literal(line).withStyle(ChatFormatting.GRAY));
      }
   }
}
