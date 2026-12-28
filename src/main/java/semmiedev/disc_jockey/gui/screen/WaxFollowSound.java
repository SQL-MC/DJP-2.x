package semmiedev.disc_jockey.gui.screen;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.InputStreamReader;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * DJ_CD_V2: 直取 sounds.json 里的具体音轨 Sound 对象(绕过 SoundEvent 的 weight 抽签),
 * 用 SoundInstance 动态代理实现"跟随玩家"播放. 不实现接口, 跨 26.3/26.4 方法集差异.
 */
public final class WaxFollowSound {
    private static final Logger LOG = LoggerFactory.getLogger("disc_jockey");
    private static final Map<String, Object> SOUNDS = new LinkedHashMap<>();
    private static boolean scanned;
    private static List<String> CACHED_AVAILABLE; // DJ_263_FASTAVAIL
    private static Object current;

    private WaxFollowSound() {}

    public static synchronized List<String> available() {
        if (CACHED_AVAILABLE != null && !CACHED_AVAILABLE.isEmpty()) return new ArrayList<>(CACHED_AVAILABLE); // DJ_263_CACHEHEAL: 空缓存视为未命中
        buildExact();
        List<String> out = new ArrayList<>(EXACT.keySet());
        Collections.sort(out);
        if (!out.isEmpty()) CACHED_AVAILABLE = new ArrayList<>(out); // DJ_263_CACHEHEAL: 空值不落缓存, 下次调用重扫
        return out;
    }

    /** DJ_263_FASTAVAIL: 客户端启动后无状态预热; 结果为空则重置, 后续仍可同步重试. */
    public static void prewarm() {
        Thread th = new Thread(() -> {
            try { List<String> r = available(); if (r.isEmpty()) resetScan(); }
            catch (Throwable ignored) {}
        }, "wax-cd-prewarm");
        th.setDaemon(true);
        th.start();
    }

    private static synchronized void resetScan() {
        scanned = false;
        CACHED_AVAILABLE = null;
    }

    /** DJ_263_REGISTRY: 26.3 SoundManager 无 SoundLibrary 字段; registry: Map<Identifier, WeighedSoundEvents> 才是具体 Sound 来源. */
    private static void scan() {
        if (scanned) return;
        scanned = true;
        try {
            SoundManager mgr = Minecraft.getInstance().getSoundManager();
            for (Field f : mgr.getClass().getDeclaredFields()) {
                try {
                    f.setAccessible(true);
                    Object v = f.get(mgr);
                    if (!(v instanceof Map<?, ?>)) continue;
                    for (Object def : ((Map<?, ?>) v).values()) collectDef(def);
                } catch (Throwable ignored) {}
            }
            LOG.info("[wax] CD sound library: {} concrete tracks (registry)", SOUNDS.size());
        } catch (Throwable th) {
            LOG.warn("[wax] CD sound library scan failed: {}", String.valueOf(th));
        }
        if (SOUNDS.isEmpty()) jsonFallback();
        // DJ_263_STAGE104: 索引改由 exactSound/eventOf 按需建, 开界面不跑 5292 反射.
    }

    private static boolean hasDefMap(Object o) {
        for (Field f : o.getClass().getDeclaredFields()) if (Map.class.isAssignableFrom(f.getType())) return true;
        return false;
    }

    /** DJ_263_REGISTRY: 从 WeighedSoundEvents 取具体 Sound 列表; 不依赖方法名含 sound, 按 List 元素形状判定. */
    private static void collectDef(Object def) {
        if (def == null) return;
        try {
            for (Method m : def.getClass().getMethods()) {
                if (m.getParameterCount() != 0) continue;
                Object v;
                try { v = m.invoke(def); } catch (Throwable ignored) { continue; }
                if (!(v instanceof List<?>)) continue;
                for (Object s : (List<?>) v) {
                    String n = soundName(s);
                    if (n != null && !n.isEmpty()) SOUNDS.putIfAbsent(n, s);
                }
            }
        } catch (Throwable ignored) {}
    }

    private static String soundName(Object s) {
        if (s == null) return null;
        for (Method m : s.getClass().getMethods()) {
            if (m.getParameterCount() != 0) continue;
            String n = m.getName().toLowerCase();
            if (!n.contains("name") && !n.contains("location") && !n.contains("path")) continue;
            try {
                Object v = m.invoke(s);
                if (v instanceof String) return (String) v;
                if (v != null) {
                    for (Method g : v.getClass().getMethods()) {
                        if (g.getParameterCount() == 0 && g.getName().equals("getPath")) {
                            Object p = g.invoke(v); return p == null ? null : p.toString();
                        }
                    }
                    String t = v.toString();
                    if (t.contains(":")) t = t.substring(t.indexOf(':') + 1);
                    return t;
                }
            } catch (Throwable ignored) {}
        }
        return null;
    }

