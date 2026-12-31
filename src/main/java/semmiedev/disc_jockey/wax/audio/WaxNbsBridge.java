package semmiedev.disc_jockey.wax.audio;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * NBS 专用播放: 仅在 WAXNBS01 前缀命中时启用.
 * 完全跳过 WaxPlayer 的 OpenAL/alSourcePlay 唱片机链, 改发范围性音符盒声音事件.
 * 所有 MC 侧 block-event 调用走反射按形状匹配, 不绑定 26.3 具体签名.
 */
public final class WaxNbsBridge {
    private static final byte[] MAGIC = new byte[]{'W','A','X','N','B','S','0','1'};
    private static final Logger LOG = LoggerFactory.getLogger("disc_jockey");

    /** 每项: {tick, instrument, key}; tick 已归一化到 0 起、总量受控 */
    private static final List<int[]> QUEUE = new ArrayList<>();
    private static int cursor;
    private static int lastTick;

    /** 整体降几个八度: 0=标准 NBS->MC 映射, 1=降八度(STAGE27 听感), 2=再降. 单点可调. */
    public static int OCTAVE = 0;

    /** 超范围音按 NoteClamper 口径折回八度; false 时只削平到 0..24 端点(旧行为). */
    public static boolean FOLD = true;
    /** 整曲移调, 对应主工程 SongPlayer.transpose. */
    public static int TRANSPOSE = 0;

    /** 反射优先用主工程 NoteClamper 的 2 参实现, 形状不命中则本地按八度折回(等价语义). */
    private static int foldedNote(int mc) {
        int v = mc + TRANSPOSE;
        if (!FOLD) return Math.max(0, Math.min(24, v));
        try {
            Class<?> c = Class.forName("semmiedev.disc_jockey.NoteClamper");
            for (java.lang.reflect.Method m : c.getDeclaredMethods()) {
                if (m.getParameterCount() != 2) continue;
                Class<?>[] ps = m.getParameterTypes();
                if (ps[0] != int.class && ps[0] != byte.class && ps[0] != Integer.class) continue;
                if (ps[1] != int.class && ps[1] != Integer.class) continue;
                if (m.getReturnType() != int.class && m.getReturnType() != byte.class && m.getReturnType() != Integer.class) continue;
                m.setAccessible(true);
                Object a0 = (ps[0] == byte.class) ? (byte) mc : mc;
                Object a1 = (ps[1] == Integer.class) ? Integer.valueOf(TRANSPOSE) : TRANSPOSE;
                Object r = m.invoke(null, a0, a1);
                if (r instanceof Number) return ((Number) r).intValue();
            }
        } catch (Throwable ignored) {}
        while (v > 24) v -= 12;
        while (v < 0) v += 12;
        return Math.max(0, Math.min(24, v));
    }

    /** 唯一音高口径: NBS key 33..57 -> MC 音符盒 pitch [0.5,2.0], 严格原版合法区间. */
    public static float waxPitch(int key) {
        double p = Math.pow(2.0, (key - 45 - 12.0 * OCTAVE) / 12.0);
        return (float)Math.max(0.5, Math.min(2.0, p));
    }
    private static int range = 16;
    private static int refDistance = 8;

    private WaxNbsBridge() {}

    public static boolean hasMagic(byte[] d) {
        if (d == null || d.length < MAGIC.length) return false;
        for (int i = 0; i < MAGIC.length; i++) { if (d[i] != MAGIC[i]) return false; }
        return true;
    }

    public static byte[] wrap(byte[] nbs) {
        byte[] out = new byte[MAGIC.length + nbs.length];
        System.arraycopy(MAGIC, 0, out, 0, MAGIC.length);
        System.arraycopy(nbs, 0, out, MAGIC.length, nbs.length);
        return out;
    }

    public static byte[] unwrap(byte[] d) { return Arrays.copyOfRange(d, MAGIC.length, d.length); }

    /** 由 WaxPlayer.play 的 NBS 分支调用; 此后不再进入任何 OpenAL 代码. */
    public static void play(byte[] nbs, int rng, int ref) {
        range = Math.max(1, rng);
        refDistance = Math.max(1, Math.min(ref, range));
        QUEUE.clear();
        cursor = 0;
        lastTick = 0;
        buildEvents(nbs);
        LOG.info("[wax] NBS note-block mode: {} events, lastTick={}, range={}, ref={}", QUEUE.size(), lastTick, range, refDistance);
    }

