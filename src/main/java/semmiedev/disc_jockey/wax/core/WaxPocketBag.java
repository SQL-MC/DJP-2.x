package semmiedev.disc_jockey.wax.core;

import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

/** DJ_263_BAG: 口袋唱片机收纳袋 - 唱片塞入 CUSTOM_DATA, 右键按列表播放. */
public final class WaxPocketBag {
    private WaxPocketBag() {}
    private static final String KEY = "songs";
    private static final String SEP = "\n";
    private static final String SEP2 = String.valueOf((char) 1);

    private static CompoundTag tag(ItemStack stack) {
        try {
            CustomData c = (CustomData) stack.get(DataComponents.CUSTOM_DATA);
            if (c != null) return c.copyTag();
        } catch (Throwable t) { System.out.println("[wax] bag tag: " + t); }
        return new CompoundTag();
    }

    private static void save(ItemStack stack, CompoundTag tag) {
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
    }

    private static String[] list(ItemStack stack) {
        String s = tag(stack).getStringOr(KEY, "");
        if (s.isEmpty()) return new String[0];
        return s.split(SEP);
    }

    private static boolean isDisc(ItemStack s) {
        if (s == null || s.isEmpty()) return false;
        if (s.is(WaxRegistry.WRITTEN_DISC.get())) return true;
        try { return s.getItem().getDescriptionId().contains("music_disc"); }
        catch (Throwable ignored) { return false; }
    }

    /** DJ_263_BAGCUSTOM: written_disc 存 8 个 CUSTOM_DATA 字段, 取出时等价还原, 不再用默认参数 create. */
    private static String idOf(ItemStack s) {
        if (s.is(WaxRegistry.WRITTEN_DISC.get())) {
            String id = WaxWrittenDisc.getDiscId(s);
            String song = WaxWrittenDisc.getSongName(s);
            if (id != null && !id.isEmpty()) {
                return String.join(SEP2, id, song == null ? "" : song,
                    Integer.toString(WaxWrittenDisc.getColor(s)),
                    Integer.toString(WaxWrittenDisc.getRange(s)),
                    Integer.toString(WaxWrittenDisc.getRefDistance(s)),
                    Boolean.toString(WaxWrittenDisc.getLoop(s)),
                    Integer.toString(WaxWrittenDisc.getLoopDelay(s)),
                    Integer.toString(WaxWrittenDisc.getRedstonePower(s)));
            }
        }
        try {
            String d = s.getItem().getDescriptionId();
            int i = d.lastIndexOf('.');
            String tail = i >= 0 ? d.substring(i + 1) : d;
            return "minecraft:" + tail;
        } catch (Throwable ignored) { return "minecraft:music_disc_13"; }
    }

    private static String[] fields(String entry) { return entry.split(SEP2, -1); }
    private static String discIdOf(String e) { return fields(e)[0]; }
    private static String songNameOf(String e) { String[] f = fields(e); return f.length > 1 && !f[1].isEmpty() ? f[1] : f[0]; }

    private static String toTrackId(String id) {
        if (id == null || id.isEmpty()) return id;
        String s = id.toLowerCase(java.util.Locale.ROOT);
        if (s.startsWith("minecraft:")) s = s.substring("minecraft:".length());
        if (s.startsWith("music_disc_")) return "records/" + s.substring("music_disc_".length());
        if (s.startsWith("music_disc.")) return "records/" + s.substring("music_disc.".length());
        if (s.startsWith("music_disc/")) return "records/" + s.substring("music_disc/".length());
        if (s.startsWith("records/")) return s;
        if (s.startsWith("music.")) return "music/" + s.substring("music.".length()).replace('.', '/');
        if (s.startsWith("music/")) return s;
        return s;
    }

    private static String norm(String s) {
        if (s == null) return "";
        return s.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }

    private static String fromUid(String uid) {
        if (uid == null || !uid.startsWith("waxbgm_")) return null;
        try {
            Class<?> mcCls = Class.forName("net.minecraft.client.Minecraft");
            Object mc = mcCls.getMethod("getInstance").invoke(null);
            Object server = null;
            try { server = mcCls.getMethod("getSingleplayerServer").invoke(mc); } catch (Throwable ignored) {}
            if (server == null) return null;
            Class<?> vault = Class.forName("semmiedev.disc_jockey.wax.core.WaxDiscVault");
            byte[] data = null;
            for (java.lang.reflect.Method m : vault.getDeclaredMethods()) {
                if (!java.lang.reflect.Modifier.isStatic(m.getModifiers())) continue;
                if (m.getName().equals("load") && m.getParameterCount() == 2 && m.getParameterTypes()[1] == String.class) {
                    Object r = m.invoke(null, server, uid);
                    if (r instanceof byte[] b) data = b;
                    break;
                }
            }
            if (data == null) return null;
            for (java.lang.reflect.Method m : Class.forName("semmiedev.disc_jockey.wax.audio.WaxVanillaPlay").getDeclaredMethods()) {
                if (!java.lang.reflect.Modifier.isStatic(m.getModifiers())) continue;
                if (m.getParameterCount() != 1 || m.getParameterTypes()[0] != byte[].class) continue;
                if (m.getReturnType() != String.class) continue;
                try {
                    m.setAccessible(true);
                    Object r = m.invoke(null, (Object) data);
                    if (r instanceof String s && !s.isEmpty()) return s;
                } catch (Throwable ignored) {}
            }
        } catch (Throwable ignored) {}
        return null;
    }

    /** DJ_263_FASTRESOLVE: norm->track 一次建表, 之后 O(1); 不再每首跑 4993 次正则. */
    private static java.util.Map<String,String> NORM_MAP;
    private static synchronized String fromName(String name) {
        if (name == null || name.isEmpty()) return null;
        String key = norm(name);
        if (key.isEmpty()) return null;
        try {
            if (NORM_MAP == null) {
                java.util.Map<String,String> m = new java.util.HashMap<>();
                for (String c : semmiedev.disc_jockey.gui.screen.WaxFollowSound.available()) m.putIfAbsent(norm(c), c);
                NORM_MAP = m;
            }
            String exact = NORM_MAP.get(key);
            if (exact != null) return exact;
            String hit = null; int hits = 0;
            for (java.util.Map.Entry<String,String> e : NORM_MAP.entrySet()) {
                String n = e.getKey();
                if (n.contains(key) || key.contains(n)) { hit = e.getValue(); hits++; }
            }
            return hits == 1 ? hit : null;
        } catch (Throwable ignored) {}
        return null;
    }

    /** DJ_263_FASTRESOLVE: 先 O(1) concrete 快路径, 再 uid 反解, 最后才归一匹配. */
    private static String resolveTrack(String entry) {
        String uid = discIdOf(entry);
        String song = songNameOf(entry);
        String direct = toTrackId(song);
        try {
            if (semmiedev.disc_jockey.gui.screen.WaxFollowSound.concrete(direct)) return direct;
        } catch (Throwable ignored) {}
        String r = fromUid(uid);
        if (r != null) return toTrackId(r);
        r = fromName(song);
        if (r != null) return toTrackId(r);
        return direct;
    }

    /** DJ_263_BAGCUSTOM: 导入的 mp3/ogg/wav/NBS 碟(非原版、非 waxbgm_ vanilla wrap). */
    private static boolean isCustom(String entry) {
        String uid = discIdOf(entry);
        return fields(entry).length >= 2 && !uid.startsWith("waxbgm_") && !uid.startsWith("minecraft:");
    }

    private static Object clientServer() {
        try {
            Class<?> c = Class.forName("net.minecraft.client.Minecraft");
            Object mc = c.getMethod("getInstance").invoke(null);
            return c.getMethod("getSingleplayerServer").invoke(mc);
        } catch (Throwable ignored) { return null; }
    }

    private static byte[] vaultBytes(String discId) {
        Object server = clientServer();
        if (server == null) return null;
        try {
            Class<?> v = Class.forName("semmiedev.disc_jockey.wax.core.WaxDiscVault");
            for (java.lang.reflect.Method m : v.getDeclaredMethods()) {
                if (!java.lang.reflect.Modifier.isStatic(m.getModifiers())) continue;
                if (m.getName().equals("load") && m.getParameterCount() == 2 && m.getParameterTypes()[1] == String.class) {
                    Object r = m.invoke(null, server, discId);
                    if (r instanceof byte[] b) return b;
                }
            }
        } catch (Throwable t) { System.out.println("[wax] bag vault: " + t); }
        return null;
    }