    /** 反射不到 SoundLibrary 时, 直接读资源包里的 sounds.json 列全部 sounds[].name. */
    /** DJ_263_STACKMERGE: walk the whole resource stack, not just the top sounds.json. */
    private static void jsonFallback() {
        try {
            Object rm = Minecraft.getInstance().getResourceManager();
            Object id = Identifier.fromNamespaceAndPath("minecraft", "sounds.json");
            java.util.List<Object> resources = new java.util.ArrayList<>();

            Method stackM = null;
            for (Method m : rm.getClass().getMethods())
                if (m.getName().equals("getResourceStack") && m.getParameterCount() == 1) { stackM = m; break; }
            if (stackM != null) {
                Object stack = stackM.invoke(rm, id);
                if (stack instanceof java.util.Collection<?>)
                    for (Object o : (java.util.Collection<?>) stack) if (o != null) resources.add(o);
            }
            LOG.info("[wax] CD sounds.json sources: {} stack entries", resources.size());

            if (resources.isEmpty()) {
                Method singleM = null;
                for (Method m : rm.getClass().getMethods())
                    if (m.getName().equals("getResource") && m.getParameterCount() == 1) { singleM = m; break; }
                if (singleM != null) {
                    Object opt = singleM.invoke(rm, id);
                    if (opt instanceof java.util.Optional<?>) {
                        java.util.Optional<?> o = (java.util.Optional<?>) opt;
                        if (o.isPresent() && o.get() != null) resources.add(o.get());
                    }
                }
            }
            if (resources.isEmpty()) { LOG.warn("[wax] CD: sounds.json not found"); return; }

            for (Object res : resources) {
                Method open = null;
                for (Method m : res.getClass().getMethods())
                    if (m.getParameterCount() == 0 && m.getName().equals("open")) { open = m; break; }
                if (open == null) continue;
                try (java.io.Reader rd = new InputStreamReader((java.io.InputStream) open.invoke(res))) {
                    JsonObject root = JsonParser.parseReader(rd).getAsJsonObject();
                    for (Map.Entry<String, JsonElement> e : root.entrySet()) {
                        if (!e.getValue().isJsonObject()) continue;
                        JsonArray arr = e.getValue().getAsJsonObject().getAsJsonArray("sounds");
                        if (arr == null) continue;
                        for (JsonElement el : arr) {
                            String n = null;
                            if (el.isJsonPrimitive()) n = el.getAsString();
                            else if (el.isJsonObject() && el.getAsJsonObject().has("name")) n = el.getAsJsonObject().get("name").getAsString();
                            if (n != null && !n.isEmpty()) SOUNDS.putIfAbsent(n, null);
                        }
                    }
                } catch (Throwable one) {
                    LOG.warn("[wax] CD sounds.json entry skipped: {}", String.valueOf(one));
                }
            }
            LOG.info("[wax] CD sounds.json fallback: {} concrete tracks", SOUNDS.size());
        } catch (Throwable th) {
            LOG.warn("[wax] CD sounds.json fallback failed: {}", String.valueOf(th));
        }
    }

    /** DJ_263_FASTIDX: 一次建索引, 之后 O(1) 查; 不再每次导入全表反射扫 registry. */
    private static final Map<String, Object> EXACT = new java.util.HashMap<>();
    private static final Map<String, Identifier> EXACT_EVENT = new java.util.HashMap<>();
    private static boolean exactBuilt;

    public static boolean concrete(String name) {
        scan();
        if (name == null) return false;
        if (SOUNDS.get(name) != null) return true;
        return exactSound(name) != null;
    }

    /** DJ_263_FASTIDX: 只跑一次, 遍历 registry 的 WeighedSoundEvents, 建 具体曲目名 -> Sound / 事件id 索引. */
    private static synchronized void buildExact() {
        if (exactBuilt) return;
        exactBuilt = true;
        try {
            SoundManager mgr = Minecraft.getInstance().getSoundManager();
            for (Field ff : mgr.getClass().getDeclaredFields()) {
                try {
                    ff.setAccessible(true);
                    Object vv = ff.get(mgr);
                    if (!(vv instanceof Map<?, ?>)) continue;
                    for (Map.Entry<?, ?> en : ((Map<?, ?>) vv).entrySet()) {
                        Object key = en.getKey();
                        Object def = en.getValue();
                        if (!(key instanceof Identifier) || def == null) continue;
                        if (!def.getClass().getName().contains("Weighed")) continue;
                        for (Field gf : def.getClass().getDeclaredFields()) {
                            try { gf.setAccessible(true); indexIn(gf.get(def), (Identifier) key); } catch (Throwable ignored) {}
                        }
                        for (Method mm : def.getClass().getDeclaredMethods()) {
                            if (mm.getParameterCount() != 0) continue;
                            try { mm.setAccessible(true); indexIn(mm.invoke(def), (Identifier) key); } catch (Throwable ignored) {}
                        }
                    }
                } catch (Throwable ignored) {}
            }
            LOG.info("[wax] CD exact index: {} sounds (built once)", EXACT.size());
        } catch (Throwable th) { LOG.warn("[wax] CD exact index failed: {}", String.valueOf(th)); }
    }

