package semmiedev.disc_jockey;

import net.minecraft.world.item.component.SwingAnimation;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.block.state.properties.NoteBlockInstrument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Random;

public class SongPlayer implements ClientTickEvents.StartLevelTick {

    private static boolean warned;
    public boolean running;
    public Song song;

    private int index;
    private double tick;
    private long lastPlaybackTickAt = Util.TIMESTAMP_UNINITIALIZED;
    private Thread playbackThread = null;
    public long playbackLoopDelay = 5;
    public float speed = 1.0f;
    public boolean didSongReachEnd = false;
    public boolean loopSong = false;
    public boolean autoPlay = false;
    public boolean shuffle = false;
    public boolean paused = false;
    private long sleepEndTimeMs = -1;
    private final RateLimiter rateLimiter = new RateLimiter();
    public final Tuner tuner = new Tuner();

    public int transpose = 0;
    public final ArrayList<Song> shuffleQueue = new ArrayList<>();

    
    public int applyTranspose(int rawNoteId) {
        return NoteClamper.applyTranspose(rawNoteId, this.transpose);
    }

    public SongPlayer() {
        Main.TICK_LISTENERS.add(this);
    }

    public synchronized void startPlaybackThread() {
        if (Main.config.disableAsyncPlayback) {
            playbackThread = null;
            return;
        }
        this.playbackThread = new Thread(() -> {
            Thread ownThread = this.playbackThread;
            while (ownThread == this.playbackThread) {
                try { Thread.sleep(playbackLoopDelay); } catch (InterruptedException ignored) {}
                tickPlayback();
            }
        });
        this.playbackThread.start();
    }

    public synchronized void stopPlaybackThread() {
        this.playbackThread = null;
    }

    public synchronized void start(Song song) {
        semmiedev.disc_jockey.gui.screen.DiscJockeyScreen.djYieldGlobal(); // DJ_YIELD_LOCAL

        // DJ_MODE_GUARD: 按钮/双击列表/命令/续播 统一模式检查
        try {
            net.minecraft.client.Minecraft djMc = net.minecraft.client.Minecraft.getInstance();
            if (djMc != null && djMc.gameMode != null && djMc.gameMode.getPlayerMode() != null
                    && djMc.gameMode.getPlayerMode() != net.minecraft.world.level.GameType.SURVIVAL) {
                djMc.gui.chatListener().handleSystemMessage(
                        net.minecraft.network.chat.Component.translatable(Main.MOD_ID + ".player.invalid_game_mode",
                                djMc.gameMode.getPlayerMode().getLongDisplayName())
                                .withStyle(net.minecraft.ChatFormatting.RED), false);
                return;
            }
        } catch (Throwable ignored) {}

        if (!Main.config.hideWarning && !warned) {
            Minecraft.getInstance().gui.chatListener().handleSystemMessage(
                    Component.translatable("disc_jockey.warning").withStyle(ChatFormatting.BOLD, ChatFormatting.RED), false);
            warned = true;
            return;
        }
        if (running) stop();

        
        Main.PREVIEWER.stop();

        tick = 0;
        index = 0;
        this.song = song;

        
        if (song != null) {
            NoteClamper.clearFoldedNotes(song);
            NoteClamper.buildFoldedNotes(song, this.transpose);
        }

        if (this.playbackThread == null) startPlaybackThread();
        running = true;
        paused = false;
        shuffleQueue.clear();
        rateLimiter.reset();
        tuner.reset();
        didSongReachEnd = false;
    }

    public synchronized void stop() {
        stopPlaybackThread();
        running = false;
        paused = false;
        sleepEndTimeMs = -1;
        shuffleQueue.clear();
        index = 0;
        tick = 0;
        rateLimiter.reset();
        tuner.reset();
        didSongReachEnd = false;
    }

    public void togglePause() {
        if (!running) return;
        paused = !paused;
        if (paused) {
            lastPlaybackTickAt = Util.TIMESTAMP_UNINITIALIZED;
        }
    }

    public void setSleepTimer(int minutes) {
        if (minutes <= 0) {
            sleepEndTimeMs = -1;
            return;
        }
        sleepEndTimeMs = System.currentTimeMillis() + minutes * 60L * 1000L;
        Main.LOGGER.info("Sleep timer set: " + minutes + " min");
    }

