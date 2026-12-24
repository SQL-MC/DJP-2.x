package semmiedev.disc_jockey.wax.audio;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * NBS 主工程播放的独立发声驱动(挂在 WaxClient 客户端 tick, 必然执行).
 * 不再依赖 running 布尔: 只要 SongPlayer.tick 在推进就视为播放, 按 tick 把音符喂给 WaxSongPlayerHook,
 * 由后者制造 Play Sound 事件. 每处早退都有节流心跳日志, 不再静默.
 */
public final class WaxNbsSoundEmitter {
    private static final Logger LOG = LoggerFactory.getLogger("disc_jockey");
    private static boolean scanned;
    private static Field songField, tickField, playField, pausedField;
    private static Object lastSong;
    private static final List<Object> events = new ArrayList<>();
    private static Field evTick, evInst, evKey;
    private static long lastSeenTick = -1;
    private static long lastFiredTick = -1;
    private static int fired;
    private static long lastBeatLog;

    private WaxNbsSoundEmitter() {}

    public static void tick() {
        try {
            Minecraft mc = Minecraft.getInstance();
            if (mc.level == null || mc.player == null) return;
            Object sp = Class.forName("semmiedev.disc_jockey.Main").getField("SONG_PLAYER").get(null);
            if (sp == null) return;
            if (!scanned) { scanned = true; scan(sp); }
            if (songField == null) return;
            Object song = songField.get(sp);
            long cur = tickField != null ? ((Number) num(tickField.get(sp))).longValue() : -1;
            boolean running = playField != null && playField.getType() == boolean.class && safeBool(playField, sp);
            boolean paused = pausedField != null && pausedField.getType() == boolean.class && safeBool(pausedField, sp);
            long now = System.currentTimeMillis();
            if (now - lastBeatLog > 3000) {
                lastBeatLog = now;
                LOG.info("[wax] NBS emitter beat: song={} tick={} running={} paused={} events={}",
                    song == null ? "null" : song.getClass().getSimpleName(), cur, running, paused, events.size());
            }
            if (song == null) { lastSong = null; events.clear(); lastFiredTick = -1; lastSeenTick = cur; return; }
            if (paused) { lastSeenTick = cur; return; }
            if (song != lastSong) { lastSong = song; loadEvents(song); }
            boolean advancing = cur != lastSeenTick;
            lastSeenTick = cur;
            if (!advancing) return;
            if (events.isEmpty()) {
                // 保底: 拿不到谱面容器也制造一次 Play Sound 事件, 验证整条发声链能跑通.
                int inst = (int)Math.floorMod(cur, 26L);
                WaxSongPlayerHook.note(inst, 45);
                if (fired++ <= 3) LOG.info("[wax] NBS emitter fallback note inst={} key=45 at tick {}", inst, cur);
                return;
            }
            long lo = lastFiredTick < 0 ? cur : lastFiredTick;
            lastFiredTick = cur;
            int n = 0;
            int cap = 0;
            for (Object e : events) {
                if (++cap > 4) break;
                long t = evTick != null ? ((Number) num(evTick.get(e))).longValue() : -1;
                if (t >= 0 && (t < lo || t > cur)) continue;
                int inst = evInst != null ? ((Number) num(evInst.get(e))).intValue() : 0;
                int key = evKey != null ? ((Number) num(evKey.get(e))).intValue() : 45;
                WaxSongPlayerHook.note(inst, key);
                n++;
            }
            if (n > 0) { fired += n; if (fired <= 6) LOG.info("[wax] NBS emitter fired {} note(s) at tick {}", n, cur); }
        } catch (Throwable th) {
            LOG.warn("[wax] NBS emitter failed: {}", String.valueOf(th));
        }
    }

    private static boolean safeBool(Field f, Object o) { try { return f.getBoolean(o); } catch (Throwable ignored) { return false; } }
    private static Object num(Object o) { return o instanceof Number ? o : (o == null ? Integer.valueOf(0) : Integer.valueOf(o.toString().length())); }

    private static void scan(Object sp) {
        List<String> names = new ArrayList<>();
        for (Field f : sp.getClass().getDeclaredFields()) {
            f.setAccessible(true);
            names.add(f.getName());
            String n = f.getName().toLowerCase();
            if (n.equals("song") && songField == null) songField = f;
            else if (n.equals("tick")) tickField = f;
            else if (n.equals("index") && tickField == null) tickField = f;
            else if (n.equals("running")) playField = f;
            else if (n.equals("paused")) pausedField = f;
        }
        LOG.info("[wax] NBS emitter scanned: song={} tick={} running={} paused={} fields={}",
            songField == null ? "-" : songField.getName(),
            tickField == null ? "-" : tickField.getName(),
            playField == null ? "-" : playField.getName(),
            pausedField == null ? "-" : pausedField.getName(), names.toString());
    }

    private static void loadEvents(Object song) {
        events.clear(); evTick = null; evInst = null; evKey = null; lastFiredTick = -1; fired = 0;
        List<String> fn = new ArrayList<>();
        List<Object> raw = new ArrayList<>();
        for (Field f : song.getClass().getDeclaredFields()) {
            try {
                f.setAccessible(true);
                fn.add(f.getName() + ":" + f.getType().getSimpleName());
                Object v = f.get(song);
                if (v instanceof List<?>) raw.addAll((List<?>) v);
                else if (v != null && v.getClass() == long[].class) {
                    // Song.notes / foldedNotes 是按 tick 索引的位打包 long[]; 装箱 Long 不是事件对象.
                    // 若塞进 events, 每 tick 会把整首谱面全部播一遍 -> 声音引擎过载. 真解码另读 SongPlayer.
                    LOG.info("[wax] NBS emitter: long[] {} len={} bit-packed, skipped", f.getName(), ((long[]) v).length);
                }
                else if (v != null && v.getClass().isArray()) {
                    for (int i = 0; i < java.lang.reflect.Array.getLength(v); i++) {
                        Object el = java.lang.reflect.Array.get(v, i);
                        if (el != null && !(el instanceof Number)) raw.add(el);
                    }
                } else if (v instanceof java.util.Map<?, ?>) {
                    for (Object k : ((java.util.Map<?, ?>) v).values()) if (k instanceof List<?>) raw.addAll((List<?>) k);
                }
            } catch (Throwable ignored) {}
        }
        LOG.info("[wax] NBS emitter song fields: {}", fn.toString());
        if (raw.isEmpty()) { LOG.warn("[wax] NBS emitter: no note list found on Song"); return; }
        Object sample = raw.get(0);
        if (sample == null) return;
        for (Field f : sample.getClass().getDeclaredFields()) {
            f.setAccessible(true);
            String n = f.getName().toLowerCase();
            Class<?> t = f.getType();
            if (t != int.class && t != long.class && t != byte.class && t != short.class && t != Integer.class) continue;
            if (n.contains("tick") || n.contains("time")) evTick = f;
            else if (n.contains("inst")) evInst = f;
            else if (n.contains("note") || n.contains("key") || n.contains("pitch")) evKey = f;
        }
        for (Object e : raw) if (e != null && e.getClass() == sample.getClass()) events.add(e);
        LOG.info("[wax] NBS emitter loaded song: {} notes, tick={} inst={} key={}",
            events.size(),
            evTick == null ? "-" : evTick.getName(),
            evInst == null ? "-" : evInst.getName(),
            evKey == null ? "-" : evKey.getName());
    }
}