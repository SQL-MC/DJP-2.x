package semmiedev.disc_jockey.wax.net;

import semmiedev.disc_jockey.wax.audio.WaxPlayer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.StartTick;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;

public class WaxNetwork {
    private static boolean typesReady;

    /** payload 类型注册与总开关无关: 两个环境任一入口先跑到都补一次, 幂等. */
    public static void ensureTypes() {
        if (typesReady) return;
        typesReady = true;
        PayloadTypeRegistry.serverboundPlay().register(WaxUploadChunk.ID, WaxUploadChunk.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(WaxImportDone.ID, WaxImportDone.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(WaxVanillaRequest.ID, WaxVanillaRequest.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(WaxPlaySignal.ID, WaxPlaySignal.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(WaxChunkSignal.ID, WaxChunkSignal.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(WaxStopSignal.ID, WaxStopSignal.CODEC);
    }

    public static void register() {
        ensureTypes();
  
        ServerPlayNetworking.registerGlobalReceiver(WaxUploadChunk.ID, WaxUploadChunk::receive);
        ServerPlayNetworking.registerGlobalReceiver(WaxImportDone.ID, WaxImportDone::receive);
        ServerPlayNetworking.registerGlobalReceiver(WaxVanillaRequest.ID, WaxVanillaRequest::receive);
        ServerTickEvents.START_SERVER_TICK.register((StartTick)server -> WaxTransferBuffer.cleanExpired());
        ServerTickEvents.END_SERVER_TICK.register((net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.EndTick)server -> WaxVanillaRequest.tick(server));
    }

    public static void registerClient() {
        ensureTypes();
  
        ClientPlayNetworking.registerGlobalReceiver(
           WaxPlaySignal.ID,
           (payload, ctx) -> ctx.client().execute(
              () -> WaxPlayer.prepare(
                 payload.transferId(), payload.totalChunks(), payload.range(), payload.refDistance(),
                 payload.loop(), payload.loopDelay(), payload.entityId(), payload.blockPos()
              )
           )
        );
        ClientPlayNetworking.registerGlobalReceiver(
           WaxChunkSignal.ID,
           (payload, ctx) -> ctx.client().execute(() -> WaxPlayer.feedChunk(payload.transferId(), payload.index(), payload.data()))
        );
        ClientPlayNetworking.registerGlobalReceiver(WaxStopSignal.ID, (payload, ctx) -> ctx.client().execute(() -> stopDisc(payload)));
    }

    private static void stopDisc(WaxStopSignal payload) {
        semmiedev.disc_jockey.wax.audio.WaxVanillaPlay.stopAt(payload.blockPos());
        semmiedev.disc_jockey.wax.audio.WaxNbsBridge.stop();
        if (payload.entityId() >= 0) {
            WaxPlayer.stopEntity(payload.entityId());
        } else {
            WaxPlayer.stopBlock(payload.blockPos());
        }
    }
}