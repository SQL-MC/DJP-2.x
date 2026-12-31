package semmiedev.disc_jockey.wax.mixin;

import semmiedev.disc_jockey.wax.audio.WaxTracker;
import semmiedev.disc_jockey.wax.core.WaxWrittenDisc;
import semmiedev.disc_jockey.wax.core.WaxDiscVault;
import semmiedev.disc_jockey.wax.net.WaxChunkSignal;
import semmiedev.disc_jockey.wax.net.WaxDispatch;
import semmiedev.disc_jockey.wax.net.WaxPlaySignal;
import semmiedev.disc_jockey.wax.net.WaxStopSignal;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.JukeboxBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(JukeboxBlockEntity.class)
public class WaxJukeboxPlayMixin {
private static final org.slf4j.Logger WAX_LOG = org.slf4j.LoggerFactory.getLogger("disc_jockey");
   private static final int CHUNK_SIZE = 1048576;

   @Inject(method = "setTheItem", at = @At("TAIL"))
   private void onSetDisc(ItemStack stack, CallbackInfo ci) {
      if (!semmiedev.disc_jockey.wax.core.WaxToggle.isEnabled()) return;
      JukeboxBlockEntity self = (JukeboxBlockEntity)(Object)this;
WAX_LOG.info("[wax] probe setTheItem item={} empty={} level={}", stack.getItem(), stack.isEmpty(), self.getLevel());
      if (self.getLevel() instanceof ServerLevel level) {
         BlockPos var21 = self.getBlockPos();
         if (stack.getItem() instanceof WaxWrittenDisc) {
            String discId = WaxWrittenDisc.getDiscId(stack);
            if (discId == null || discId.isEmpty()) {
WAX_LOG.warn("[wax] probe no discId on wax disc");
               return;
            }

            byte[] data = WaxDiscVault.load(level.getServer(), discId);
            if (data.length == 0) {
WAX_LOG.warn("[wax] probe vault EMPTY for {}", discId);
               return;
            }

            int range = WaxWrittenDisc.getRange(stack);
            int ref = WaxWrittenDisc.getRefDistance(stack);
            boolean loop = WaxWrittenDisc.getLoop(stack);
            int loopDelay = WaxWrittenDisc.getLoopDelay(stack);
            UUID transferId = UUID.randomUUID();
            int total = (int)Math.ceil(data.length / 1048576.0);
            List<ServerPlayer> players = level.players();

            for (ServerPlayer p : players) {
               semmiedev.disc_jockey.wax.net.WaxNetBridge.toPlayer(p, new WaxPlaySignal(transferId, total, range, ref, loop, loopDelay, -1, var21));
            }

         WaxDispatch.enqueue(transferId, players, data, total);
WAX_LOG.info("[wax] probe enqueued transfer={} total={} players={} bytes={}", transferId, total, players.size(), data.length);
         }

         if (!stack.isEmpty()) {
            WaxTracker.markPlaying(level, var21, stack);
         }
      }
   }

   @Inject(method = "popOutTheItem", at = @At("HEAD"))
   private void onDropRecord(CallbackInfo ci) {
      if (!semmiedev.disc_jockey.wax.core.WaxToggle.isEnabled()) return;
      JukeboxBlockEntity self = (JukeboxBlockEntity)(Object)this;
      if (self.getLevel() instanceof ServerLevel level) {
         BlockPos var8 = self.getBlockPos();
         ItemStack recordStack = self.getTheItem();
         if (recordStack.getItem() instanceof WaxWrittenDisc) {
            for (ServerPlayer p : level.players()) {
               semmiedev.disc_jockey.wax.net.WaxNetBridge.toPlayer(p, new WaxStopSignal(-1, var8));
            }
         }

         if (!recordStack.isEmpty()) {
            WaxTracker.markStopped(var8);
         }
      }
   }

   @Inject(method = "popOutTheItem", at = @At("TAIL"))
   private void onDropRecordTail(CallbackInfo ci) {
      if (!semmiedev.disc_jockey.wax.core.WaxToggle.isEnabled()) return;
      JukeboxBlockEntity self = (JukeboxBlockEntity)(Object)this;
      if (self.getLevel() instanceof ServerLevel level) {
         level.updateNeighbourForOutputSignal(self.getBlockPos(), level.getBlockState(self.getBlockPos()).getBlock());
      }
   }
}