    /** DJ_263_BAGCUSTOM: 原始字节交给 WaxPlayer 的 magic 分流, entityId 天然跟随玩家. */
    private static boolean playCustom(Player player, String entry) {
        byte[] data = vaultBytes(discIdOf(entry));
        if (data == null || data.length == 0) { System.out.println("[wax] bag custom: no vault data for " + discIdOf(entry)); return false; }
        String[] f = fields(entry);
        int range = f.length > 3 ? parseInt(f[3], 64) : 64;
        int ref = f.length > 4 ? parseInt(f[4], 16) : 16;
        boolean loop = f.length > 5 && Boolean.parseBoolean(f[5]);
        int ld = f.length > 6 ? parseInt(f[6], 0) : 0;
        try {
            Class<?> w = Class.forName("semmiedev.disc_jockey.wax.audio.WaxPlayer");
            w.getMethod("playFromBag", int.class, byte[].class, int.class, int.class, boolean.class, int.class)
             .invoke(null, player.getId(), data, range, ref, loop, ld);
            System.out.println("[wax] bag custom play: " + discIdOf(entry) + " bytes=" + data.length + " entity=" + player.getId());
            return true;
        } catch (Throwable t) { System.out.println("[wax] bag custom play failed: " + t); return false; }
    }

    private static int parseInt(String s, int d) { try { return Integer.parseInt(s); } catch (Throwable ignored) { return d; } }

    /** 切歌前统一停掉三种出声口. */
    private static void stopAll(Player player) {
        try { semmiedev.disc_jockey.gui.screen.WaxDirectSound.stop(); } catch (Throwable ignored) {}
        try { Class.forName("semmiedev.disc_jockey.wax.audio.WaxNbsBridge").getMethod("stop").invoke(null); } catch (Throwable ignored) {}
        try { Class.forName("semmiedev.disc_jockey.wax.audio.WaxPlayer").getMethod("stopFromBag", int.class).invoke(null, player.getId()); } catch (Throwable ignored) {}
    }

    public static boolean hasDiscInInventory(Player player) {
        if (isDisc(player.getOffhandItem())) return true;
        try {
            Inventory inv = player.getInventory();
            for (int i = 0; i < inv.getContainerSize(); i++) if (isDisc(inv.getItem(i))) return true;
        } catch (Throwable ignored) {}
        return false;
    }

    /** DJ_263_BAGCUSTOM: 用袋内 8 字段还原等价 CUSTOM_DATA, 叠加层/color(alpha)/redstone 全回来. */
    private static ItemStack discStack(String entry) {
        String[] f = fields(entry);
        String id = f[0];
        if (f.length == 1 && id.startsWith("minecraft:")) {
            String item = id.substring("minecraft:".length());
            try {
                Object got = net.minecraft.core.registries.BuiltInRegistries.ITEM.get(Identifier.fromNamespaceAndPath("minecraft", item));
                if (got instanceof java.util.Optional<?> o && o.isPresent()) {
                    Object v = o.get();
                    if (v instanceof net.minecraft.world.item.Item it) return new ItemStack(it);
                    if (v instanceof net.minecraft.core.Holder<?> h && h.value() instanceof net.minecraft.world.item.Item it2) return new ItemStack(it2);
                }
            } catch (Throwable ignored) {}
        }
        if (f.length >= 2) {
            try {
                CompoundTag nbt = new CompoundTag();
                nbt.putString("discId", id);
                nbt.putString("songName", f[1].isEmpty() ? id : f[1]);
                nbt.putInt("color", f.length > 2 ? parseInt(f[2], 0xFF888888) : 0xFF888888);
                nbt.putInt("range", f.length > 3 ? parseInt(f[3], 64) : 64);
                nbt.putInt("refDistance", f.length > 4 ? parseInt(f[4], 16) : 16);
                nbt.putBoolean("loop", f.length > 5 && Boolean.parseBoolean(f[5]));
                nbt.putInt("loopDelay", f.length > 6 ? parseInt(f[6], 0) : 0);
                nbt.putInt("redstone", f.length > 7 ? parseInt(f[7], 0) : 0);
                ItemStack s = new ItemStack(WaxRegistry.WRITTEN_DISC.get());
                s.set(DataComponents.CUSTOM_DATA, CustomData.of(nbt));
                return s;
            } catch (Throwable t) { System.out.println("[wax] bag restore: " + t); }
        }
        return ItemStack.EMPTY;
    }