    private static void indexIn(Object o, Identifier event) {
        if (!(o instanceof List<?>)) return;
        for (Object s : (List<?>) o) {
            String sn = soundName(s);
            if (sn == null || sn.isEmpty()) continue;
            EXACT.putIfAbsent(sn, s);
            EXACT_EVENT.putIfAbsent(sn, event);
        }
    }

    private static Object exactSound(String name) {
        buildExact(); // DJ_263_GUI2: 开界面建一次索引, 之后 O(1)
        return EXACT.get(name);
    }

    /** DJ_263_FASTIDX: O(1) 从索引取事件 id, 不再遍历 registry. */
    private static Identifier eventOf(String name) {
        buildExact(); // DJ_263_GUI2: 开界面建一次索引, 之后 O(1)
        return EXACT_EVENT.get(name);
    }

    /** DJ_263_ITEMS2: 按 si 方法集形状撞; getSound 给具体 Sound, getLocation 给所属事件 id; 只有 concrete 才报成功. */
    /** DJ_263_PLAYFIX: 按 26.3 SoundInstance 真实方法集返回; PlayResult 判真成功, 失败放行事件级回退. */
    /** DJ_263_ONE: 单元素 WeighedSoundEvents + 事件 id; 18 个接口方法全显式; PlayResult 判真成功. */
    /** DJ_263_FABIFACE: 代理实现 FabricSoundInstance, getAudioStream 由默认实现加载具体 ogg. */
    public static boolean play(String name) { return play(name, false); } // DJ_263_REL
    /** DJ_263_REL: relative=true 时声音挂在玩家身上, 不随距离衰减. */
    public static boolean play(String name, boolean relative) {
        scan();
        if (name == null || name.isEmpty()) return false;
        try {
            Minecraft mc = Minecraft.getInstance();
            SoundManager mgr = mc.getSoundManager();
            stop();
            Object sound = SOUNDS.get(name);
            if (sound == null) sound = exactSound(name);
            if (sound == null) return false;
            Method playM = null; Class<?> si = null;
            for (Method m : mgr.getClass().getMethods()) {
                if (m.getName().equals("play") && m.getParameterCount() == 1 && !m.getParameterTypes()[0].isPrimitive()) { playM = m; si = m.getParameterTypes()[0]; break; }
            }
            if (playM == null || si == null || !si.isInterface()) return false;
            Identifier ev = eventOf(name);
            final Identifier id = ev != null ? ev : Identifier.fromNamespaceAndPath("minecraft", name);
            Object weighed = null;
            try {
                Class<?> wse = Class.forName("net.minecraft.client.sounds.WeighedSoundEvents");
                Object w = wse.getConstructor(Identifier.class, String.class).newInstance(id, null);
                Class<?> weightedIface = Class.forName("net.minecraft.client.sounds.Weighted");
                wse.getMethod("addSound", weightedIface).invoke(w, sound);
                weighed = w;
            } catch (Throwable we) { LOG.warn("[wax] CD one-element weighed failed: {}", String.valueOf(we)); }
            if (weighed == null) {
                try { Method gse = mgr.getClass().getMethod("getSoundEvent", Identifier.class);
                    weighed = gse.invoke(mgr, id);
                    if (weighed != null) LOG.info("[wax] CD one-element weighed via getSoundEvent: {}", id);
                } catch (Throwable ignored) {}
            }
            weighed = singleSoundEvent(weighed, sound, id);
            final Object one = weighed;
            final Object snd = sound;
            Class<?> fsi = null;
            try { fsi = Class.forName("net.fabricmc.fabric.api.client.sound.v1.FabricSoundInstance"); } catch (Throwable ignored) {}
            final Class<?>[] ifaces = (fsi != null && fsi.isInterface()) ? new Class<?>[]{si, fsi} : new Class<?>[]{si};
            Object inst = Proxy.newProxyInstance(si.getClassLoader(), ifaces, (proxy, method, args) -> {
                String n = method.getName();
                if (n.equals("equals")) return Boolean.valueOf(proxy == (args == null ? null : args[0]));
                if (n.equals("hashCode")) return Integer.valueOf(System.identityHashCode(proxy));
                if (n.equals("toString")) return "WaxFollowSound[" + name + "]";
                if (n.equals("getIdentifier")) return id;
                if (n.equals("getSound")) return snd;
                if (n.equals("resolveAndSelectSound")) return Boolean.TRUE;
                if (n.equals("getSoundEvent") || n.equals("getOrResolve")) return one;
                if (n.equals("getSource")) return SoundSource.RECORDS;
                if (n.equals("isLooping")) return Boolean.TRUE;
                if (n.equals("isRelative")) return Boolean.valueOf(relative); // DJ_263_REL
                if (n.equals("getDelay")) return Integer.valueOf(0);
                if (n.equals("getVolume") || n.equals("getPitch")) return Float.valueOf(1.0f);
                if (n.equals("getX")) return Double.valueOf(relative || mc.player == null ? 0 : mc.player.getX()); // DJ_263_REL
                if (n.equals("getY")) return Double.valueOf(relative || mc.player == null ? 0 : mc.player.getY()); // DJ_263_REL
                if (n.equals("getZ")) return Double.valueOf(relative || mc.player == null ? 0 : mc.player.getZ()); // DJ_263_REL
                if (n.equals("getAttenuation")) {
                    Class<?> at = method.getReturnType();
                    for (Object c : at.getEnumConstants()) if (c.toString().equals("NONE")) return c;
                    return at.getEnumConstants().length > 0 ? at.getEnumConstants()[0] : null;
                }
                if (n.equals("canStartSilent")) return Boolean.FALSE;
                if (n.equals("canPlaySound")) return Boolean.TRUE;
                if (method.isDefault()) return java.lang.reflect.InvocationHandler.invokeDefault(proxy, method, args == null ? new Object[0] : args);
                Class<?> rt = method.getReturnType();
                if (rt == void.class) return null;
                if (rt == boolean.class || rt == Boolean.class) return Boolean.FALSE;
                if (rt == int.class || rt == Integer.class) return Integer.valueOf(0);
                if (rt == long.class || rt == Long.class) return Long.valueOf(0L);
                if (rt == float.class || rt == Float.class) return Float.valueOf(0f);
                if (rt == double.class || rt == Double.class) return Double.valueOf(0d);
                return null;
            });
            Object res = playM.invoke(mgr, inst);
            String rs = res == null ? "null" : res.toString();
            current = inst;
            boolean ok = rs.equals("STARTED") || rs.equals("STARTED_SILENTLY");
            LOG.info("[wax] CD follow play: {} (concreteSound=true playResult={} one={} fabIface={})", name, rs, one != null, ifaces.length > 1);
            return ok;
        } catch (Throwable th) {
            Throwable cause = th.getCause() == null ? th : th.getCause();
            LOG.warn("[wax] CD follow play failed: {} cause={}", String.valueOf(th), String.valueOf(cause));
            return false;
        }
    }