    /** 节奏化映射: 不做完整 OpenNBS 渲染, 但保证 tick 从 0 起且不会爆到万级. */
    /** 权威 NBS 解析: 照 SongLoader 读序解出 (tick, instrument, key), 并按 tempo 换算客户端 tick. */
    private static void buildEvents(byte[] d) {
        java.util.List<int[]> raw = new java.util.ArrayList<>();
        lastTick = 0;
        int p = 0;
        int foldCount = 0, minMc = 255, maxMc = 0;
        try {
            int len0 = u16(d, p); p += 2;
            int version = 0, vanillaCount = 10, songLength;
            if (len0 == 0) {
                version = d[p++] & 0xFF;
                vanillaCount = d[p++] & 0xFF;
                if (version >= 1) { songLength = u16(d, p); p += 2; } else { songLength = 0; }
            } else { songLength = len0; }
            int height = (short)u16(d, p); p += 2;
            p += str(d, p); p += str(d, p); p += str(d, p); p += str(d, p);
            int tempo = (short)u16(d, p); p += 2;
            p += 1 + 1 + 1;      // autoSave / duration / timeSignature
            p += 4 * 5;          // minutesSpent / leftClicks / rightClicks / blocksAdded / blocksRemoved
            p += str(d, p);      // midi/schematic name
            if (version >= 4) { p += 1 + 1 + 2; }   // loop / maxLoopCount / loopStartTick
            if (tempo <= 0) tempo = 1000;
            double scale = 2000.0 / tempo;   // NBS tick -> client tick (20 TPS, tempo = ticks/s*100)
            int tick = -1;
            while (p + 2 <= d.length) {
                int jt = u16(d, p); p += 2;
                if (jt == 0) break;
                tick += jt;
                int layer = -1;
                while (p + 2 <= d.length) {
                    int jl = u16(d, p); p += 2;
                    if (jl == 0) break;
                    layer += jl;
                    if (p + 2 > d.length) break;
                    int instrument = d[p++] & 0xFF;
                    int key = d[p++] & 0xFF;
                    if (version >= 4) p += 1 + 1 + 2;   // velocity / pan / pitch(cents)
                    int ct = (int)Math.round(tick * scale);
                    // NBS key 33..57 -> MC note 0..24, 再按 NoteClamper 口径折回合法八度.
                    int mc = key - 33;
                    if (mc < minMc) minMc = mc;
                    if (mc > maxMc) maxMc = mc;
                    if (mc < 0 || mc > 24) foldCount++;
                    int foldedKey = foldedNote(mc) + 33;
                    raw.add(new int[]{ct, instrument, foldedKey});
                    if (ct > lastTick) lastTick = ct;
                    if (raw.size() >= 20000) break;
                }
                if (raw.size() >= 20000) break;
            }
            int total = (int)Math.round(songLength * scale);
            if (total > lastTick) lastTick = total;
            LOG.info("[wax] NBS parse: ver={} vc={} len={} height={} tempo={} notes={} lastTick={} scale={} fold={} mcRange={}..{} transpose={} first={}",
                version, vanillaCount, songLength, height, tempo, raw.size(), lastTick,
                String.format("%.3f", scale), foldCount,
                raw.isEmpty() ? 0 : minMc, raw.isEmpty() ? 0 : maxMc, TRANSPOSE,
                raw.isEmpty() ? "-" : java.util.Arrays.toString(raw.get(0)));
        } catch (Throwable th) {
            LOG.warn("[wax] NBS parse failed at p={}: {}", p, String.valueOf(th));
        }
        QUEUE.clear();
        QUEUE.addAll(raw);
    }

    private static int u16(byte[] d, int p) {
        if (p + 1 >= d.length) return 0;
        return (d[p] & 0xFF) | ((d[p + 1] & 0xFF) << 8);
    }

    /** NBS 字符串: int 长度前缀 + 字节; 返回应跳过的总字节数. */
    private static int str(byte[] d, int p) {
        if (p + 4 > d.length) return d.length - p + 1;
        int n = (d[p] & 0xFF) | ((d[p + 1] & 0xFF) << 8) | ((d[p + 2] & 0xFF) << 16) | ((d[p + 3] & 0xFF) << 24);
        if (n < 0 || n > d.length) return 4;
        return 4 + n;
    }

