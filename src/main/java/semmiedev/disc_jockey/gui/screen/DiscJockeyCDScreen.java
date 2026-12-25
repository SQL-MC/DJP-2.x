package semmiedev.disc_jockey.gui.screen;

import java.lang.reflect.Method;
import java.util.List;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
// DJ_263_BAG2: 补 import; WaxPocketBag 用 Item.getDescriptionId().

/** DJ_CD_V2 / DJ_264_WIDGET: 26.4 两阶段 GUI 下用真实 Widget(Button 行)构建列表. */
public class DiscJockeyCDScreen extends Screen {
    public static String SELECTED;
    private static List<String> TRACKS;
    private int page = 0;
    private static final int ROWS = 12;
    private static final int ROW_H = 20;

    /** DJ_263_BURN: 从 WaxImportScreen 打开时带入实例, 供确定时接回刻录链路. */
    private final Object owner;
    public DiscJockeyCDScreen() { this(null); }
    public DiscJockeyCDScreen(Object owner) {
        super(Component.literal("Disc Jockey CD - Vanilla Tracks"));
        this.owner = owner;
    }

    @Override
    protected void init() {
        /** DJ_263_SPLIT: 唱片类与 原版music类 分收再合并, 两类都不会因判据收窄而丢. */
        if (TRACKS == null || TRACKS.isEmpty()) { // DJ_263_CACHEHEAL: 空列表也重算
            java.util.List<String> discs = new java.util.ArrayList<>();
            java.util.List<String> all = WaxFollowSound.available();
            java.util.List<String> discTracks = new java.util.ArrayList<>();
            java.util.List<String> musicTracks = new java.util.ArrayList<>();
            for (String s : all) {
                String k = s.toLowerCase(java.util.Locale.ROOT);
                boolean isDisc = k.startsWith("records/") || k.startsWith("music_disc/") || k.contains("music_disc.") || k.startsWith("music_disc_");
                if (isDisc) { discTracks.add(s); continue; }
                boolean isMusic = k.startsWith("music/") || k.contains("music.");
                if (isMusic) musicTracks.add(s);
            }
            discs.addAll(discTracks);
            discs.addAll(musicTracks);
            if (!discs.isEmpty()) TRACKS = discs; // DJ_263_CACHEHEAL: 空结果不落死缓存, 下次 init 再拉
            System.out.println("[wax] CD W available=" + all.size() + " disc=" + discTracks.size() + " music=" + musicTracks.size() + " total=" + discs.size());
        }
        int total = (TRACKS == null) ? 0 : TRACKS.size();
        int w = Math.max(160, this.width - 16);
        int maxPage = Math.max(0, (total - 1) / ROWS);
        if (page > maxPage) page = maxPage;
        if (page < 0) page = 0;
        for (int i = 0; i < ROWS; i++) {
            int idx = page * ROWS + i;
            if (idx >= total) break;
            final String s = TRACKS.get(idx);
            boolean sel = s.equals(SELECTED);
            this.addRenderableWidget(Button.builder(Component.literal((sel ? "> " : "") + pretty(s)), b -> {
                SELECTED = s;
                WaxDirectSound.play(s);
                rebuild();
            }).pos(8, 30 + i * ROW_H).size(w, ROW_H - 2).build());
        }
        if (total == 0) {
            this.addRenderableWidget(Button.builder(
                Component.literal("0 tracks - check [wax] CD log"), b -> {}).pos(8, 30).size(w, 20).build());
        }
        int y = Math.max(30 + ROWS * ROW_H, this.height - 24);
        this.addRenderableWidget(Button.builder(Component.literal("<"), b -> { page--; rebuild(); }).pos(8, y).size(24, 20).build());
        this.addRenderableWidget(Button.builder(Component.literal(">"), b -> { page++; rebuild(); }).pos(36, y).size(24, 20).build());
        this.addRenderableWidget(Button.builder(Component.literal("确定"), b -> { if (SELECTED != null) { burnOriginal(SELECTED); WaxDirectSound.play(SELECTED); } this.onClose(); }).pos(64, y).size(52, 20).build());
        this.addRenderableWidget(Button.builder(Component.literal("Stop"), b -> WaxDirectSound.stop()).pos(120, y).size(48, 20).build());
        this.addRenderableWidget(Button.builder(Component.literal("Close"), b -> this.onClose()).pos(172, y).size(48, 20).build());
        this.addRenderableWidget(Button.builder(Component.literal(
            "tracks=" + total + " page=" + (page + 1) + " sel=" + (SELECTED == null ? "-" : SELECTED)),
            b -> {}).pos(224, y).size(Math.max(80, w - 216), 20).build());
    }



