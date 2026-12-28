package semmiedev.disc_jockey.wax.mixin;

import semmiedev.disc_jockey.wax.core.WaxWrittenDisc;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.JukeboxBlock;
import net.minecraft.world.level.block.entity.JukeboxBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(JukeboxBlock.class)
public class WaxJukeboxAcceptMixin {
   @Inject(method = "useWithoutItem", at = @At("HEAD"), cancellable = true)
   private void acceptWrittenDisc(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit, CallbackInfoReturnable<InteractionResult> cir) {
      if (!semmiedev.disc_jockey.wax.core.WaxToggle.isEnabled()) return;
      if (!(Boolean)state.getValue(JukeboxBlock.HAS_RECORD)) {
         ItemStack stack = player.getItemInHand(InteractionHand.MAIN_HAND);
         if (stack.getItem() instanceof WaxWrittenDisc) {
            if (!level.isClientSide()) {
               JukeboxBlockEntity jukebox = (JukeboxBlockEntity)level.getBlockEntity(pos);
               if (jukebox != null) {
                  jukebox.setTheItem(stack.consumeAndReturn(1, player));
                  level.setBlock(pos, (BlockState)state.setValue(JukeboxBlock.HAS_RECORD, true), 3, 512);
                  cir.setReturnValue(InteractionResult.SUCCESS);
               }
            }
         }
      }
   }

   /** DJ_264: 26.4 splits item-use from useWithoutItem; hand-held right click arrives here. */
   @Inject(method = "useItemOn", at = @At("HEAD"), cancellable = true, require = 0)
   private void acceptWrittenDiscUseItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit, CallbackInfoReturnable<InteractionResult> cir) {
      if (!semmiedev.disc_jockey.wax.core.WaxToggle.isEnabled()) return;
      if (!(stack.getItem() instanceof WaxWrittenDisc)) return;
      if ((Boolean)state.getValue(JukeboxBlock.HAS_RECORD)) return;
      if (level.isClientSide()) {
         cir.setReturnValue(InteractionResult.SUCCESS);
         return;
      }
      JukeboxBlockEntity jukebox = (JukeboxBlockEntity)level.getBlockEntity(pos);
      if (jukebox == null) return;
      jukebox.setTheItem(stack.consumeAndReturn(1, player));
      level.setBlock(pos, (BlockState)state.setValue(JukeboxBlock.HAS_RECORD, true), 3, 512);
      cir.setReturnValue(InteractionResult.SUCCESS);
   }
}