    /** 由 WaxClient 的 START_CLIENT_TICK 驱动; 只在 NBS 模式有队列时工作. */
    /** 取出唱片时由 WaxNetwork.stopDisc 调用: 立即清空 NBS 事件队列, 不再等播完整曲长. */
    public static void stop() {
        QUEUE.clear();
        cursor = 0;
        LOG.info("[wax] NBS bridge stop: queue cleared");
    }

    public static void tick() {
        if (QUEUE.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || mc.player == null) return;
        BlockPos origin = mc.player.blockPosition();
        int fired = 0;
        for (int[] ev : QUEUE) {
            if (ev[0] > cursor) break;
            if (ev[0] == cursor && fired < 12) {
                int off = (fired % 5) - 2;
                BlockPos pos = origin.offset(off, 0, (int)(range * 0.35));
                if (pos.distSqr(origin) <= (double)range * range) {
                    fireBlockEvent(level, pos, ev[1], ev[2]);
                }
                fired++;
            }
        }
        cursor++;
        if (cursor > lastTick + 40) { QUEUE.clear(); cursor = 0; }
    }

    private static java.lang.reflect.Method LOCAL_SOUND;
    private static Object[] NOTE_SOUNDS;

    /** 不依赖世界里有实体音符盒方块: 直接以 BlockPos 为中心发范围性音符盒声音. */
    private static void playLocalSound(ClientLevel level, BlockPos pos, int instrument, int key) {
        try {
            if (LOCAL_SOUND == null) {
                for (java.lang.reflect.Method m : level.getClass().getMethods()) {
                    if (!m.getName().equals("playLocalSound")) continue;
                    Class<?>[] ps = m.getParameterTypes();
                    if (ps.length == 6 && ps[0].getSimpleName().contains("BlockPos")
                        && ps[1].getName().endsWith("SoundEvent")
                        && ps[2].getName().endsWith("SoundSource")
                        && ps[3] == float.class && ps[4] == float.class && ps[5] == boolean.class) {
                        LOCAL_SOUND = m; break;
                    }
                }
            }
            if (LOCAL_SOUND == null) {
                if (!warned) { LOG.warn("[wax] NBS: no playLocalSound(BlockPos,...) shape"); warned = true; }
                return;
            }
            if (NOTE_SOUNDS == null) {
                java.util.List<Object> hs = new java.util.ArrayList<>();
                // 主路: SOUND_EVENT 注册表里 path 以 block.note_block. 开头, 与 BGM 刻录链同款.
                try {
                    Object reg = net.minecraft.core.registries.BuiltInRegistries.class.getField("SOUND_EVENT").get(null);
                    java.util.Set<String> paths = new java.util.TreeSet<>();
                    for (java.lang.reflect.Method mm : reg.getClass().getMethods()) {
                        if (mm.getParameterCount() != 0 || !java.util.Set.class.isAssignableFrom(mm.getReturnType())) continue;
                        Object set = mm.invoke(reg);
                        if (!(set instanceof java.util.Set<?>)) continue;
                        for (Object k : (java.util.Set<?>) set) {
                            String v = k == null ? "" : k.toString();
                            String p = v.contains(":") ? v.substring(v.indexOf(':') + 1) : v;
                            if (p.startsWith("block.note_block.")) paths.add(p);
                        }
                    }
                    for (String p : paths) {
                        Object rid = net.minecraft.resources.Identifier.fromNamespaceAndPath("minecraft", p);
                        for (java.lang.reflect.Method mm : reg.getClass().getMethods()) {
                            if (mm.getParameterCount() != 1 || !mm.getParameterTypes()[0].isInstance(rid)) continue;
                            if (!mm.getReturnType().getName().contains("Optional")) continue;
                            Object opt = mm.invoke(reg, rid);
                            if (opt instanceof java.util.Optional<?>) {
                                java.util.Optional<?> o = (java.util.Optional<?>) opt;
                                if (o.isPresent()) hs.add(o.get());
                            }
                        }
                    }
                } catch (Throwable ignored) {}
                // 兜底: SoundEvents 静态字段 NOTE_BLOCK_ / BLOCK_NOTE_ 两种前缀.
                if (hs.isEmpty()) {
                    try {
                        java.util.List<java.lang.reflect.Field> fs = new java.util.ArrayList<>();
                        for (java.lang.reflect.Field f : Class.forName("net.minecraft.sounds.SoundEvents").getFields()) {
                            if (!java.lang.reflect.Modifier.isStatic(f.getModifiers())) continue;
                            String nm = f.getName();
                            if (nm.startsWith("NOTE_BLOCK_") || nm.startsWith("BLOCK_NOTE_")) fs.add(f);
                        }
                        fs.sort((x, y) -> x.getName().compareTo(y.getName()));
                        for (java.lang.reflect.Field f : fs) hs.add(f.get(null));
                    } catch (Throwable ignored) {}
                }
                NOTE_SOUNDS = hs.toArray(new Object[0]);
                LOG.info("[wax] NBS note-block sound sources: {}", NOTE_SOUNDS.length);
            }
            if (NOTE_SOUNDS.length == 0) {
                if (!warned) { LOG.warn("[wax] NBS: no block.note_block.* sound events found"); warned = true; }
                return;
            }
            Object sound = semmiedev.disc_jockey.wax.audio.WaxSongPlayerHook.resolveSound(instrument);
            if (sound == null) { LOG.warn("[wax] NBS bridge: no sound for inst={}", instrument); return; }
            Class<?> want = LOCAL_SOUND.getParameterTypes()[1];
            if (!want.isInstance(sound)) {
                Object unwrapped = null;
                for (java.lang.reflect.Method vm : sound.getClass().getMethods()) {
                    if (vm.getParameterCount() != 0) continue;
                    try { Object tmp = vm.invoke(sound); if (want.isInstance(tmp)) { unwrapped = tmp; break; } }
                    catch (Throwable ignored) {}
                }
                sound = unwrapped;
            }
            if (!want.isInstance(sound)) {
                if (!warned) { LOG.warn("[wax] NBS: sound type mismatch, want={}", want.getName()); warned = true; }
                return;
            }
            float pitch = waxPitch(key);
            double dist = Math.sqrt(pos.distSqr(Minecraft.getInstance().player.blockPosition()));
            float vol = dist <= refDistance ? 1.0f
                : Math.max(0.1f, 1.0f - (float)((dist - refDistance) / Math.max(1, range - refDistance)));
            LOG.info("[wax] NBS bridge fire: pos={} vol={} pitch={} inst={} key={}", pos, vol, pitch, instrument, key);
            semmiedev.disc_jockey.wax.audio.WaxSongPlayerHook.note(instrument, key);
            LOCAL_SOUND.invoke(level, pos, sound, net.minecraft.sounds.SoundSource.RECORDS, vol, pitch, false);
        } catch (Throwable t) {
            if (!warned) { LOG.warn("[wax] NBS local sound failed", t); warned = true; }
        }
    }
    private static java.lang.reflect.Method BLOCK_EVENT;
    private static boolean warned;

