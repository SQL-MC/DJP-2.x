package semmiedev.disc_jockey.wax.core;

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
      net.minecraft.world.item.CreativeModeTab.builder()
         .title(Component.translatable("itemGroup.wax_group"))
         .icon(() -> new ItemStack(WaxRegistry.BLANK_DISC.get()))
         .displayItems((parameters, output) -> {
            output.accept(WaxRegistry.BLANK_DISC.get());
         })
         .build()
   );

   public static void registerModIG() {
   }
}
