package semmiedev.disc_jockey.wax.net;

import io.netty.buffer.ByteBuf;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload.Type;
import net.minecraft.resources.Identifier;

public record WaxPlaySignal(UUID transferId, int totalChunks, int range, int refDistance, boolean loop, int loopDelay, int entityId, BlockPos blockPos)
   implements CustomPacketPayload {
   public static final Type<WaxPlaySignal> ID = new Type(Identifier.fromNamespaceAndPath("disc_jockey", "wax_play"));
   private static final StreamCodec<ByteBuf, UUID> UC = ByteBufCodecs.STRING_UTF8.map(UUID::fromString, UUID::toString);
   public static final StreamCodec<ByteBuf, WaxPlaySignal> CODEC = new StreamCodec<ByteBuf, WaxPlaySignal>() {
      public void encode(ByteBuf buf, WaxPlaySignal p) {
         WaxPlaySignal.UC.encode(buf, p.transferId);
         ByteBufCodecs.VAR_INT.encode(buf, p.totalChunks);
         ByteBufCodecs.VAR_INT.encode(buf, WaxPlaySignal.pack(p.range, p.refDistance));
         ByteBufCodecs.BOOL.encode(buf, p.loop);
         ByteBufCodecs.VAR_INT.encode(buf, p.loopDelay);
         ByteBufCodecs.VAR_INT.encode(buf, p.entityId);
         BlockPos.STREAM_CODEC.encode(buf, p.blockPos);
      }

      public WaxPlaySignal decode(ByteBuf buf) {
         UUID tid = (UUID)WaxPlaySignal.UC.decode(buf);
         int total = (Integer)ByteBufCodecs.VAR_INT.decode(buf);
         int pr = (Integer)ByteBufCodecs.VAR_INT.decode(buf);
         int range = pr >>> 8;
         int ref = pr & 0xFF;
         boolean loop = (Boolean)ByteBufCodecs.BOOL.decode(buf);
         int ld = (Integer)ByteBufCodecs.VAR_INT.decode(buf);
         int eid = (Integer)ByteBufCodecs.VAR_INT.decode(buf);
         BlockPos bp = (BlockPos)BlockPos.STREAM_CODEC.decode(buf);
         return new WaxPlaySignal(tid, total, range, ref, loop, ld, eid, bp);
      }
   };

   private static int pack(int range, int ref) {
      return range << 8 | ref & 0xFF;
   }

   public Type<? extends CustomPacketPayload> type() {
      return ID;
   }
}
