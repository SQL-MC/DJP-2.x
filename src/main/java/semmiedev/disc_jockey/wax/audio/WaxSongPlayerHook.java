package semmiedev.disc_jockey.wax.audio;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** 主工程 SongPlayer / wax NBS 唱片共用发声点: 按精确乐器名制造 playLocalSound 声音事件. */
public final class WaxSongPlayerHook {
    private static final Logger LOG = LoggerFactory.getLogger("disc_jockey");
    private static Method LOCAL_SOUND;
    private static Object[] NOTE_SOUNDS;
    private static Map<String, Object> NOTE_BY_PATH;
    private static boolean warned, playLogged, noteLogged, loaded;

    private WaxSongPlayerHook() {}

    /** 懒加载: 注册表 block.note_block.* -> Holder, 按 path 精确索引(不再按字母序取模). */
    private static synchronized void ensureLoaded() {
        if (loaded) return;
        loaded = true;
        List<Object> hs = new ArrayList<>();
        Map<String, Object> byPath = new HashMap<>();
        try {
            Object reg = net.minecraft.core.registries.BuiltInRegistries.class.getField("SOUND_EVENT").get(null);
            Set<String> paths = new TreeSet<>();
            for (Method mm : reg.getClass().getMethods()) {
                if (mm.getParameterCount() != 0 || !Set.class.isAssignableFrom(mm.getReturnType())) continue;
                Object set = mm.invoke(reg);
                if (!(set instanceof Set<?>)) continue;
                for (Object k : (Set<?>) set) {
                    String v = k == null ? "" : k.toString();
                    String p = v.contains(":") ? v.substring(v.indexOf(':') + 1) : v;
                    if (p.startsWith("block.note_block.")) paths.add(p);
                }
            }
            for (String p : paths) {
                Object rid = net.minecraft.resources.Identifier.fromNamespaceAndPath("minecraft", p);
                for (Method mm : reg.getClass().getMethods()) {
                    if (mm.getParameterCount() != 1 || !mm.getParameterTypes()[0].isInstance(rid)) continue;
                    if (!mm.getReturnType().getName().contains("Optional")) continue;
                    Object opt = mm.invoke(reg, rid);
                    if (opt instanceof Optional<?>) {
                        Optional<?> o = (Optional<?>) opt;
                        if (o.isPresent()) { byPath.put(p, o.get()); hs.add(o.get()); }
                    }
                }
            }
        } catch (Throwable ignored) {}
        if (hs.isEmpty()) {
            try {
                List<Field> fs = new ArrayList<>();
                for (Field f : Class.forName("net.minecraft.sounds.SoundEvents").getFields()) {
                    if (!java.lang.reflect.Modifier.isStatic(f.getModifiers())) continue;
                    String nm = f.getName();
                    if (nm.startsWith("NOTE_BLOCK_") || nm.startsWith("BLOCK_NOTE_")) fs.add(f);
                }
                fs.sort((x, y) -> x.getName().compareTo(y.getName()));
                for (Field f : fs) {
                    Object v = f.get(null);
                    hs.add(v);
                    byPath.put("block.note_block." + f.getName().replaceFirst("^(NOTE_BLOCK_|BLOCK_NOTE_)", "").toLowerCase(Locale.ROOT), v);
                }
            } catch (Throwable ignored) {}
        }
        NOTE_SOUNDS = hs.toArray(new Object[0]);
        NOTE_BY_PATH = byPath;
        LOG.info("[wax] SongPlayer hook note sources: {} paths: {}", NOTE_SOUNDS.length, byPath.size());
    }

    /** NBS 乐器号 -> 精确 block.note_block.<name>, 与主工程 Note.fromNbs / Note.NBS_V4 同口径. */
    public static Object resolveSound(int instrument) {
        ensureLoaded();
        if (NOTE_BY_PATH == null || NOTE_BY_PATH.isEmpty()) return null;
        String name = null;
        try {
            Class<?> nc = Class.forName("semmiedev.disc_jockey.Note");
            Object nb = null;
            for (Method m : nc.getDeclaredMethods()) {
                if (!m.getName().equals("fromNbs") || m.getParameterCount() != 2) continue;
                m.setAccessible(true);
                Class<?> p2 = m.getParameterTypes()[1];
                Object arg2 = (p2 == byte.class || p2 == Byte.class) ? (byte)(instrument & 0xFF) : (instrument & 0xFF);
                nb = m.invoke(null, 4, arg2);
                break;
            }
            if (nb == null) {
                Object[] table = (Object[]) nc.getField("NBS_V4").get(null);
                if (table != null && table.length > 0) nb = table[Math.floorMod(instrument, table.length)];
            }
            if (nb instanceof Enum<?>) name = ((Enum<?>) nb).name().toLowerCase(Locale.ROOT);
        } catch (Throwable ignored) {}
        if (name != null) {
            Object s = NOTE_BY_PATH.get("block.note_block." + name);
            if (s != null) return s;
            LOG.info("[wax] SongPlayer hook: no exact path for inst={} name={}", instrument, name);
        }
        if (NOTE_SOUNDS != null && NOTE_SOUNDS.length > 0) return NOTE_SOUNDS[Math.floorMod(instrument, NOTE_SOUNDS.length)];
        return null;
    }

