package semmiedev.disc_jockey.wax.core;

import semmiedev.disc_jockey.wax.gui.WaxImportScreen;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Item.Properties;
import net.minecraft.world.level.Level;

public class WaxBlankDisc extends Item {
   public WaxBlankDisc(Properties properties) {
      super(properties);
   }

   public InteractionResult use(Level level, Player player, InteractionHand hand) {
      if (!player.isShiftKeyDown()) {
         return InteractionResult.PASS;
      }

      if (level.isClientSide()) {
         openScreen();
      }

      return InteractionResult.SUCCESS;
   }

   @Environment(EnvType.CLIENT)
   private static void openScreen() {
      Minecraft.getInstance().setScreenAndShow(new WaxImportScreen());
   }
}
