package semmiedev.disc_jockey.wax.gui;

import com.mojang.serialization.MapCodec;
import semmiedev.disc_jockey.wax.core.WaxWrittenDisc;
import net.minecraft.client.color.item.ItemTintSource;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

public record WaxDiscTint() implements ItemTintSource {
   public static final MapCodec<WaxDiscTint> CODEC = MapCodec.unit(new WaxDiscTint());

   public int calculate(ItemStack stack, ClientLevel level, LivingEntity entity) {
      return WaxWrittenDisc.getColor(stack);
   }

   public MapCodec<? extends ItemTintSource> type() {
      return CODEC;
   }
}