    private void checkSleepTimer() {
        if (sleepEndTimeMs > 0 && System.currentTimeMillis() >= sleepEndTimeMs) {
            Main.LOGGER.info("Sleep timer triggered — stopping");
            stop();
            Minecraft.getInstance().gui.chatListener().handleSystemMessage(
                    Component.translatable("disc_jockey.lit.2567cc7e8e"), false);
            sleepEndTimeMs = -1;
        }
    }

    
    private long getNote(int idx) {
        if (song == null) return 0L;
        if (NoteClamper.hasFoldedNotes(song)) {
            return song.foldedNotes[idx];
        }
        return song.notes[idx];
    }


    
    private void playCustomInstrument(int instrumentId, int noteId) {
        if (song == null) return;
        Song.CustomInstrument ci = song.customInstrumentOf(instrumentId);
        if (ci == null || ci.file == null || ci.file.isEmpty()) return;

        Object ev = resolveSoundEvent(ci.file);
        if (!(ev instanceof net.minecraft.sounds.SoundEvent)) return;

        float pitch = (ci.press == 1)
                ? 1.0f
                : (float) Math.pow(2.0D, (noteId - 45) / 12.0D);

        try {
            Minecraft mc = Minecraft.getInstance();
            mc.getSoundManager().play(
                    net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(
                            (net.minecraft.sounds.SoundEvent) ev, pitch));
        } catch (Throwable ignored) { }
    }

    
    private static Object resolveSoundEvent(String soundId) {
        try {
            net.minecraft.resources.Identifier id = net.minecraft.resources.Identifier.parse(soundId);
            Class<?> regCls = Class.forName("net.minecraft.core.registries.BuiltInRegistries");
            Object reg = regCls.getField("SOUND_EVENT").get(null);
            for (java.lang.reflect.Method m : reg.getClass().getMethods()) {
                if (m.getName() == null || !m.getName().equals("get")) continue;
                if (m.getParameterCount() != 1) continue;
                if (!m.getParameterTypes()[0].isAssignableFrom(id.getClass())) continue;
                Object r = m.invoke(reg, id);
                for (int d = 0; d < 4 && r != null; d++) {
                    if (r instanceof java.util.Optional) {
                        r = ((java.util.Optional<?>) r).orElse(null);
                        continue;
                    }
                    Object v = tryUnwrap(r);
                    if (v == r) break;
                    r = v;
                }
                if (r instanceof net.minecraft.sounds.SoundEvent) return r;
            }
        } catch (Throwable ignored) { }
        return null;
    }

    private static Object tryUnwrap(Object o) {
        for (String mn : new String[]{"value", "get", "valueOrThrow"}) {
            try {
                java.lang.reflect.Method m = o.getClass().getMethod(mn);
                Object v = m.invoke(o);
                if (v != null) return v;
            } catch (Throwable ignored) { }
        }
        return o;
    }

    
    private @Nullable BlockPos findNoteBlock(byte instrumentId, int noteId) {
        int version = (song != null) ? (song.formatVersion & 0xFF) : 4;
        NoteBlockInstrument resolvedInstrument = Note.fromNbs(version, instrumentId & 0xFF);
        var instrumentMap = tuner.getNoteBlocks().get(resolvedInstrument);
        if (instrumentMap == null) return null;
        return instrumentMap.get((byte) noteId);
    }