    public static void note(int instrument, int key) {
        try {
            Minecraft mc = Minecraft.getInstance();
            ClientLevel level = mc.level;
            if (level == null || mc.player == null) return;
            if (LOCAL_SOUND == null) {
                for (Method m : level.getClass().getMethods()) {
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
            if (LOCAL_SOUND == null) { warn("[wax] SongPlayer hook: no playLocalSound shape"); return; }
            Object holder = resolveSound(instrument);
            if (holder == null) { warn("[wax] SongPlayer hook: no sound for inst=" + instrument); return; }
            Object sound = holder;
            Class<?> want = LOCAL_SOUND.getParameterTypes()[1];
            if (!want.isInstance(sound)) {
                Object unwrapped = null;
                for (Method vm : sound.getClass().getMethods()) {
                    if (vm.getParameterCount() != 0) continue;
                    try { Object tmp = vm.invoke(sound); if (want.isInstance(tmp)) { unwrapped = tmp; break; } }
                    catch (Throwable ignored) {}
                }
                sound = unwrapped;
            }
            if (!want.isInstance(sound)) { warn("[wax] SongPlayer hook: sound type mismatch"); return; }
            float pitch = normalizedPitch(key);
            BlockPos pos = mc.player.blockPosition();
            if (!noteLogged) {
                LOG.info("[wax] SongPlayer hook note: inst={} key={} pitch={} pos={} sound={}", instrument, key, pitch, pos, sound);
                noteLogged = true;
            }
            LOCAL_SOUND.invoke(level, pos, sound, SoundSource.RECORDS, 1.0f, pitch, false);
        } catch (Throwable th) { warn("[wax] SongPlayer hook failed: " + th); }
    }

    private static float normalizedPitch(int key) {
        return semmiedev.disc_jockey.wax.audio.WaxNbsBridge.waxPitch(key);
    }

    /** 保留: Play Sound 事件形状自动填参, 当前不作首选. */
    private static boolean fireSoundEvent(ClientLevel level, BlockPos pos, Object holder, Object sound, float vol, float pitch) {
        try {
            for (Method m : level.getClass().getMethods()) {
                if (!m.getName().equals("playSound") && !m.getName().equals("playSeededSound")) continue;
                Class<?>[] ps = m.getParameterTypes();
                if (ps.length < 5) continue;
                boolean hasPos=false, hasSrc=false, hasSnd=false; int fc=0;
                for (Class<?> c : ps) {
                    if (c.isInstance(pos)) hasPos=true;
                    if (c == SoundSource.class) hasSrc=true;
                    if (c.getName().contains("SoundEvent") || c.getName().contains("Holder")) hasSnd=true;
                    if (c == float.class) fc++;
                }
                if (!hasPos || !hasSrc || !hasSnd || fc < 2) continue;
                Object[] args = new Object[ps.length];
                boolean ok = true; boolean volDone = false;
                for (int i = 0; i < ps.length; i++) {
                    Class<?> c = ps[i];
                    if (c.isInstance(pos)) args[i] = pos;
                    else if (c == SoundSource.class) args[i] = SoundSource.RECORDS;
                    else if (sound != null && c.isInstance(sound)) args[i] = sound;
                    else if (holder != null && c.isInstance(holder)) args[i] = holder;
                    else if (c.getName().contains("SoundEvent") || c.getName().contains("Holder")) { ok = false; break; }
                    else if (c == float.class) { if (!volDone) { args[i] = vol; volDone = true; } else args[i] = pitch; }
                    else if (c == long.class) args[i] = 0L;
                    else if (c == double.class) args[i] = 0.0;
                    else if (c == boolean.class) args[i] = false;
                    else args[i] = null;
                }
                if (!ok) continue;
                m.invoke(level, args);
                if (!playLogged) { LOG.info("[wax] Play Sound event shape: {}", m.toString()); playLogged = true; }
                return true;
            }
        } catch (Throwable th) { LOG.warn("[wax] Play Sound event failed: {}", String.valueOf(th)); }
        return false;
    }

    private static void warn(String s) { if (!warned) { LOG.warn(s); warned = true; } }
}