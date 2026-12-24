package semmiedev.disc_jockey.wax.audio;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 原版唱片 / 游戏 BGM 刻录链:
 * WAXVAN01 标记字节复用现有上传 -> WaxDiscVault -> written_disc -> 唱片机链路.
 * 仅在放唱片机触发 WaxPlayer.play 的分流时启用, 在唱片机位置发范围性原版音效, 不走 OpenAL.
 */
public final class WaxVanillaPlay {
    private static final byte[] MAGIC = new byte[]{'W','A','X','V','A','N','0','1'};
    private static final Logger LOG = LoggerFactory.getLogger("disc_jockey");
    private static final List<Track> TRACKS = new ArrayList<>();
    private static int clock;

    private WaxVanillaPlay() {}

    public static boolean hasMagic(byte[] d) {
        if (d == null || d.length < MAGIC.length) return false;
        for (int i = 0; i < MAGIC.length; i++) { if (d[i] != MAGIC[i]) return false; }
        return true;
    }

    public static byte[] wrap(String songId) {
        byte[] id = songId.getBytes(StandardCharsets.UTF_8);
        byte[] out = new byte[MAGIC.length + id.length];
        System.arraycopy(MAGIC, 0, out, 0, MAGIC.length);
        System.arraycopy(id, 0, out, MAGIC.length, id.length);
        return out;
    }

    public static String unwrap(byte[] d) {
        return new String(Arrays.copyOfRange(d, MAGIC.length, d.length), StandardCharsets.UTF_8);
    }

    /** DJ_263_BGMFIX: 由 WaxPlayer.play 的 Vanilla 分支调用; 立即发声一次, 不依赖 WaxClient tick 驱动. */
    public static void play(String songId, BlockPos pos, int range, int ref, boolean loop, int loopDelay) {
        TRACKS.removeIf(t -> t.pos.equals(pos));
        Track t = new Track(songId, pos, Math.max(1, range), Math.max(1, Math.min(ref, range)), loop, loopDelay);
        TRACKS.add(t);
        LOG.info("[wax] vanilla burn playing: {} at {} range={} ref={} loop={}", songId, pos, range, ref, loop);
        try {
            ClientLevel lv = Minecraft.getInstance().level;
            if (lv != null) {
                fire(lv, t);
                t.nextTick = clock + 1200 + t.loopDelay * 20;
                LOG.info("[wax] vanilla burn immediate fire: {}", songId);
            } else { LOG.warn("[wax] vanilla burn: no ClientLevel at play time"); }
        } catch (Throwable th) { LOG.warn("[wax] vanilla burn immediate fire failed", th); }
    }

    /** 取出唱片 / 换碟时由 WaxNetwork.stopDisc 调用: 移除音轨并停掉已发声实例. */
    public static void stopAt(BlockPos pos) {
        List<Track> removed = new ArrayList<>();
        if (pos != null) {
            for (Track t : new ArrayList<>(TRACKS)) { if (t.pos.equals(pos)) removed.add(t); }
        }
        // stop 信号未带坐标或坐标不匹配时兜底全停: TRACKS 里只有刻录 BGM, 不含原版唱片物品.
        if (removed.isEmpty()) removed.addAll(new ArrayList<>(TRACKS));
        TRACKS.removeAll(removed);
        for (Track t : removed) {
            LOG.info("[wax] vanilla burn stop: {} at {}", t.songId, t.pos);
            stopLocalSound(t.songId);
        }
        // DJ_263_EXACT2: 具体 Sound 实例由 WaxFollowSound 持有, 一并停掉.
        try { semmiedev.disc_jockey.gui.screen.WaxFollowSound.stop(); } catch (Throwable ignored) {}
    }