    /** 按参数形状在 ClientLevel 继承链上解析 block-event 方法并缓存. */
    private static void fireBlockEvent(ClientLevel level, BlockPos pos, int instrument, int key) {
        playLocalSound(level, pos, instrument, key);
        try {
            if (BLOCK_EVENT == null) {
                for (String name : new String[]{"playBlockEvent", "blockEvent", "addBlockEvent", "levelEvent"}) {
                    for (java.lang.reflect.Method m : level.getClass().getMethods()) {
                        Class<?>[] ps = m.getParameterTypes();
                        if (m.getName().equals(name) && ps.length == 4
                            && ps[0].getSimpleName().contains("BlockPos")
                            && (ps[1].getName().endsWith("Block") || ps[1].getName().endsWith("BlockState"))
                            && ps[2] == int.class && ps[3] == int.class) {
                            BLOCK_EVENT = m;
                            break;
                        }
                    }
                    if (BLOCK_EVENT != null) break;
                }
            }
            if (BLOCK_EVENT == null) {
                if (!warned) { LOG.warn("[wax] NBS: no block-event method found; note events skipped"); warned = true; }
                return;
            }
            Class<?> p1 = BLOCK_EVENT.getParameterTypes()[1];
            Object blockArg = p1.getName().endsWith("BlockState")
                ? Blocks.NOTE_BLOCK.getClass().getMethod("defaultBlockState").invoke(Blocks.NOTE_BLOCK)
                : Blocks.NOTE_BLOCK;
            BLOCK_EVENT.invoke(level, pos, blockArg, instrument, key);
        } catch (Throwable t) {
            if (!warned) { LOG.warn("[wax] NBS block-event failed", t); warned = true; }
        }
    }
}