    public static void insert(Player player, ItemStack bagStack) {
        ItemStack src = ItemStack.EMPTY;
        InteractionHand srcHand = null;
        int slot = -1;
        ItemStack off = player.getOffhandItem();
        if (isDisc(off)) { src = off; srcHand = InteractionHand.OFF_HAND; }
        if (src.isEmpty()) {
            try {
                Inventory inv = player.getInventory();
                for (int i = 0; i < inv.getContainerSize(); i++) {
                    ItemStack s = inv.getItem(i);
                    if (isDisc(s)) { src = s; slot = i; break; }
                }
            } catch (Throwable t) { System.out.println("[wax] bag inv: " + t); }
        }
        if (src.isEmpty()) { player.sendSystemMessage(Component.literal("[wax] 袋: 背包里没有唱片可塞")); return; }
        String entry = idOf(src);
        CompoundTag t = tag(bagStack);
        String old = t.getStringOr(KEY, "");
        t.putString(KEY, old.isEmpty() ? entry : old + SEP + entry);
        save(bagStack, t);
        if (src.getCount() <= 1) {
            if (srcHand != null) player.setItemInHand(srcHand, ItemStack.EMPTY);
            if (slot >= 0) player.getInventory().setItem(slot, ItemStack.EMPTY);
        } else {
            src.shrink(1);
            if (slot >= 0) player.getInventory().setItem(slot, src);
        }
        System.out.println("[wax] bag insert: " + entry + " total=" + list(bagStack).length);
        player.sendSystemMessage(Component.literal("[wax] 已塞入 " + songNameOf(entry) + "，共 " + list(bagStack).length + " 张"));
    }

    public static void playNext(Player player, ItemStack bagStack) {
        String[] songs = list(bagStack);
        if (songs.length == 0) { player.sendSystemMessage(Component.literal("[wax] 袋是空的，Shift+右键塞唱片")); return; }
        CompoundTag t = tag(bagStack);
        int i = t.getIntOr("idx", 0);
        if (i < 0 || i >= songs.length) i = 0;
        String entry = songs[i];
        t.putInt("idx", (i + 1) % songs.length);
        save(bagStack, t);
        stopAll(player);
        String track = resolveTrack(entry);
        System.out.println("[wax] bag resolve: " + entry + " -> " + track);
        if (!isCustom(entry) || !playCustom(player, entry)) {
            semmiedev.disc_jockey.gui.screen.WaxDirectSound.play(track, true);
        }
        System.out.println("[wax] bag play: " + entry + " (" + (i + 1) + "/" + songs.length + ")");
        player.sendSystemMessage(Component.literal("[wax] 播放 " + (i + 1) + "/" + songs.length + ": " + songNameOf(entry)));
    }

    public static void extract(Player player, ItemStack bagStack) {
        String[] songs = list(bagStack);
        if (songs.length == 0) { player.sendSystemMessage(Component.literal("[wax] 袋是空的")); return; }
        String entry = songs[songs.length - 1];
        ItemStack out = discStack(entry);
        if (out.isEmpty()) { player.sendSystemMessage(Component.literal("[wax] 无法还原唱片: " + entry)); return; }
        boolean added = false;
        try { added = player.getInventory().add(out); } catch (Throwable ignored) {}
        if (!added) { try { added = player.addItem(out); } catch (Throwable ignored) {} }
        if (!added) { player.sendSystemMessage(Component.literal("[wax] 背包满了, 无法取出")); return; }
        String[] rest = java.util.Arrays.copyOf(songs, songs.length - 1);
        CompoundTag t = tag(bagStack);
        t.putString(KEY, String.join(SEP, rest));
        if (t.getIntOr("idx", 0) >= rest.length) t.putInt("idx", 0);
        save(bagStack, t);
        stopAll(player);
        System.out.println("[wax] bag extract: " + entry + " total=" + rest.length);
        player.sendSystemMessage(Component.literal("[wax] 已取出 " + songNameOf(entry) + "，剩 " + rest.length + " 张"));
    }
}