    /** 反射按形状调用 SoundManager.stop(Identifier|SoundEvent, SoundSource), 停掉整首流式实例. */
    private static void stopLocalSound(String identifier) {
        try {
            Minecraft mc = Minecraft.getInstance();
            Object mgr = null;
            for (java.lang.reflect.Method mm : mc.getClass().getMethods()) {
                if (mm.getParameterCount() == 0 && mm.getName().toLowerCase().contains("soundmanager")) {
                    mgr = mm.invoke(mc); break;
                }
            }
            if (mgr == null) { LOG.warn("[wax] no SoundManager accessor"); return; }
            String p = identifier.contains(":") ? identifier.substring(identifier.indexOf(':') + 1) : identifier;
        if (p.contains("/")) { String[] sg = p.split("/"); String a = sg[0]; p = a.contains(".") ? a : a + "." + (sg.length > 1 ? sg[1] : ""); } // DJ_263_ITEMS2 回退到 music.xxx 事件级
            Object rid = net.minecraft.resources.Identifier.fromNamespaceAndPath("minecraft", p);
            boolean stopped = false;
            // 1) 精停: 遍历 SoundManager 的 Map 字段, 按 location + RECORDS 找正在播的 SoundInstance.
            java.lang.reflect.Method stopInstance = null;
            for (java.lang.reflect.Method mm : mgr.getClass().getMethods()) {
                if (mm.getName().equals("stop") && mm.getParameterCount() == 1
                    && mm.getParameterTypes()[0].getName().contains("SoundInstance")) { stopInstance = mm; break; }
            }
            if (stopInstance != null) {
                for (java.lang.reflect.Field f : mgr.getClass().getDeclaredFields()) {
                    if (!java.util.Map.class.isAssignableFrom(f.getType())) continue;
                    try { f.setAccessible(true); } catch (Throwable ignored) { continue; }
                    Object map = f.get(mgr);
                    if (!(map instanceof java.util.Map<?, ?>)) continue;
                    for (Object key : new java.util.ArrayList<>(((java.util.Map<?, ?>) map).keySet())) {
                        if (key == null || !stopInstance.getParameterTypes()[0].isInstance(key)) continue;
                        Object loc = null; Object src = null;
                        for (java.lang.reflect.Method gm : key.getClass().getMethods()) {
                            if (gm.getParameterCount() != 0) continue;
                            try {
                                Object v = gm.invoke(key);
                                if (gm.getName().toLowerCase().contains("location")) loc = v;
                                if (v instanceof SoundSource) src = v;
                            } catch (Throwable ignored) {}
                        }
                        if (loc == null || src != SoundSource.RECORDS) continue;
                        String ls = loc.toString();
                        if (!ls.equals(p) && !ls.equals("minecraft:" + p)) continue;
                        stopInstance.invoke(mgr, key);
                        stopped = true;
                        LOG.info("[wax] vanilla burn stopped instance: {}", ls);
                    }
                }
            }
            // 形状停: stop(Identifier, SoundSource) 是实测唯一有效的停止手段.
            for (java.lang.reflect.Method mm : mgr.getClass().getMethods()) {
                if (!mm.getName().equals("stop")) continue;
                Class<?>[] ps = mm.getParameterTypes();
                if (ps.length != 2 || ps[1] != SoundSource.class) continue;
                if (ps[0].isInstance(rid)) { mm.invoke(mgr, rid, SoundSource.RECORDS); stopped = true; }
                else {
                    Object holder = findSoundEventHolder(identifier);
                    if (holder != null && ps[0].isInstance(holder)) { mm.invoke(mgr, holder, SoundSource.RECORDS); stopped = true; }
                }
            }
            if (!stopped) LOG.warn("[wax] no stop shape hit for {}", identifier);
        } catch (Throwable th) {
            LOG.warn("[wax] vanilla burn stop failed for {}", identifier, th);
        }
    }

    /** stop 包丢失时的兜底: 唱片机方块不在了就停. 拿不到状态返回 true, 不误停. */
    private static boolean jukeboxStillThere(ClientLevel level, BlockPos pos) {
        try {
            for (java.lang.reflect.Method mm : level.getClass().getMethods()) {
                if (!mm.getName().equals("getBlockState") || mm.getParameterCount() != 1) continue;
                if (!mm.getParameterTypes()[0].isInstance(pos)) continue;
                Object state = mm.invoke(level, pos);
                if (state == null) return false;
                for (java.lang.reflect.Method bm : state.getClass().getMethods()) {
                    if (bm.getParameterCount() != 0 || !bm.getReturnType().getName().endsWith("Block")) continue;
                    Object blk = bm.invoke(state);
                    if (blk == net.minecraft.world.level.block.Blocks.JUKEBOX) return true;
                    return blk != null && blk.toString().toLowerCase().contains("jukebox");
                }
            }
        } catch (Throwable ignored) {}
        return true;
    }
    /** 由 WaxClient 的 START_CLIENT_TICK 驱动; 只在有刻录音轨时工作. */
    public static void tick() {
        clock++;
        if (TRACKS.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || mc.player == null) return;
        List<Track> done = new ArrayList<>();
        for (Track t : new ArrayList<>(TRACKS)) {
            if (!jukeboxStillThere(level, t.pos)) { done.add(t); stopLocalSound(t.songId); continue; }
            if (clock < t.nextTick) continue;
            fire(level, t);
            if (t.loop) { t.fired = false; t.nextTick = clock + 1200 + t.loopDelay * 20; }
            else { done.add(t); }
        }
        TRACKS.removeAll(done);
    }

