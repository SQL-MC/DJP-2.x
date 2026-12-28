package semmiedev.disc_jockey.gui.screen;

import java.lang.reflect.Method;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundSource;

/** DJ_263_SOUND2: 复用 WaxVanillaPlay.fire 已实证的 playLocalSound 6 参形状 + SOUND_EVENT  Holder. */
public final class WaxDirectSound {
    private WaxDirectSound() {}
    private static Method FIRE;
    private static Identifier last;

    /** available() 键是 ogg 路径(records/11, music/game); 统一成 minecraft:music_disc.11 / minecraft:music.game. */
    public static String eventId(String raw) {
        if (raw == null || raw.isEmpty()) return null;
        String k = raw.toLowerCase(java.util.Locale.ROOT);
        String p = k.contains(":") ? k.substring(k.indexOf(':') + 1) : k;
        if (p.endsWith(".ogg")) p = p.substring(0, p.length() - 4);
        if (p.startsWith("records/")) p = "music_disc." + p.substring("records/".length());
        else if (p.startsWith("music_disc/")) p = "music_disc." + p.substring("music_disc/".length());
        else if (p.startsWith("music/")) p = "music." + p.substring("music/".length());
        else if (p.startsWith("music_disc_")) p = "music_disc." + p.substring("music_disc_".length());
        else if (!p.contains(".")) p = "music_disc." + p;
        // DJ_263_EXACT2: 保留具体 ogg 路径; 事件级回退由 findSoundEventHolder 截断兜底
        return "minecraft:" + p;
    }

    /** DJ_263_SOUND3: 用 ITEM 注册表判定原版唱片物品, 不再依赖早期硬编码 DISCS. */
    public static String itemName(String raw) {
        String e = eventId(raw);
        if (e == null) return null;
        String pth = e.substring(e.indexOf(':') + 1);
        if (!pth.startsWith("music_disc.")) return null;
        String item = pth.replace('.', '_');
        try {
            return net.minecraft.core.registries.BuiltInRegistries.ITEM
                .get(Identifier.fromNamespaceAndPath("minecraft", item)).isPresent() ? item : null;
        } catch (Throwable ignored) { return null; }
    }

      public static boolean play(String raw) { return play(raw, false); } // DJ_263_REL
      /** DJ_263_REL: relative 仅口袋袋传 true. */
      public static boolean play(String raw, boolean relative) {
        // DJ_263_GUI2: 具体 ogg 细项优先播具体 Sound(试听/口袋袋与列表对齐).
      if (semmiedev.disc_jockey.wax.audio.WaxFollowPlayerSound.play(raw)) return true;
        try { if (WaxFollowSound.concrete(raw) && WaxFollowSound.play(raw, relative)) { System.out.println("[wax] direct sound: exact " + raw); return true; } } catch (Throwable ignored) {}
        // DJ_263_FINAL3: event-level Holder play.
        String e = eventId(raw);
        if (e == null) return false;
        try {
            stop();
            Minecraft mc = Minecraft.getInstance();
            if (mc.level == null || mc.player == null) return false;
            BlockPos pos = mc.player.blockPosition();
            if (FIRE == null) {
                for (Method m : mc.level.getClass().getMethods()) {
                    if (!m.getName().equals("playLocalSound")) continue;
                    Class<?>[] ps = m.getParameterTypes();
                    if (ps.length == 6 && ps[0].getSimpleName().contains("BlockPos")
                        && ps[1].getName().endsWith("SoundEvent")
                        && ps[2].getName().endsWith("SoundSource")
                        && ps[3] == float.class && ps[4] == float.class && ps[5] == boolean.class) { FIRE = m; break; }
                }
            }
            if (FIRE == null) { System.out.println("[wax] direct sound: no playLocalSound(BlockPos,...) shape"); return false; }
            Object holder = holder(e);
            // DJ_263_EVLEVEL: 事件级 Holder 兜底, 不用 WaxFollowSound 动态代理(26.3 假成功无声).
        if (holder == null) {
            String cut = e.contains("/") ? e.substring(0, e.indexOf('/')) : e;
            holder = holder(cut);
            if (holder != null) e = cut;
        }
        if (holder == null) { System.out.println("[wax] direct sound: no SOUND_EVENT holder for " + e); return false; }
            Object arg = holder;
            Class<?> want = FIRE.getParameterTypes()[1];
            if (!want.isInstance(arg)) {
                Object un = null;
                for (Method vm : arg.getClass().getMethods()) {
                    if (vm.getParameterCount() != 0) continue;
                    try { Object tmp = vm.invoke(arg); if (want.isInstance(tmp)) { un = tmp; break; } } catch (Throwable ignored) {}
                }
                arg = un;
            }
            if (!want.isInstance(arg)) { System.out.println("[wax] direct sound: sound type mismatch want=" + want.getName()); return false; }
            FIRE.invoke(mc.level, pos, arg, SoundSource.RECORDS, 1.0f, 1.0f, false);
            last = Identifier.fromNamespaceAndPath("minecraft", e.substring(e.indexOf(':') + 1));
            System.out.println("[wax] direct sound: " + e + " via " + FIRE.getName());
            return true;
        } catch (Throwable t) { System.out.println("[wax] direct sound: " + t); return false; }
    }

    /** 与 WaxVanillaPlay.findSoundEventHolder 同款. */
    private static Object holder(String event) {
        String pth = event.substring(event.indexOf(':') + 1);
        try {
            Object rid = Identifier.fromNamespaceAndPath("minecraft", pth);
            Object reg = net.minecraft.core.registries.BuiltInRegistries.class.getField("SOUND_EVENT").get(null);
            for (Method mm : reg.getClass().getMethods()) {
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
            String field = pth.replace('.', '_').toUpperCase();
            for (java.lang.reflect.Field f : Class.forName("net.minecraft.sounds.SoundEvents").getFields()) {
                if (java.lang.reflect.Modifier.isStatic(f.getModifiers()) && f.getName().equals(field)) return f.get(null);
            }
        } catch (Throwable ignored) {}
        return null;
    }

    public static void stop() {
        try { WaxFollowSound.stop(); } catch (Throwable ignored) {} // DJ_263_GUI2: stop
        try { semmiedev.disc_jockey.gui.screen.WaxFollowSound.stop(); } catch (Throwable ignored) {} // DJ_263_ITEMS
        if (last == null) return;
        try {
            Object mgr = Minecraft.getInstance().getSoundManager();
            for (Method m : mgr.getClass().getMethods()) {
                if (!m.getName().equals("stop")) continue;
                Class<?>[] ps = m.getParameterTypes();
                if (ps.length == 2 && ps[1] == SoundSource.class && ps[0].isInstance(last)) {
                    m.invoke(mgr, last, SoundSource.RECORDS);
                }
            }
        } catch (Throwable ignored) {}
        last = null;
    }
}
