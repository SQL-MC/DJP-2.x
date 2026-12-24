package semmiedev.disc_jockey.wax.net;

import io.netty.buffer.ByteBuf;
import java.util.UUID;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.Context;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload.Type;
import net.minecraft.resources.Identifier;

public record WaxUploadChunk(UUID transferId, int index, int total, byte[] data) implements CustomPacketPayload {
   public static final Type<WaxUploadChunk> ID = new Type(Identifier.fromNamespaceAndPath("disc_jockey", "wax_upload_chunk"));
   private static final StreamCodec<ByteBuf, UUID> UUID_CODEC = ByteBufCodecs.STRING_UTF8.map(UUID::fromString, UUID::toString);
   public static final StreamCodec<ByteBuf, WaxUploadChunk> CODEC = StreamCodec.composite(
      UUID_CODEC,
      WaxUploadChunk::transferId,
      ByteBufCodecs.VAR_INT,
      WaxUploadChunk::index,
      ByteBufCodecs.VAR_INT,
      WaxUploadChunk::total,
      ByteBufCodecs.BYTE_ARRAY,
      WaxUploadChunk::data,
      WaxUploadChunk::new
   );

   public Type<? extends CustomPacketPayload> type() {
      return ID;
   }

   public static void receive(WaxUploadChunk payload, Context context) {
      WaxTransferBuffer.accept(payload.transferId(), payload.index(), payload.total(), payload.data());
   }
}