    /** 按 Identifier 从 SOUND_EVENT 注册表取 Holder; 拿不到再按 SoundEvents 字段名兜底. */
    private static Object findSoundEventHolder(String identifier) {
        try {
            String p = identifier.contains(":") ? identifier.substring(identifier.indexOf(':') + 1) : identifier;
        if (p.contains("/")) { String[] sg = p.split("/"); String a = sg[0]; p = a.contains(".") ? a : a + "." + (sg.length > 1 ? sg[1] : ""); } // DJ_263_ITEMS2 回退到 music.xxx 事件级
            Object rid = net.minecraft.resources.Identifier.fromNamespaceAndPath("minecraft", p);
            Object reg = net.minecraft.core.registries.BuiltInRegistries.class.getField("SOUND_EVENT").get(null);
            for (java.lang.reflect.Method mm : reg.getClass().getMethods()) {
                if (mm.getParameterCount() != 1 || !mm.getParameterTypes()[0].isInstance(rid)) continue;
                if (!mm.getReturnType().getName().contains("Optional")) continue;
                Object opt = mm.invoke(reg, rid);
                if (opt instanceof java.util.Optional<?>) {
                    java.util.Optional<?> o = (java.util.Optional<?>) opt;
                    if (o.isPresent()) return o.get();
                }
            }
        } catch (Throwable ignored) {}
        try {
            String p = identifier.contains(":") ? identifier.substring(identifier.indexOf(':') + 1) : identifier;
        if (p.contains("/")) { String[] sg = p.split("/"); String a = sg[0]; p = a.contains(".") ? a : a + "." + (sg.length > 1 ? sg[1] : ""); } // DJ_263_ITEMS2 回退到 music.xxx 事件级
            String field = p.replace('.', '_').toUpperCase();
            for (java.lang.reflect.Field f : Class.forName("net.minecraft.sounds.SoundEvents").getFields()) {
                if (java.lang.reflect.Modifier.isStatic(f.getModifiers()) && f.getName().equals(field)) return f.get(null);
            }
        } catch (Throwable ignored) {}
        return null;
    }

    private static void fire(ClientLevel level, Track t) {
        if (t.fired) return;
        t.fired = true;
        // DJ_263_GUI2: 具体 ogg 名直接播具体 Sound, 绝不绕回事件抽签; 失败回退事件级.
        if (t.songId.contains("/")) {
            try { if (semmiedev.disc_jockey.gui.screen.WaxFollowSound.play(t.songId)) { LOG.info("[wax] vanilla burn exact track: {}", t.songId); return; } } catch (Throwable ignored) {}
        }
        // DJ_263_FINAL3: event-level SOUND_EVENT Holder only.

        try {
            java.lang.reflect.Method target = null;
            for (java.lang.reflect.Method mm : level.getClass().getMethods()) {
                if (!mm.getName().equals("playLocalSound")) continue;
                Class<?>[] ps = mm.getParameterTypes();
                if (ps.length == 6 && ps[0].getSimpleName().contains("BlockPos")
                    && ps[1].getName().endsWith("SoundEvent")
                    && ps[2].getName().endsWith("SoundSource")
                    && ps[3] == float.class && ps[4] == float.class && ps[5] == boolean.class) {
                    target = mm; break;
                }
            }
            if (target == null) { LOG.warn("[wax] no playLocalSound(BlockPos,...) shape"); return; }
            Object holder = findSoundEventHolder(t.songId);
            if (holder == null) { LOG.warn("[wax] no minecraft:music sound event for {}", t.songId); return; }
            Object arg = holder;
            Class<?> want = target.getParameterTypes()[1];
            if (!want.isInstance(arg)) {
                Object unwrapped = null;
                for (java.lang.reflect.Method vm : arg.getClass().getMethods()) {
                    if (vm.getParameterCount() != 0) continue;
                    try { Object tmp = vm.invoke(arg); if (want.isInstance(tmp)) { unwrapped = tmp; break; } }
                    catch (Throwable ignored) {}
                }
                arg = unwrapped;
            }
            if (!want.isInstance(arg)) { LOG.warn("[wax] sound type mismatch for {}", t.songId); return; }
            double dist = Math.sqrt(t.pos.distSqr(Minecraft.getInstance().player.blockPosition()));
            float vol = dist <= t.ref ? 1.0f
                : Math.max(0.1f, 1.0f - (float)((dist - t.ref) / Math.max(1, t.range - t.ref)));
            target.invoke(level, t.pos, arg, SoundSource.RECORDS, vol, 1.0f, false);
        } catch (Throwable th) {
            LOG.warn("[wax] vanilla burn play failed for {}", t.songId, th);
        }
    }
    private static final class Track {
        final String songId;
        final BlockPos pos;
        final int range;
        final int ref;
        final boolean loop;
        final int loopDelay;
        int nextTick;
        boolean fired;
        Track(String songId, BlockPos pos, int range, int ref, boolean loop, int loopDelay) {
            this.songId = songId; this.pos = pos; this.range = range; this.ref = ref;
            this.loop = loop; this.loopDelay = loopDelay; this.nextTick = 0;
        }
    }
}