    public synchronized void tickPlayback() {
        if (!running) {
            lastPlaybackTickAt = Util.TIMESTAMP_UNINITIALIZED;
            rateLimiter.reset();
            return;
        }

        checkSleepTimer();

        if (paused) {
            return;
        }

        long previousPlaybackTickAt = lastPlaybackTickAt;
        lastPlaybackTickAt = Util.now();
        rateLimiter.tick();

        if (!tuner.isTuned()) return;

        while (running && !paused) {
            Minecraft client = Minecraft.getInstance();
            GameType gameMode = client.gameMode == null ? null : client.gameMode.getPlayerMode();
            if (gameMode == null || gameMode != GameType.SURVIVAL) {
                client.gui.chatListener().handleSystemMessage(
                        Component.translatable(Main.MOD_ID + ".player.invalid_game_mode",
                                        gameMode == null ? "unknown" : gameMode.getLongDisplayName())
                                .withStyle(ChatFormatting.RED), false);
                stop();
                return;
            }

            long note = getNote(index);

            if ((short) note > Math.round(tick)) break;

            
            byte instrumentId = (byte) (note >> Note.INSTRUMENT_SHIFT);
            int transposedNoteId = (int) (note >> Note.NOTE_SHIFT) & 0xFF;

            
            
            byte vcSp = (song != null && song.vanillaInstrumentCount > 0)
                    ? song.vanillaInstrumentCount : (byte) 20;
            if (Note.isCustom(vcSp & 0xFF, instrumentId & 0xFF)) {
                playCustomInstrument(instrumentId & 0xFF, transposedNoteId);
                index++;
                continue;
            }


            
            BlockPos blockPos = findNoteBlock(instrumentId, transposedNoteId);
         semmiedev.disc_jockey.wax.audio.WaxSongPlayerHook.note(instrumentId, transposedNoteId);

            
            if (blockPos == null && transposedNoteId >= 12) {
                blockPos = findNoteBlock(instrumentId, transposedNoteId - 12);
            }

            
            if (blockPos == null && transposedNoteId <= 12) {
                blockPos = findNoteBlock(instrumentId, transposedNoteId + 12);
            }

            
            if (blockPos == null) {
                int folded = ((transposedNoteId % 25) + 25) % 25;
                if (folded != transposedNoteId) {
                    blockPos = findNoteBlock(instrumentId, folded);
                }
            }

            
            if (blockPos == null) {
                index++;
                continue;
            }

            if (!Util.canInteractWith(client.player, blockPos)) {
                stop();
                client.gui.chatListener().handleSystemMessage(
                        Component.translatable(Main.MOD_ID + ".player.too_far").withStyle(ChatFormatting.RED), false);
                return;
            }

            
            int originalNoteId = (int) (song.notes[index] >> Note.NOTE_SHIFT) & 0xFF;
            Main.SPECTRUM.onNotePlayed(instrumentId & 0xFF, originalNoteId);

            Vec3 unit = Vec3.upFromBottomCenterOf(blockPos, 0.5)
                    .subtract(client.player.getEyePosition()).normalize();

            if (rateLimiter.canSendLookPacket() && PacketThrottle.canSend() && PacketThrottle.canSendInterval()) {
                client.getConnection().send(new ServerboundMovePlayerPacket.Rot(
                        Mth.wrapDegrees((float) (Mth.atan2(unit.z, unit.x) * 57.2957763671875 - 90.0f)),
                        Mth.wrapDegrees((float) (-(Mth.atan2(unit.y, Math.sqrt(unit.x * unit.x + unit.z * unit.z)) * 57.2957763671875))),
                        client.player.onGround(), client.player.horizontalCollision));
                rateLimiter.onLookPacketSent();
            }

            if (rateLimiter.canSendAnyPacket() && PacketThrottle.canSend() && PacketThrottle.canSendInterval()) {
                client.player.connection.send(new ServerboundPlayerActionPacket(
                        ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK, blockPos, Direction.UP, 0));
                rateLimiter.onPacketSent();
            }

            if (rateLimiter.canSendCosmeticPacket() && PacketThrottle.canSend() && PacketThrottle.canSendInterval()) {
                client.player.connection.send(new ServerboundPlayerActionPacket(
                        ServerboundPlayerActionPacket.Action.ABORT_DESTROY_BLOCK, blockPos, Direction.UP, 0));
                rateLimiter.onPacketSent();
            }

            if (rateLimiter.canSendSwingPacket() && PacketThrottle.canSend() && PacketThrottle.canSendInterval()) {
                client.executeIfPossible(() -> client.player.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false));
                rateLimiter.onSwingPacketSent();
            }

            index++;
            if (index >= getNoteCount()) {
                stop();
                didSongReachEnd = true;

                if (autoPlay && !SongLoader.SONGS.isEmpty()) {
                    Song next = shuffle ? pickShuffleNext() : pickRandomNext();
                    if (next != null) {
                        Main.LOGGER.info("Auto-playing next song: " + next.displayName);
                        start(next);
                    }
                } else if (loopSong) {
                    start(song);
                }
                break;
            }
        }

