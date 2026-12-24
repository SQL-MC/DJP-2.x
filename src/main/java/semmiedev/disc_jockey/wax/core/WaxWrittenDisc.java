package semmiedev.disc_jockey.wax.core;

import java.util.Random;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.Item.Properties;
import net.minecraft.world.item.Item.TooltipContext;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.TooltipDisplay;

public class WaxWrittenDisc extends Item {
   public static final int DEFAULT_RANGE = 64;
   public static final int DEFAULT_REF = 16;
   private static final Random RNG = new Random();

   public WaxWrittenDisc(Properties properties) {
      super(properties);
   }

   public static ItemStack create(Item writtenDiscItem, String discId, String songName, int color, int range, int refDistance, boolean loop, int loopDelay) {
      ItemStack stack = new ItemStack(writtenDiscItem);
      CompoundTag nbt = new CompoundTag();
      nbt.putString("discId", discId);
      nbt.putString("songName", songName);
      nbt.putInt("color", color);
      nbt.putInt("range", range);
      nbt.putInt("refDistance", refDistance);
      nbt.putBoolean("loop", loop);
      nbt.putInt("loopDelay", loopDelay);
      nbt.putInt("redstone", RNG.nextInt(16));
      stack.set(DataComponents.CUSTOM_DATA, CustomData.of(nbt));
      return stack;
   }

   private static CompoundTag data(ItemStack stack) {
      CustomData c = (CustomData)stack.get(DataComponents.CUSTOM_DATA);
      return c != null ? c.copyTag() : null;
   }

   public static String getDiscId(ItemStack stack) {
      CompoundTag nbt = data(stack);
      return nbt == null ? null : nbt.getStringOr("discId", "");
   }

   public static String getSongName(ItemStack stack) {
      CompoundTag nbt = data(stack);
      return nbt != null ? nbt.getStringOr("songName", "") : "";
   }

   public static int getColor(ItemStack stack) {
      CompoundTag nbt = data(stack);
      return nbt != null ? nbt.getIntOr("color", -7829368) : -7829368;
   }

   public static int getRange(ItemStack stack) {
      CompoundTag nbt = data(stack);
      return nbt != null ? nbt.getIntOr("range", 64) : 64;
   }

   public static int getRefDistance(ItemStack stack) {
      CompoundTag nbt = data(stack);
      return nbt != null ? nbt.getIntOr("refDistance", 16) : 16;
   }

   public static boolean getLoop(ItemStack stack) {
      CompoundTag nbt = data(stack);
      return nbt != null && nbt.getBooleanOr("loop", false);
   }

   public static int getLoopDelay(ItemStack stack) {
      CompoundTag nbt = data(stack);
      return nbt != null ? nbt.getIntOr("loopDelay", 0) : 0;
   }

   public static int getRedstonePower(ItemStack stack) {
      CompoundTag nbt = data(stack);
      if (nbt == null) {
         return 0;
      }

      if (nbt.contains("redstone")) {
         return Math.floorMod(nbt.getIntOr("redstone", 0), 16);
      }

      String id = nbt.getStringOr("discId", "");
      return !id.isEmpty() ? Math.floorMod(id.hashCode(), 16) : 0;
   }

   public Component getName(ItemStack stack) {
      String name = getSongName(stack);
      return (Component)(name.isEmpty() ? super.getName(stack) : Component.literal(name).withStyle(ChatFormatting.AQUA));
   }

   public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay displayComponent, Consumer<Component> textConsumer, TooltipFlag type) {
      String id = getDiscId(stack);
      if (id != null && !id.isEmpty()) {
         textConsumer.accept(Component.literal("id:" + id).withStyle(ChatFormatting.DARK_GRAY));
      }

      textConsumer.accept(
         Component.translatable("tooltip.wax.written_disc.signal", new Object[]{getRedstonePower(stack)}).withStyle(ChatFormatting.DARK_GRAY)
      );
   }
}
