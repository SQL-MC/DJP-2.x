package semmiedev.disc_jockey.wax.mixin;

import semmiedev.disc_jockey.wax.core.WaxWrittenDisc;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.JukeboxBlock;
import net.minecraft.world.level.block.entity.JukeboxBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(JukeboxBlock.class)
public class WaxJukeboxSignalMixin {
   @Inject(method = "getAnalogOutputSignal", at = @At("HEAD"), cancellable = true)
   private void customDiscOutput(BlockState state, Level level, BlockPos pos, Direction direction, CallbackInfoReturnable<Integer> cir) {
      if (!semmiedev.disc_jockey.wax.core.WaxToggle.isEnabled()) return;
      if (level.getBlockEntity(pos) instanceof JukeboxBlockEntity jukebox) {
         ItemStack stack = jukebox.getTheItem();
         if (stack.getItem() instanceof WaxWrittenDisc) {
            cir.setReturnValue(WaxWrittenDisc.getRedstonePower(stack));
         } else if (stack.isEmpty()) {
            cir.setReturnValue(0);
         }
      }
   }
}
