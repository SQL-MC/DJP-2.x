package semmiedev.disc_jockey.wax.audio;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.lwjgl.openal.AL10;
import org.lwjgl.openal.EXTEfx;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class WaxPlayer {
   private static final Logger LOGGER = LoggerFactory.getLogger("disc_jockey");
   private static final Map<Integer, WaxPlayer.ActiveTrack> entityPlayers = new HashMap<>();
   private static final Map<BlockPos, WaxPlayer.ActiveTrack> blockPlayers = new HashMap<>();
   private static final Map<UUID, WaxPlayer.PendingTransfer> pending = new HashMap<>();
   private static final Map<UUID, List<WaxPlayer.EarlyChunk>> early = new HashMap<>();
   private static Boolean efxOk;

   public static void prepare(UUID id, int total, int range, int refDistance, boolean loop, int loopDelay, int entityId, BlockPos blockPos) {
      WaxPlayer.PendingTransfer pt = new WaxPlayer.PendingTransfer(total, range, refDistance, loop, loopDelay, entityId, blockPos);
      pending.put(id, pt);
      List<WaxPlayer.EarlyChunk> ec = early.remove(id);
      if (ec != null) {
         for (WaxPlayer.EarlyChunk c : ec) {
            feed(pt, c.index, c.data);
         }
      }
   }

   public static void feedChunk(UUID id, int index, byte[] data) {
      WaxPlayer.PendingTransfer p = pending.get(id);
      if (p == null) {
         early.computeIfAbsent(id, k -> new ArrayList<>()).add(new WaxPlayer.EarlyChunk(index, data));
      } else {
         feed(p, index, data);
      }
   }

   private static void feed(WaxPlayer.PendingTransfer p, int index, byte[] data) {
      if (index >= 0 && index < p.chunks.length && p.chunks[index] == null) {
         p.chunks[index] = data;
         if (++p.received == p.chunks.length) {
            pending.values().remove(p);
            assembleAndPlay(p);
         }
      }
   }

   private static void assembleAndPlay(WaxPlayer.PendingTransfer p) {
      int total = 0;

      for (byte[] c : p.chunks) {
         total += c.length;
      }

      byte[] full = new byte[total];
      int off = 0;

      for (byte[] c : p.chunks) {
         System.arraycopy(c, 0, full, off, c.length);
         off += c.length;
      }

      play(p.entityId, p.blockPos, full, p.range, p.refDistance, p.loop, p.loopDelay);
   }

   /** DJ_263_BAGCUSTOM: 口袋袋客户端播放入口; 与 private play 同类, 混淆同步改名. */
   public static void playFromBag(int entityId, byte[] data, int range, int refDistance, boolean loop, int loopDelay) {
      play(entityId, null, data, range, refDistance, loop, loopDelay);
   }

   /** DJ_263_BAGCUSTOM: 切歌/取碟时停掉跟随玩家的 OpenAL 源. */
   public static void stopFromBag(int entityId) {
      if (entityId >= 0) stopEntity(entityId);
   }
   private static void play(int entityId, BlockPos blockPos, byte[] data, int range, int refDistance, boolean loop, int loopDelay) {
      if (entityId >= 0) {
         stopEntity(entityId);
      } else {
         stopBlock(blockPos);
      }

      if (WaxNbsBridge.hasMagic(data)) {
         net.minecraft.client.Minecraft.getInstance().execute(() -> WaxNbsBridge.play(WaxNbsBridge.unwrap(data), range, refDistance));
         return;
      }
      if (semmiedev.disc_jockey.wax.audio.WaxVanillaPlay.hasMagic(data)) {
         semmiedev.disc_jockey.wax.audio.WaxVanillaPlay.play(
            semmiedev.disc_jockey.wax.audio.WaxVanillaPlay.unwrap(data), blockPos, range, refDistance, loop, loopDelay);
         return;
      }            java.util.concurrent.CompletableFuture.supplyAsync(() -> WaxAudioDecoder.decode(data))
         .thenAccept(audio -> net.minecraft.client.Minecraft.getInstance().execute(() -> playDecoded(entityId, blockPos, audio, range, refDistance, loop, loopDelay, data.length)));
   }

   private static void playDecoded(int entityId, BlockPos blockPos, WaxAudioDecoder.DecodedAudio audio, int range, int refDistance, boolean loop, int loopDelay, int inputBytes) {
      if (audio == null) {
         LOGGER.warn("[custom_disc] 解码失败，丢弃：输入 {} 字节", inputBytes);
      } else {
         double expectedSecs = audio.pcm().length / ((double)audio.sampleRate() * audio.channels() * 2.0);
         LOGGER.info(
            "[custom_disc] 开始播放：输入 {} 字节 → PCM {} 字节 / {} 秒 ({} 声道 {} Hz)",
            new Object[]{inputBytes, audio.pcm().length, String.format("%.2f", expectedSecs), audio.channels(), audio.sampleRate()}
         );
         boolean isMono = audio.channels() == 1;
         int fmt = isMono ? 4353 : 4355;
         int buffer = AL10.alGenBuffers();
         ByteBuffer pcm = ByteBuffer.allocateDirect(audio.pcm().length);
         pcm.put(audio.pcm()).flip();
         AL10.alBufferData(buffer, fmt, pcm, audio.sampleRate());
         int alErr = AL10.alGetError();
         if (alErr != 0) {
            LOGGER.warn("[custom_disc] alBufferData 失败！PCM {} 字节，OpenAL 错误码 0x{} —— 音频将被截断", audio.pcm().length, Integer.toHexString(alErr));
         }

         int source = AL10.alGenSources();
         AL10.alSourcei(source, 4105, buffer);
         if (isMono) {
            AL10.alSourcef(source, 4129, 0.0F);
         }

         AL10.alSourcef(source, 4106, 1.0F);
         WaxPlayer.ActiveTrack track = new WaxPlayer.ActiveTrack(source, buffer, range, refDistance, isMono, loop, loopDelay, entityId, blockPos);
         track.expectedSecs = expectedSecs;
         track.startMs = System.currentTimeMillis();
         if (efxOk == null) {
            try {
               EXTEfx.alGenFilters();
               efxOk = true;
            } catch (Throwable ignored) {
               efxOk = false;
            }
         }

         if (efxOk) {
            int filter = EXTEfx.alGenFilters();
            EXTEfx.alFilteri(filter, 32769, 1);
            EXTEfx.alFilterf(filter, 1, 1.0F);
            EXTEfx.alFilterf(filter, 2, 0.09F);
            track.lowpassFilter = filter;
         }

         AL10.alSourcePlay(source);
         if (entityId >= 0) {
            entityPlayers.put(entityId, track);
         } else {
            blockPlayers.put(blockPos, track);
         }
      }
   }

   public static void stopBlock(BlockPos pos) {
      WaxPlayer.ActiveTrack t = blockPlayers.remove(pos);
      if (t != null) {
         cleanup(t);
      }
   }

   public static void stopEntity(int entityId) {
      WaxPlayer.ActiveTrack t = entityPlayers.remove(entityId);
      if (t != null) {
         cleanup(t);
      }
   }

   public static void stopAll() {
      for (WaxPlayer.ActiveTrack t : new ArrayList<>(entityPlayers.values())) {
         cleanup(t);
      }

      for (WaxPlayer.ActiveTrack t : new ArrayList<>(blockPlayers.values())) {
         cleanup(t);
      }

      entityPlayers.clear();
      blockPlayers.clear();
   }

   private static void cleanup(WaxPlayer.ActiveTrack t) {
      AL10.alSourceStop(t.source);
      if (t.lowpassFilter != 0) {
         EXTEfx.alDeleteFilters(t.lowpassFilter);
      }

      AL10.alDeleteSources(t.source);
      AL10.alDeleteBuffers(t.buffer);
   }

   public static void tick() {
      Minecraft client = Minecraft.getInstance();
      LocalPlayer player = client.player;
      if (player != null) {
         float baseVol = client.options.getSoundSourceVolume(SoundSource.RECORDS) * 0.3F;
         boolean inWater = player.isEyeInFluid(FluidTags.WATER);
         tickEntries(blockPlayers, baseVol, player, inWater, client);
         tickEntries(entityPlayers, baseVol, player, inWater, client);
      }
   }

   private static void tickEntries(Map<?, WaxPlayer.ActiveTrack> map, float baseVol, Player player, boolean inWater, Minecraft client) {
      map.entrySet()
         .removeIf(
            e -> {
               WaxPlayer.ActiveTrack t = e.getValue();
               float gain = baseVol;
               double sx;
               double sy;
               double sz;
               if (t.entityId >= 0 && client.level != null) {
                  Entity ent = client.level.getEntity(t.entityId);
                  if (ent == null) {
                     cleanup(t);
                     return true;
                  }

                  sx = ent.getX();
                  sy = ent.getY() + 0.5;
                  sz = ent.getZ();
               } else {
                  if (t.blockPos == null) {
                     return false;
                  }

                  sx = t.blockPos.getX() + 0.5;
                  sy = t.blockPos.getY() + 1;
                  sz = t.blockPos.getZ() + 0.5;
               }

               if (AL10.alGetSourcei(t.source, 4112) == 4116) {
                  if (!t.loop) {
                     double playedSecs = (System.currentTimeMillis() - t.startMs) / 1000.0;
                     double pct = t.expectedSecs > 0.0 ? playedSecs / t.expectedSecs * 100.0 : 0.0;
                     LOGGER.info(
                        "[custom_disc] 播放结束：实际 {} 秒 / 应播 {} 秒（{}%）",
                        new Object[]{String.format("%.2f", playedSecs), String.format("%.2f", t.expectedSecs), String.format("%.0f", pct)}
                     );
                     cleanup(t);
                     return true;
                  }

                  if (t.delayTicks > 0) {
                     t.delayTicks--;
                  } else {
                     t.delayTicks = t.loopDelay * 20;
                     AL10.alSourceRewind(t.source);
                     AL10.alSourcePlay(t.source);
                  }
               }

               if (t.mono) {
                  double dx = player.getX() - sx;
                  double dy = player.getY() - sy;
                  double dz = player.getZ() - sz;
                  double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
                  if (dist >= t.range) {
                     gain = 0.0F;
                  } else if (dist > t.refDistance) {
                     float pct = (float)((dist - t.refDistance) / (t.range - t.refDistance));
                     float factor = inWater ? (1.0F - pct) * (1.0F - pct) : 1.0F - pct;
                     gain *= factor;
                  }
               }

               AL10.alSourcef(t.source, 4106, gain);
               if (t.mono) {
                  AL10.alSource3f(t.source, 4100, (float)sx, (float)sy, (float)sz);
               }

               if (t.lowpassFilter != 0) {
                  if (inWater && !t.underwater) {
                     AL10.alSourcei(t.source, 131077, t.lowpassFilter);
                     t.underwater = true;
                  } else if (!inWater && t.underwater) {
                     AL10.alSourcei(t.source, 131077, 0);
                     t.underwater = false;
                  }
               }

               return false;
            }
         );
   }

   private static class ActiveTrack {
      int source;
      int buffer;
      int range;
      int refDistance;
      int lowpassFilter;
      int entityId;
      int loopDelay;
      int delayTicks;
      boolean mono;
      boolean loop;
      boolean underwater;
      BlockPos blockPos;
      double expectedSecs;
      long startMs;

      ActiveTrack(int s, int b, int r, int rd, boolean m, boolean l, int ld, int eid, BlockPos bp) {
         this.source = s;
         this.buffer = b;
         this.range = r;
         this.refDistance = rd;
         this.mono = m;
         this.loop = l;
         this.loopDelay = ld;
         this.delayTicks = ld * 20;
         this.entityId = eid;
         this.blockPos = bp;
      }
   }

   private record EarlyChunk(int index, byte[] data) {
   }

   private static class PendingTransfer {
      final byte[][] chunks;
      int received;
      int range;
      int refDistance;
      boolean loop;
      int loopDelay;
      int entityId;
      BlockPos blockPos;

      PendingTransfer(int total, int range, int ref, boolean loop, int loopDelay, int entityId, BlockPos blockPos) {
         this.chunks = new byte[total][];
         this.range = range;
         this.refDistance = ref;
         this.loop = loop;
         this.loopDelay = loopDelay;
         this.entityId = entityId;
         this.blockPos = blockPos;
      }
   }
}
