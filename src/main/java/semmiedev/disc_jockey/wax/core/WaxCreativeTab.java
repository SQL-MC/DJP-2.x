package semmiedev.disc_jockey.wax.core;

import net.fabricmc.fabric.api.creativetab.v1.FabricCreativeModeTab;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;

public class WaxCreativeTab {
   public static final CreativeModeTab WAX_TAB = (CreativeModeTab)Registry.register(
      BuiltInRegistries.CREATIVE_MODE_TAB,
      Identifier.fromNamespaceAndPath("disc_jockey", "wax_group"),
      FabricCreativeModeTab.builder()
         .title(Component.translatable("itemGroup.wax_group"))
         .icon(() -> new ItemStack(WaxRegistry.BLANK_DISC))
         .displayItems((parameters, output) -> {
            output.accept(WaxRegistry.BLANK_DISC);
         })
         .build()
   );

   public static void registerModIG() {
   }
}
