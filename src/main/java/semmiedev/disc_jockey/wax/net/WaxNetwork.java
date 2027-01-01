package semmiedev.disc_jockey.wax.net;

import semmiedev.disc_jockey.wax.audio.WaxPlayer;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/** DJ_264_NEO: real NeoForge payload registration on the mod bus. */
public class WaxNetwork {
    private static boolean typesReady;

    public static void ensureTypes() {
        if (typesReady) return;
        typesReady = true;
    }
    public static void register() { ensureTypes(); }
    public static void registerClient() { ensureTypes(); }

    public static void onRegisterPayloads(RegisterPayloadHandlersEvent e) {
        PayloadRegistrar reg = e.registrar("1");
        reg.playToServer(WaxUploadChunk.ID, WaxUploadChunk.CODEC, WaxUploadChunk::receive);
        reg.playToServer(WaxImportDone.ID, WaxImportDone.CODEC, WaxImportDone::receive);
        reg.playToServer(WaxVanillaRequest.ID, WaxVanillaRequest.CODEC, WaxVanillaRequest::receive);
        reg.playToClient(WaxPlaySignal.ID, WaxPlaySignal.CODEC,
            (p, ctx) -> ctx.enqueueWork(() -> WaxPlayer.prepare(
                p.transferId(), p.totalChunks(), p.range(), p.refDistance(),
                p.loop(), p.loopDelay(), p.entityId(), p.blockPos())));
        reg.playToClient(WaxChunkSignal.ID, WaxChunkSignal.CODEC,
            (p, ctx) -> ctx.enqueueWork(() -> WaxPlayer.feedChunk(p.transferId(), p.index(), p.data())));
        reg.playToClient(WaxStopSignal.ID, WaxStopSignal.CODEC,
            (p, ctx) -> ctx.enqueueWork(() -> stopDisc(p)));
    }

    private static void stopDisc(WaxStopSignal payload) {
        semmiedev.disc_jockey.wax.audio.WaxVanillaPlay.stopAt(payload.blockPos());
        semmiedev.disc_jockey.wax.audio.WaxNbsBridge.stop();
        if (payload.entityId() >= 0) WaxPlayer.stopEntity(payload.entityId());
        else WaxPlayer.stopBlock(payload.blockPos());
    }
}
