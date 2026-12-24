package semmiedev.disc_jockey.wax.net;

import semmiedev.disc_jockey.wax.core.WaxRegistry;
import semmiedev.disc_jockey.wax.core.WaxWrittenDisc;
import io.netty.buffer.ByteBuf;
import java.util.UUID;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.Context;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload.Type;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import semmiedev.disc_jockey.wax.core.WaxDiscVault;

public record WaxImportDone(UUID transferId, String songName, int range, int refDistance, String discId, boolean loop, int loopDelay)
   implements CustomPacketPayload {
   public static final Type<WaxImportDone> ID = new Type(Identifier.fromNamespaceAndPath("disc_jockey", "wax_import_done"));
   private static final StreamCodec<ByteBuf, UUID> UC = ByteBufCodecs.STRING_UTF8.map(UUID::fromString, UUID::toString);
   public static final StreamCodec<ByteBuf, WaxImportDone> CODEC = new StreamCodec<ByteBuf, WaxImportDone>() {
      public void encode(ByteBuf buf, WaxImportDone p) {
         WaxImportDone.UC.encode(buf, p.transferId);
         ByteBufCodecs.STRING_UTF8.encode(buf, p.songName);
         ByteBufCodecs.VAR_INT.encode(buf, p.range);
         ByteBufCodecs.VAR_INT.encode(buf, p.refDistance);
         ByteBufCodecs.STRING_UTF8.encode(buf, p.discId);
         ByteBufCodecs.BOOL.encode(buf, p.loop);
         ByteBufCodecs.VAR_INT.encode(buf, p.loopDelay);
      }

      public WaxImportDone decode(ByteBuf buf) {
         UUID tid = (UUID)WaxImportDone.UC.decode(buf);
         String name = (String)ByteBufCodecs.STRING_UTF8.decode(buf);
         int range = (Integer)ByteBufCodecs.VAR_INT.decode(buf);
         int ref = (Integer)ByteBufCodecs.VAR_INT.decode(buf);
         String did = (String)ByteBufCodecs.STRING_UTF8.decode(buf);
         boolean loop = (Boolean)ByteBufCodecs.BOOL.decode(buf);
         int ld = (Integer)ByteBufCodecs.VAR_INT.decode(buf);
         return new WaxImportDone(tid, name, range, ref, did, loop, ld);
      }
   };

   public Type<? extends CustomPacketPayload> type() {
      return ID;
   }

   public static void receive(WaxImportDone payload, Context context) {
      byte[] data = WaxTransferBuffer.assemble(payload.transferId());
      if (data == null) {
         context.player().sendSystemMessage(Component.translatable("message.wax.import.timeout").withStyle(ChatFormatting.RED), true);
      } else if (!WaxDiscVault.save(context.player().level().getServer(), payload.discId, data)) {
         context.player().sendSystemMessage(Component.translatable("message.wax.import.duplicate").withStyle(ChatFormatting.RED), true);
      } else {
         int color = 0xFF000000 | payload.discId.hashCode() & 16777215;
         int r = Math.min(payload.range, 256);
         int ref = Math.min(payload.refDistance, r);
         ItemStack written = WaxWrittenDisc.create(WaxRegistry.WRITTEN_DISC, payload.discId, payload.songName, color, r, ref, payload.loop, payload.loopDelay);
         context.player().setItemInHand(context.player().getUsedItemHand(), written);
         context.player().sendSystemMessage(Component.translatable("message.wax.import.success").withStyle(ChatFormatting.GREEN), true);
      }
   }
}
