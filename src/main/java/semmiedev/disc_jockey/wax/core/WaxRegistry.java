package semmiedev.disc_jockey.wax.core;
import semmiedev.disc_jockey.wax.core.WaxToggle;

import semmiedev.disc_jockey.wax.core.WaxBlankDisc;
import semmiedev.disc_jockey.wax.core.WaxWrittenDisc;
import java.util.function.Function;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.Item.Properties;

public class WaxRegistry {
   public static final Item BLANK_DISC = register("blank_disc", p -> new WaxBlankDisc(p.stacksTo(1)));
   public static final Item WRITTEN_DISC = register("written_disc", p -> new WaxWrittenDisc(p.stacksTo(1).rarity(Rarity.RARE)));

   public static void register() {
      WaxToggle.load();
   }

   private static Item register(String name, Function<Properties, ? extends Item> factory) {
      ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath("disc_jockey", name));
      Item item = factory.apply(new Properties().setId(key));
      return (Item)Registry.register(BuiltInRegistries.ITEM, key, item);
   }
}
