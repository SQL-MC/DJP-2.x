package semmiedev.disc_jockey.wax.audio;

import semmiedev.disc_jockey.wax.core.WaxWrittenDisc;
import java.util.HashMap;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.JukeboxPlayable;
import net.minecraft.world.item.JukeboxSong;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

public class WaxTracker {
   private static final Random RNG = new Random();
   private static final Map<BlockPos, WaxTracker.Timer> jukeboxes = new HashMap<>();

   public static void markPlaying(ServerLevel level, BlockPos pos, ItemStack stack) {
      int maxTicks = 6000;
      if (stack.getItem() instanceof WaxWrittenDisc) {
         if (WaxWrittenDisc.getLoop(stack)) {
            maxTicks = Integer.MAX_VALUE;
         }
      } else {
         JukeboxPlayable jp = (JukeboxPlayable)stack.get(DataComponents.JUKEBOX_PLAYABLE);
         if (jp != null) {
            maxTicks = ((JukeboxSong)jp.song().value()).lengthInTicks() + 20;
         }
      }

      jukeboxes.put(pos, new WaxTracker.Timer(cooldown(), maxTicks, level.dimension()));
   }

   public static void markStopped(BlockPos pos) {
      jukeboxes.remove(pos);
   }

   private static int cooldown() {
      return 10 + RNG.nextInt(31);
   }

   public static void tick(ServerLevel level) {
      ResourceKey<Level> dim = level.dimension();
      jukeboxes.entrySet().removeIf(e -> {
         WaxTracker.Timer t = e.getValue();
         if (t.dim != dim) {
            return false;
         }

         if (--t.total <= 0) {
            return true;
         }

         if (--t.cd <= 0) {
            spawnNotes(level, e.getKey().getX() + 0.5, e.getKey().getY() + 1.2, e.getKey().getZ() + 0.5);
            t.cd = cooldown();
         }

         return false;
      });
   }

   private static void spawnNotes(ServerLevel level, double x, double y, double z) {
      int n = 1 + RNG.nextInt(2);

      for (int i = 0; i < n; i++) {
         level.sendParticles(
            ParticleTypes.NOTE,
            x + (RNG.nextDouble() - 0.5) * 0.4,
            y + RNG.nextDouble() * 0.3,
            z + (RNG.nextDouble() - 0.5) * 0.4,
            0,
            RNG.nextInt(25) / 24.0,
            0.0,
            0.0,
            1.0
         );
      }
   }

   private static class Timer {
      int cd;
      int total;
      ResourceKey<Level> dim;

      Timer(int cd, int total, ResourceKey<Level> dim) {
         this.cd = cd;
         this.total = total;
         this.dim = dim;
      }
   }
}