    /** DJ_263_SPLIT: 唱片类判据, 判据块与确定分流共用一份, 不再各写一套. */
    private static boolean isDiscTrack(String s) {
        String k = s.toLowerCase(java.util.Locale.ROOT);
        String tail = k.contains(":") ? k.substring(k.lastIndexOf(':') + 1) : (k.contains(".") ? k.substring(k.lastIndexOf('.') + 1) : k);
        return k.contains("disc") || k.contains("record") || k.contains("jukebox") || k.contains("song")
            || tail.equals("11") || tail.equals("13") || tail.equals("blocks") || tail.equals("cat")
            || tail.equals("chirp") || tail.equals("far") || tail.equals("mall") || tail.equals("mellohi")
            || tail.equals("op") || tail.equals("stal") || tail.equals("strad") || tail.equals("wait")
            || tail.equals("ward") || tail.equals("pigstep") || tail.equals("otherside") || tail.equals("relic")
            || tail.equals("5") || tail.equals("creator") || tail.equals("creator_music_box")
            || tail.equals("precipice") || tail.equals("tears");
    }
    /** DJ_263_CDUI: 把原始音源 id 显示成可读歌名. */
    private static String pretty(String s) {
        String k = s.toLowerCase(java.util.Locale.ROOT);
        String tail = k.contains(":") ? k.substring(k.lastIndexOf(':') + 1) : (k.contains(".") ? k.substring(k.lastIndexOf('.') + 1) : k);
        tail = tail.replace('_', ' ').replace('/', ' '); // DJ_263_EXACT2
        String[] w = tail.split(" ");
        StringBuilder sb = new StringBuilder();
        for (String x : w) {
            if (x.isEmpty()) continue;
            if (sb.length() > 0) sb.append(' ');
            sb.append(Character.toUpperCase(x.charAt(0))).append(x.substring(1));
        }
        return sb.length() == 0 ? s : sb.toString();
    }

    /** DJ_263_SOUND2: 唱片类 -> 物品名走 WaxVanillaRequest.replaceInHand; BGM -> 事件名走 WAXVAN01 刻录链. */
    private static void replaceInHand(String id) {
        try {
            String item = WaxDirectSound.itemName(id);
            if (item != null) {
                net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.send(
                    new semmiedev.disc_jockey.wax.net.WaxVanillaRequest(item));
                System.out.println("[wax] CD replace: vanilla disc item " + item);
                return;
            }
            String e = WaxDirectSound.eventId(id);
            net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.send(
                new semmiedev.disc_jockey.wax.net.WaxImportDone(new java.util.UUID(0L, 0L), pretty(id), 32, 16, e, false, 0));
            System.out.println("[wax] CD replace: sent vanilla burn " + e);
        } catch (Throwable t) { System.out.println("[wax] CD replace: " + t); }
    }

    /** DJ_263_ORIGBURN2: 唱片类直接给原版物品; BGM 走完整上传刻录链, key 带 uid 唯一化. */
    private static void burnOriginal(String id) {
        try {
            String item = WaxDirectSound.itemName(id);
            if (item != null) {
                net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.send(
                    new semmiedev.disc_jockey.wax.net.WaxVanillaRequest(item));
                System.out.println("[wax] orig burn: vanilla disc item " + item);
                return;
            }
            String event = WaxDirectSound.eventId(id);
            if (event == null) { System.out.println("[wax] orig burn: no event"); return; }
            String pth = event.contains(":") ? event.substring(event.indexOf(':') + 1) : event;
            // DJ_263_EXACT: 保留具体曲目路径; key 已由纯 uid 保证合法
            byte[] data = semmiedev.disc_jockey.wax.audio.WaxVanillaPlay.wrap(id); // DJ_263_ORIGPARSE
            if (data == null || data.length == 0) { System.out.println("[wax] orig burn: wrap empty"); return; }
            java.util.UUID uid = java.util.UUID.randomUUID();
        String key = "waxbgm_" + uid.toString().replace("-", ""); // DJ_263_KEYUUID
            int size = 1048576;
            int total = (int) Math.ceil(data.length / (double) size);
            for (int i = 0; i < total; i++) {
                int off = i * size;
                byte[] c = java.util.Arrays.copyOfRange(data, off, Math.min(data.length, off + size));
                net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.send(
                    new semmiedev.disc_jockey.wax.net.WaxUploadChunk(uid, i, total, c));
            }
            net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.send(
                new semmiedev.disc_jockey.wax.net.WaxImportDone(uid, pretty(id), 32, 16, key, false, 0));
            System.out.println("[wax] orig burn: " + pth + " key=" + key + " bytes=" + data.length + " chunks=" + total);
        } catch (Throwable t) { System.out.println("[wax] orig burn: " + t); }
    }
    /** 26.4 Screen 重建方法按形状撞, 不硬编 API 名. */
    private void rebuild() {
        try {
            Method m = Screen.class.getDeclaredMethod("rebuildWidgets");
            m.setAccessible(true);
            m.invoke(this);
            return;
        } catch (Throwable ignored) {}
        try {
            Method m = Screen.class.getDeclaredMethod("clearWidgets");
            m.setAccessible(true);
            m.invoke(this);
            init();
        } catch (Throwable ignored) {}
    }

    @Override
    public boolean isPauseScreen() { return false; }
    @Override
    public void onClose() { super.onClose(); }
}
