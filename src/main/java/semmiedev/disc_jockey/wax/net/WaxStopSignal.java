package semmiedev.disc_jockey.wax.net;

import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload.Type;
import net.minecraft.resources.Identifier;

public record WaxStopSignal(int entityId, BlockPos blockPos) implements CustomPacketPayload {
   public static final Type<WaxStopSignal> ID = new Type(Identifier.fromNamespaceAndPath("disc_jockey", "wax_stop"));
   public static final StreamCodec<ByteBuf, WaxStopSignal> CODEC = StreamCodec.composite(
      ByteBufCodecs.VAR_INT, WaxStopSignal::entityId, BlockPos.STREAM_CODEC, WaxStopSignal::blockPos, WaxStopSignal::new
   );

   public Type<? extends CustomPacketPayload> type() {
      return ID;
   }
}
