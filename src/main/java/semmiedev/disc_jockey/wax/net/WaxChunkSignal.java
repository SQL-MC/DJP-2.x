package semmiedev.disc_jockey.wax.net;

import io.netty.buffer.ByteBuf;
import java.util.UUID;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload.Type;
import net.minecraft.resources.Identifier;

public record WaxChunkSignal(UUID transferId, int index, byte[] data) implements CustomPacketPayload {
   public static final Type<WaxChunkSignal> ID = new Type(Identifier.fromNamespaceAndPath("disc_jockey", "play_disc_chunk"));
   private static final StreamCodec<ByteBuf, UUID> UC = ByteBufCodecs.STRING_UTF8.map(UUID::fromString, UUID::toString);
   public static final StreamCodec<ByteBuf, WaxChunkSignal> CODEC = StreamCodec.composite(
      UC,
      WaxChunkSignal::transferId,
      ByteBufCodecs.VAR_INT,
      WaxChunkSignal::index,
      ByteBufCodecs.BYTE_ARRAY,
      WaxChunkSignal::data,
      WaxChunkSignal::new
   );

   public Type<? extends CustomPacketPayload> type() {
      return ID;
   }
}