        if (running && !paused) {
            long elapsedMs = (previousPlaybackTickAt != -1L && lastPlaybackTickAt != -1L)
                    ? lastPlaybackTickAt - previousPlaybackTickAt
                    : 16;
            tick += song.millisecondsToTicks(elapsedMs) * speed;
        }
    }

    private int getNoteCount() {
        if (NoteClamper.hasFoldedNotes(song)) {
            return song.foldedNotes.length;
        }
        return song.notes.length;
    }

    private Song pickRandomNext() {
        if (SongLoader.SONGS.size() == 1) return SongLoader.SONGS.get(0);
        ArrayList<Song> pool = new ArrayList<>(SongLoader.SONGS);
        pool.removeIf(s -> s == this.song);
        if (pool.isEmpty()) return null;
        return pool.get(new Random().nextInt(pool.size()));
    }

    private Song pickShuffleNext() {
        if (shuffleQueue.isEmpty()) {
            shuffleQueue.addAll(SongLoader.SONGS);
            shuffleQueue.removeIf(s -> s == this.song);
            if (shuffleQueue.isEmpty()) return null;
            Collections.shuffle(shuffleQueue, new Random());
        }
        return shuffleQueue.remove(0);
    }

    @Override
    public void onStartTick(ClientLevel world) {
        Minecraft client = Minecraft.getInstance();
        if (world == null || client.level == null || client.player == null) return;
        if (song == null || !running) return;

        // DJ_MODE_BLOCK: 非生存模式绝不调音/敲击音符盒 (ADVENTURE 也算非生存)
        try {
            net.minecraft.world.level.GameType djGm = client.gameMode == null ? null : client.gameMode.getPlayerMode();
            if (djGm != null && djGm != net.minecraft.world.level.GameType.SURVIVAL) {
                client.gui.chatListener().handleSystemMessage(
                        Component.translatable(Main.MOD_ID + ".player.invalid_game_mode", djGm.getLongDisplayName())
                                .withStyle(ChatFormatting.RED), false);
                stop();
                return;
            }
        } catch (Throwable ignored) {}
        tuner.cleanup();

        if (!tuner.isSongSelected()) {
            if (!tuner.selectSong(client, song)) {
                if (!tuner.getMissingInstrumentBlocks().isEmpty()) {
                    client.gui.chatListener().handleSystemMessage(
                            Component.translatable(Main.MOD_ID + ".player.invalid_note_blocks").withStyle(ChatFormatting.RED), false);
                    tuner.getMissingInstrumentBlocks().forEach((block, integer) ->
                            client.gui.chatListener().handleSystemMessage(
                                    Component.literal(block.getName().getString() + " × " + integer).withStyle(ChatFormatting.RED), false));
                    stop();
                    return;
                } else {
                    Main.LOGGER.error("Failed to select song to unknown / unexpected reason!");
                    client.gui.chatListener().handleSystemMessage(
                            Component.translatable(Main.MOD_ID + ".selectsong_fail_unknown").withStyle(ChatFormatting.RED), false);
                    stop();
                    return;
                }
            } else {
                Main.LOGGER.info("Selected song: " + song.displayName + " (" + song.fileName + ")");
            }
        }

        if (!tuner.isTuned()) {
            Tuner.TuningFail tuningFail = tuner.tickTuning(client);
            if (tuningFail == Tuner.TuningFail.MovedTooFarAway) {
                stop();
                client.gui.chatListener().handleSystemMessage(
                        Component.translatable(Main.MOD_ID + ".player.too_far").withStyle(ChatFormatting.RED), false);
                return;
            } else if (tuningFail != null) {
                stop();
                Main.LOGGER.error("Tuning song failed: " + tuningFail.name());
                client.gui.chatListener().handleSystemMessage(
                        Component.translatable(Main.MOD_ID + ".player.tuning_fail_other", tuningFail.name()).withStyle(ChatFormatting.RED), false);
                return;
            }
        }

        if (tuner.isTuned() && (playbackThread == null || !playbackThread.isAlive()) && running && Main.config.disableAsyncPlayback) {
            try {
                tickPlayback();
            } catch (Exception ex) {
                Main.LOGGER.error("Failed to tick playback synchronously!", ex);
                stop();
            }
        }
    }

    public void setSongElapsedSeconds(double seconds) {
        tick = song.millisecondsToTicks((long) seconds * 1000);
        index = 0;
        int count = getNoteCount();
        for (int i = 0; i < count; i++) {
            if ((short) getNote(i) >= Math.round(tick)) {
                index = i;
                break;
            }
        }
    }

    public double getSongElapsedSeconds() {
        if (song == null) return 0;
        return song.ticksToMilliseconds(tick) / 1000;
    }

    public int getIndex() {
        return index;
    }

    public float[] getSpectrumLevels(int bands) {
        float[] levels = new float[bands];
        return levels;
    }

    public Song getSong() {
        return song;
    }
}