    /** DJ_264_SINGLE: 26.4 WeighedSoundEvents(Component); one-element event so weight draw cannot pick another track. */
    /** DJ_264_SINGLE2: 26.4 WeighedSoundEvents(Component) + addSound(Weighted<Sound>); exact javap shape. */
    private static Object singleSoundEvent(Object full, Object snd, Identifier ev) {
        if (snd == null) return full;
        try {
            Class<?> wse = Class.forName("net.minecraft.client.sounds.WeighedSoundEvents");
            Class<?> comp = Class.forName("net.minecraft.network.chat.Component");
            Class<?> weighted = Class.forName("net.minecraft.client.sounds.Weighted");
            Object c = comp.getMethod("literal", String.class).invoke(null, ev == null ? "wax" : ev.toString());
            Object w = wse.getConstructor(comp).newInstance(c);
            if (weighted.isInstance(snd)) {
                wse.getMethod("addSound", weighted).invoke(w, snd);
            } else {
                java.lang.reflect.Field lf = wse.getDeclaredField("list");
                lf.setAccessible(true);
                java.util.List<Object> only = new java.util.ArrayList<>();
                only.add(snd);
                lf.set(w, only);
            }
            LOG.info("[wax] CD single sound event built: {}", ev);
            return w;
        } catch (Throwable t) {
            LOG.info("[wax] CD single sound event failed, using full: {}", String.valueOf(t));
            return full;
        }
    }

    private static Object attenuationNone(Class<?> rt) {
        try { if (rt.isEnum()) return rt.getEnumConstants()[0]; } catch (Throwable ignored) {}
        return null;
    }

    public static void stop() {
        if (current == null) return;
        try {
            SoundManager mgr = Minecraft.getInstance().getSoundManager();
            for (Method m : mgr.getClass().getMethods()) if (m.getName().equals("stop") && m.getParameterCount() == 1) { m.invoke(mgr, current); break; }
            LOG.info("[wax] CD follow stop");
        } catch (Throwable ignored) {}
        current = null;
    }
}
