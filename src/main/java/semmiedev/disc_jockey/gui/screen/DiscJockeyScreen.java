package semmiedev.disc_jockey.gui.screen;



import semmiedev.disc_jockey.gui.screen.spectrum.SpectrumRendererManager;
import me.shedaniel.autoconfig.AutoConfigClient;
import java.nio.file.StandardCopyOption;   
import java.nio.file.StandardOpenOption;
import java.util.stream.Stream;            
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import java.lang.reflect.Method;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSelectionList;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import semmiedev.disc_jockey.util.BlitCompat;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.core.BlockPos;
import semmiedev.disc_jockey.*;
import semmiedev.disc_jockey.gui.SongListWidget;
import semmiedev.disc_jockey.gui.SongTimeSliderWidget;

import java.awt.Desktop;
import java.awt.EventQueue;
import java.awt.FileDialog;
import java.awt.Frame;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.stream.Collectors;

public class DiscJockeyScreen extends Screen {

    // DJ_GUI47: global play/preview survives closing the GUI. Keep transport
    
    private static boolean djRun47(Object obj) {
        if (obj == null) return false;
        try {
            java.lang.reflect.Field f = obj.getClass().getField("running");
            return f.getBoolean(obj);
        } catch (Throwable ignored) { return false; }
    }
    private static boolean djTransport47() {
        try { if (djRun47(Main.PREVIEWER)) return true; } catch (Throwable ignored) {}
        try { return djRun47(Main.SONG_PLAYER); } catch (Throwable ignored) {}
        return false;
    }
    
    public SongListWidget getSongListWidget() {
            return songListWidget;
        }
    private static final Path NBS_SOURCE = Paths.get("D:/songs/songs");

    
    private static String encodePath(String path) {
        if (path == null || path.isEmpty()) return path;
        StringBuilder sb = new StringBuilder(path.length() + 16);
        String[] segs = path.split("/", -1);
        try {
            for (int i = 0; i < segs.length; i++) {
                if (i > 0) sb.append('/');
                sb.append(java.net.URLEncoder.encode(segs[i], "UTF-8").replace("+", "%20"));
            }
        } catch (java.io.UnsupportedEncodingException e) {
            return path;
        }
        return sb.toString();
    }

    private static final String GITHUB_API = "https://api.github.com/repos/SQL-MC/Nbs/git/trees/main?recursive=1";
    private static final String RAW_BASE  = "https://raw.githubusercontent.com/SQL-MC/Nbs/main/";

    private void downloadNbsFromGithub() {
        File dest = Main.songsFolder;
        if (dest == null) { Main.LOGGER.warn("[DJ] Main.songsFolder 未初始化"); return; }
        Path destDir = dest.toPath();
        try { Files.createDirectories(destDir); } catch (IOException e) {
            Main.LOGGER.warn("[DJ] 创建目标目录失败: {}", e.getMessage()); return;
        }

        new Thread(() -> {
            java.util.List<String> nbsFiles = new java.util.ArrayList<>();
            try {
                
                String treeJson = httpGet(GITHUB_API);
                nbsFiles = parseTree(treeJson);
            } catch (IOException e) {
                Main.LOGGER.warn("[DJ] 获取 GitHub 文件列表失败: {}", e.getMessage());
                minecraft.execute(() -> minecraft.gui.chatListener().handleSystemMessage(
                        Component.literal("§c[DiscJockey] 连接 GitHub 失败: " + e.getMessage()), false));
                return;
            }

            if (nbsFiles.isEmpty()) {
                minecraft.execute(() -> minecraft.gui.chatListener().handleSystemMessage(
                        Component.translatable("disc_jockey.lit.387ed4b252"), false));
                return;
            }

            
            int ok = 0, fail = 0;
            for (String path : nbsFiles) {
                String name = path.substring(path.lastIndexOf('/') + 1);
                try {
                    String url = RAW_BASE + encodePath(path);   
                    java.net.URL u = new java.net.URL(url);
                    Path out = destDir.resolve(name);
                    try (java.io.InputStream in = u.openStream();
                         java.io.OutputStream os = Files.newOutputStream(out,
                                 StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING)) {
                        byte[] buf = new byte[8192];
                        int n;
                        while ((n = in.read(buf)) > 0) os.write(buf, 0, n);
                    }
                    ok++;
                } catch (IOException e) {
                    fail++;
                    Main.LOGGER.warn("[DJ] 下载失败 {}: {} for URL: {}", name, e.getMessage(), RAW_BASE + encodePath(path));
                }
            }
            int fOk = ok, fFail = fail;
            Main.LOGGER.info("[DJ] GitHub 下载完成：成功 {} 个，失败 {} 个", fOk, fFail);
            minecraft.execute(() -> {
                SongLoader.loadSongs();
                awaitSongReload();
                minecraft.gui.chatListener().handleSystemMessage(
                        Component.literal("§a[DiscJockey] 下载完成：成功 " + fOk + "，失败 " + fFail), false);
            });
        }, "DJ-GithubNbs").start();
    }

    
    private java.util.List<String> parseTree(String json) {
        java.util.List<String> list = new java.util.ArrayList<>();
        // 找所有 "path":"..." 字段
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("\"path\"\\s*:\\s*\"([^\"]+)\"")
                .matcher(json);
        while (m.find()) {
            String p = m.group(1);
            if (p.startsWith("songs/") && p.toLowerCase().endsWith(".nbs")) {
                list.add(p);
            }
        }
        return list;
    }

    
    private String httpGet(String urlStr) throws IOException {
        java.net.URL url = new java.net.URL(urlStr);
        java.net.HttpURLConnection conn = (java.net.HttpURLConnection) url.openConnection();
        conn.setConnectTimeout(15_000);
        conn.setReadTimeout(30_000);
        conn.setRequestProperty("User-Agent", "DiscJockey/2.6.3");   
        conn.setRequestProperty("Accept", "application/vnd.github+json");
        int code = conn.getResponseCode();
        if (code != 200) throw new IOException("HTTP " + code + " for " + urlStr);
        try (java.io.InputStream in = conn.getInputStream();
             java.util.Scanner s = new java.util.Scanner(in, "UTF-8").useDelimiter("\\A")) {
            return s.hasNext() ? s.next() : "";
        }
    }

    
    private void awaitSongReload() {
        if (SongLoader.loadingSongs) {
            minecraft.execute(() -> awaitSongReload());
            return;
        }
        markSongsDirty();   
    }

    
    private void rebuildSongList() {
        if (this.songListWidget == null) return;
        java.util.List<SongListWidget.SongEntry> entries = new java.util.ArrayList<>();
        for (int i = 0; i < SongLoader.SONGS.size(); i++) {
            entries.add(new SongListWidget.SongEntry(SongLoader.SONGS.get(i), i));
        }
        songListWidget.safeReplaceEntries(entries);
    }
    
    private Screen parent = null;

    public void setParent(Screen parent) { this.parent = parent; }
    
    private static final MutableComponent
            SELECT_SONG = Component.translatable(Main.MOD_ID + ".screen.select_song"),
            PLAY = Component.translatable(Main.MOD_ID + ".screen.play"),
            PLAY_STOP = Component.translatable(Main.MOD_ID + ".screen.play.stop"),
            PREVIEW = Component.translatable(Main.MOD_ID + ".screen.preview"),
            PREVIEW_STOP = Component.translatable(Main.MOD_ID + ".screen.preview.stop"),
            DROP_HINT = Component.translatable(Main.MOD_ID + ".screen.drop_hint").withStyle(ChatFormatting.GRAY),
            SONGSTATE_PLAYING = Component.translatable(Main.MOD_ID + ".screen.songstate.playing")
                    .withStyle(s -> s.withItalic(true).withColor(0xDDDDDD)),
            SONGSTATE_PAUSED = Component.translatable(Main.MOD_ID + ".screen.songstate.paused")
                    .withStyle(s -> s.withItalic(true).withColor(0xDDDDDD)),
            SONGSTATE_FINISHED = Component.translatable(Main.MOD_ID + ".screen.songstate.finished")
                    .withStyle(s -> s.withItalic(true).withColor(0xDDDDDD)),
            SONGSTATE_STOPPED = Component.translatable(Main.MOD_ID + ".screen.songstate.stopped")
                    .withStyle(s -> s.withItalic(true).withColor(0xDDDDDD)),
            SONGSTATE_TUNING = Component.translatable(Main.MOD_ID + ".screen.songstate.tuning")
                    .withStyle(s -> s.withItalic(true).withColor(0xDDDDDD)),
            PLEASE_SELECT_SONG = Component.translatable(Main.MOD_ID + ".screen.please_select_song")
                    .withStyle(s -> s.withItalic(true)),
            CONFIG = Component.translatable(Main.MOD_ID + ".screen.config");

    private StringWidget songTitle;
    private StringWidget songState;
    private CycleBtn<Boolean> playPauseButton;
    private Button stopButton;
    private SongTimeSliderWidget timeBar;
    private Button configButton;

    
    private CycleBtn<SpectrumRendererManager.Style> spectrumStyleButton;

    private CycleBtn<Boolean> lyricsToggleButton;      
    private CycleBtn<Boolean> lyricsOutputButton;      // 公屏/私聊
    private Button lyricsOffsetMinusButton;                
    private net.minecraft.client.gui.components.EditBox lyricsOffsetEditBox; 
    private Button lyricsOffsetPlusButton;                 
    
    
    private static final Float[] SPEED_VALUES = { 0.5F, 0.75F, 1.0F, 1.25F, 1.5F };
    
    private static final Integer[] TRANSPOSE_VALUES = { -12, -6, -3, 0, 3, 6, 12 };

    
    private static final boolean FORCE_FALLBACK_CONFIG_SCREEN = true; 

    
    
    private static final int MAX_GLOBAL_SOUNDS_PER_TICK = 6;
    
    private static final float GLOBAL_VOLUME = 2.0F;
    
    private static final boolean GLOBAL_MUTE_FEEDBACK = true;
    
    private static final boolean GLOBAL_FEEDBACK_RESTORE = true;
    
    private static final int GLOBAL_CHAT_LEVEL = 0;
    
    private static final String[] NOTE_SOUND = {
            "minecraft:block.note_block.harp",
            "minecraft:block.note_block.bass",
            "minecraft:block.note_block.basedrum",
            "minecraft:block.note_block.snare",
            "minecraft:block.note_block.hat",
            "minecraft:block.note_block.guitar",
            "minecraft:block.note_block.flute",
            "minecraft:block.note_block.bell",
            "minecraft:block.note_block.chime",
            "minecraft:block.note_block.xylophone",
            "minecraft:block.note_block.iron_xylophone",
            "minecraft:block.note_block.cow_bell",
            "minecraft:block.note_block.didgeridoo",
            "minecraft:block.note_block.bit",
            "minecraft:block.note_block.banjo",
            "minecraft:block.note_block.pling"
    };
    
    private static final int SPECTRUM_BINS = 16;

    private CycleBtn<Float> speedButton;
    private Button refreshSongsButton;
    private CycleBtn<Integer> transposeButton;

    
    private Button globalPlayButton;
    private static volatile boolean globalFeedbackMuted = false;
    private static volatile boolean globalPlaying = false;
    private static volatile long djGlobalSeekMs = -1L;
    public static void djGlobalSeekMillis(long ms) {
        if (!globalPlaying || ms < 0L) return;
        djGlobalSeekMs = ms;
        try {
            java.lang.reflect.Field djF = DiscJockeyScreen.class.getDeclaredField("djGlobalT0");
            djF.setAccessible(true);
            if (djF.getLong(null) >= 0L) djF.setLong(null, System.currentTimeMillis() - ms);
        } catch (Throwable ignored) {}
    }
    public static long djConsumeGlobalSeekMs() {
        long v = djGlobalSeekMs; djGlobalSeekMs = -1L; return v;
    }
    public static void djYieldGlobal() { if (globalPlaying) stopGlobalPlay(); }
    private static Thread globalPlayThread = null;
    
    private static String globalPlaySongName = null;
    private static volatile Song globalPlaySong = null;
    private static volatile long djGlobalMs = -1L;
    public static Song djGlobalLrcSong() { return globalPlaying ? globalPlaySong : null; }
    public static long djGlobalLrcMillis() { return globalPlaying ? djGlobalMs : -1L; }
    private static Song djActiveSong() {
        Song g = djGlobalLrcSong();
        return g != null ? g : Main.SONG_PLAYER.song;
    }

    
    
    
    
    
    
    
    

    
    private static final float  GLOBAL_PEAK_ENERGY   = 0.85F;
    
    private static final float  GLOBAL_VELOCITY_VAR  = 0.35F;
    
    private static final double GLOBAL_DECAY_PER_SEC = Math.pow(0.6D, 20.0D);
    
    private static final float  GLOBAL_FALL_SPEED    = 1.0F;
    
    private static final float  GLOBAL_ATTACK        = 0.45F;
    
    private static final float  GLOBAL_SPILL_1       = 0.28F;
    private static final float  GLOBAL_SPILL_2       = 0.10F;
    
    private static final int    GLOBAL_BAND_MODE     = 0;
    
    private static final boolean GLOBAL_SPECTRUM_DEBUG = false;
    
    private static final boolean GLOBAL_FEED_HUD     = true;
    
    private static final long   SPECTRUM_RETRY_MS    = 2000L;

    private static volatile boolean globalSpectrumActive = false;
    
    private static final float[] globalLevels = new float[SPECTRUM_BINS];
    
    private static final float[] globalTarget = new float[SPECTRUM_BINS];
    private static volatile long globalLastTickNanos = 0L;
    
    private static volatile Object cachedSpectrum = null;
    private static volatile long lastSpectrumLookupMs = 0L;
    
    private static Thread globalSpectrumThread = null;
    private static final Object LEVEL_LOCK = new Object();

    private SongListWidget songListWidget;

    // ---- DJ_GUI2: 跨 26.3 / 26.4 通用控件状态整理（自适应补丁注入） ----
    private Button djLyricsPanelButton, djToolsPanelButton;
    private Button editButton, exportMidiButton, exportWavButton, downloadNbsButton, importMidiButton;
    private StringWidget midiPathHint;
    private boolean djLyricsOpen = false, djToolsOpen = false;
    private volatile boolean djWavExporting = false;
    private Button playButton, previewButton;
    private boolean shouldFilter;
    private String query = "";
    private String lastShownKey = null;
    private void saveConfig() {
        try {
            Main.configHolder.save();
        } catch (Throwable t) {
            Main.LOGGER.warn("[DJ] 配置保存失败：{}", t.getMessage());
        }
    }

    

    private void adjustLyricsOffset(long delta) {
        Song playing = djActiveSong();
        if (playing == null || playing.lyrics == null) {
            this.minecraft.gui.chatListener().handleSystemMessage(
                    Component.translatable("disc_jockey.lit.270010db7c"), false);
            return;
        }
        long newOffset = playing.lyrics.offsetMillis() + delta;
        try {
            playing.lyrics.setOffsetMillis(newOffset);   
        } catch (IOException e) {
            Main.LOGGER.warn("[DJ] 歌词偏移写入失败：{}", e.getMessage());
            this.minecraft.gui.chatListener().handleSystemMessage(
                    Component.translatable("disc_jockey.lit.a5dce73134"), false);
            return;
        }
        saveConfig();
        refreshOffsetDisplay();
        this.minecraft.gui.chatListener().handleSystemMessage(
                Component.literal("§a[DiscJockey] 歌词偏移: §f" + (newOffset / 1000.0) + "s §7(已保存)"),
                false);
    }



    
    // 26.3 的 active/visible 是 public，26.4 改成 protected；
    
    
    private static Object djStaticField(String n) {
        try {
            java.lang.reflect.Field f = Main.class.getDeclaredField(n);
            f.setAccessible(true);
            return f.get(null);
        } catch (Throwable ignored) { return null; }
    }
    private static Object djObjField(Object o, String n) {
        if (o == null) return null;
        try {
            for (Class<?> c = o.getClass(); c != null; c = c.getSuperclass()) {
                try {
                    java.lang.reflect.Field f = c.getDeclaredField(n);
                    f.setAccessible(true);
                    return f.get(o);
                } catch (NoSuchFieldException ignored) {}
            }
        } catch (Throwable ignored) {}
        return null;
    }
    private static boolean djBoolField(Object o, String n) {
        Object v = djObjField(o, n);
        return v instanceof Boolean ? (Boolean) v : v != null;
    }
    private static Object djWidget(Object w) {
        if (w == null) return null;
        try { return w.getClass().getMethod("button").invoke(w); }
        catch (Throwable ignored) { return w; }
    }
    private static void djSet(Object w, String field, boolean v) {
        Object t = djWidget(w);
        if (t == null) return;
        try {
            for (Class<?> c = t.getClass(); c != null; c = c.getSuperclass()) {
                try {
                    java.lang.reflect.Field f = c.getDeclaredField(field);
                    f.setAccessible(true);
                    f.setBoolean(t, v);
                    return;
                } catch (NoSuchFieldException ignored) {}
            }
        } catch (Throwable ignored) {}
    }

    
    private void djRefreshControls() {
        Object sel = null;
        try { sel = songListWidget.getClass().getMethod("getSelected").invoke(songListWidget); }
        catch (Throwable ignored) {}
        
        // clears the widget's internal selected reference but NOT SongEntry.selected,
        
        
        
        
        try {
            SongListWidget.SongEntry djFlagged = null;
            int djFlagCount = 0;
            for (Song s : SongLoader.SONGS) {
                if (s != null && s.entry != null && s.entry.selected) { djFlagged = s.entry; djFlagCount++; }
            }
            if (sel == null && djFlagCount == 1 && djFlagged != null) {
                try { songListWidget.setSelected(djFlagged); sel = djFlagged; } catch (Throwable ignored) {}
            }
            if (sel == null && djFlagCount > 1) {
                for (Song s : SongLoader.SONGS) {
                    if (s != null && s.entry != null) s.entry.selected = false;
                }
            }
            for (Song s : SongLoader.SONGS) {
                if (s != null && s.entry != null && s.entry != sel) s.entry.selected = false;
            }
            if (sel instanceof SongListWidget.SongEntry) ((SongListWidget.SongEntry) sel).selected = true;
        } catch (Throwable ignored) {}
        boolean hasSong = sel != null && djObjField(sel, "song") != null;
        Object sp = djStaticField("SONG_PLAYER");
        Object pv = djStaticField("PREVIEWER");
        Object cur = djObjField(sp, "song");
        boolean playing = cur != null || djBoolField(sp, "running");
        boolean previewing = djBoolField(pv, "running");
        boolean hasLyrics = djActiveSong() != null && djActiveSong().lyrics != null;

        
        djSet(playButton, "active", hasSong || playing || djTransport47());
        djSet(previewButton, "active", hasSong || previewing || djTransport47());
        djSet(editButton, "active", hasSong);
        djSet(exportMidiButton, "active", hasSong);
        djSet(exportWavButton, "active", hasSong && !djWavExporting);
        djSet(globalPlayButton, "active", hasSong || (globalPlaying || djBoolField(this, "globalPlaying")));
        
        djSet(playPauseButton, "active", playing || songNoteCount(Main.PREVIEWER.getInstance().getSong()) > 0);
        djSet(stopButton, "active", playing || songNoteCount(Main.PREVIEWER.getInstance().getSong()) > 0 || djTransport47());

        
        djSet(lyricsToggleButton, "visible", djLyricsOpen);
        djSet(lyricsOutputButton, "visible", djLyricsOpen);
        djSet(lyricsOffsetMinusButton, "visible", djLyricsOpen);
        djSet(lyricsOffsetEditBox, "visible", djLyricsOpen);
        djSet(lyricsOffsetPlusButton, "visible", djLyricsOpen);
        djSet(lyricsOffsetMinusButton, "active", djLyricsOpen && hasLyrics);
        djSet(lyricsOffsetEditBox, "active", djLyricsOpen && hasLyrics);
        djSet(lyricsOffsetPlusButton, "active", djLyricsOpen && hasLyrics);
        if (!djLyricsOpen && lyricsOffsetEditBox != null) {
            try {
                java.lang.reflect.Method m = lyricsOffsetEditBox.getClass().getMethod("setFocused", boolean.class);
                m.invoke(lyricsOffsetEditBox, false);
            } catch (Throwable ignored) {}
        }

        
        djSet(downloadNbsButton, "visible", djToolsOpen);
        djSet(exportWavButton, "visible", djToolsOpen);
        djSet(exportMidiButton, "visible", djToolsOpen);
        djSet(importMidiButton, "visible", djToolsOpen);
        djSet(midiPathHint, "visible", djToolsOpen);

        if (djLyricsPanelButton != null)
            djLyricsPanelButton.setMessage(Component.translatable(djLyricsOpen ? "disc_jockey.screen.lyrics.panel.open2" : "disc_jockey.screen.lyrics.panel.open"));
        if (djToolsPanelButton != null)
            djToolsPanelButton.setMessage(Component.translatable(djToolsOpen ? "disc_jockey.screen.tools.panel.open2" : "disc_jockey.screen.tools.panel.open"));
    }

    private void refreshOffsetDisplay() {
        djRefreshControls();
        if (lyricsOffsetEditBox == null) return;
        if (lyricsOffsetEditBox.isFocused()) return;   
        Song playing = djActiveSong();
        long offset = (playing != null && playing.lyrics != null) ? playing.lyrics.offsetMillis() : 0L;
        lyricsOffsetEditBox.setValue(String.format("%+d", offset));
    }
    
    private float[] smoothedLevels = new float[16];

    
    
    public DiscJockeyScreen() {
        super(Main.NAME);
        this.parent = null;
    }

    
    public DiscJockeyScreen(Screen parent) {
        super(Main.NAME);
        this.parent = parent;
    }

    @Override
    protected void init() {
        shouldFilter = true;

        songListWidget = new SongListWidget(minecraft, width / 2 - 10, height - 64 - 32, 32, 20);
        songListWidget.setX(width / 2);
        addRenderableWidget(songListWidget);

        for (Song song : SongLoader.SONGS) {
            if (song.entry != null) {
                song.entry.songListWidget = songListWidget;
                if (song.entry.selected) {
                    songListWidget.setSelected(song.entry);
                }
            }
        }

        playButton = Button.builder(PLAY, b -> {
            if (Main.SONG_PLAYER.running) { Main.SONG_PLAYER.stop(); return; }
            SongListWidget.SongEntry e = songListWidget.getSelected();
            if (e == null || e.song == null) {
                minecraft.gui.chatListener().handleSystemMessage(
                        Component.translatable(Main.MOD_ID + ".screen.please_select_song"), false);
                return;
            }
            // 非生存模式统一提示，冒险/旁观/创造共用同一翻译键
            if (minecraft.gameMode != null && minecraft.gameMode.getPlayerMode() != null
                    && minecraft.gameMode.getPlayerMode() != net.minecraft.world.level.GameType.SURVIVAL) {
                minecraft.gui.chatListener().handleSystemMessage(
                        Component.translatable(Main.MOD_ID + ".player.invalid_game_mode",
                                minecraft.gameMode.getPlayerMode().getLongDisplayName())
                                .withStyle(net.minecraft.ChatFormatting.RED), false);
                return;
            }
            Main.SONG_PLAYER.start(e.song);
        }).bounds((width / 4 * 3) - 160, height - 61, 100, 20).build();
        addRenderableWidget(playButton);

        previewButton = Button.builder(PREVIEW, b -> {
            if (Main.PREVIEWER.running) Main.PREVIEWER.stop();
            else {
                SongListWidget.SongEntry e = songListWidget.getSelected();
                if (e != null) Main.PREVIEWER.start(e.song);
            }
        }).bounds((width / 4 * 3) - 50, height - 61, 100, 20).build();
        addRenderableWidget(previewButton);

        addRenderableWidget(Button.builder(
                Component.translatable(Main.MOD_ID + ".screen.blocks"),
                b -> minecraft.execute(() -> {
                    if (minecraft.player == null || minecraft.level == null) {
                        minecraft.gui.chatListener().handleSystemMessage(
                                Component.translatable("disc_jockey.lit.aedc860d93"),
                                false
                        );
                        return;
                    }

                    BlockPos center = minecraft.player.blockPosition();
                    final int radius = 8;
                    int count = 0;

                    for (int dx = -radius; dx <= radius; dx++) {
                        for (int dy = -radius; dy <= radius; dy++) {
                            for (int dz = -radius; dz <= radius; dz++) {
                                BlockPos pos = center.offset(dx, dy, dz);
                                if (minecraft.level.getBlockState(pos).getBlock()
                                        instanceof net.minecraft.world.level.block.NoteBlock) {
                                    count++;
                                }
                            }
                        }
                    }

                    minecraft.gui.chatListener().handleSystemMessage(
                            Component.literal("§a[DiscJockey] 检测到音符盒: §f" + count + " §a（半径 " + radius + " 格）"),
                            false
                    );

                    SongListWidget.SongEntry entry = songListWidget.getSelected();
                    if (entry != null && entry.song != null) {
                        int needed = entry.song.uniqueNotes.size();
                        if (count >= needed) {
                            minecraft.gui.chatListener().handleSystemMessage(
                                    Component.literal("§a✅ 数量充足（需要 " + needed + "）"),
                                    false
                            );
                        } else {
                            minecraft.gui.chatListener().handleSystemMessage(
                                    Component.literal("§e⚠ 不足（需要 " + needed + "，当前 " + count + "）"),
                                    false
                            );
                        }
                    }
                })
        ).bounds((width / 4 * 3) + 60, height - 61, 100, 20).build());

        EditBox searchBar = new EditBox(
                font,
                (width / 4 * 3) - 75,
                height - 31,
                150,
                20,
                Component.empty()
        );
        searchBar.setHint(Component.translatable(Main.MOD_ID + ".screen.search")
                .withStyle(s -> s.withItalic(true).withColor(0xDDDDDD)));
        searchBar.setResponder(q -> {
            q = q.toLowerCase().replaceAll("\\s", "");
            if (!this.query.equals(q)) {
                this.query = q;
                shouldFilter = true;
            }
        });
        addRenderableWidget(searchBar);

        songState = new StringWidget(10, 32, width / 2 - 20, 20, Component.empty(), this.font);
        addRenderableWidget(songState);

        songTitle = new StringWidget(10, 32 + 20, width / 2 - 20, 20, Component.empty(), this.font);
        addRenderableWidget(songTitle);

        timeBar = new SongTimeSliderWidget(10, 32 + 20 + 20, width / 2 - 20, 30);
        addRenderableWidget(timeBar);

        try {
            playPauseButton = new CycleBtn<Boolean>(
                    (width / 4) - 25, 32 + 20 + 20 + 30 + 5, 20, 20,
                    new Boolean[]{true, false}, Main.SONG_PLAYER.running,
                    v -> Component.translatable(v ? "disc_jockey.lit.c623fcd0df" : "disc_jockey.lit.dff521d468"),
                    (cb, v) -> {
                        Song djPv = Main.PREVIEWER.getInstance().getSong();
                        if (djPv != null && songNoteCount(djPv) > 0) {
                            if (v) Main.PREVIEWER.resume(); else Main.PREVIEWER.pause();
                            return;
                        }
                        if (v && Main.SONG_PLAYER.song != null && Main.SONG_PLAYER.didSongReachEnd)
                            Main.SONG_PLAYER.start(Main.SONG_PLAYER.song);
                        else Main.SONG_PLAYER.running = v;
                    });
        } catch (Throwable t) {
            Main.LOGGER.warn("[Disc Jockey] 控件创建失败（26.4 API 变更）: {}", String.valueOf(t));
        }
        if (playPauseButton != null) addRenderableWidget(playPauseButton.button());

        stopButton = Button.builder(Component.translatable("disc_jockey.screen.stop.icon"), b -> {
                    if (songNoteCount(Main.PREVIEWER.getInstance().getSong()) > 0) {
                        Main.PREVIEWER.stop();
                        return;
                    }
                    Main.SONG_PLAYER.stop();
                })
                .pos((width / 4) + 5, 32 + 20 + 20 + 30 + 5)
                .size(20, 20)
                .build();
        addRenderableWidget(stopButton);

        int lx = 10;
        int ly = 32 + 20 + 20 + 30 + 5 + 24;   // DJ_GUI5: lyrics row moved up next to pause/stop, away from the spectrum

        
        try {
            lyricsToggleButton = new CycleBtn<Boolean>(
                    lx, ly, 72, 18,
                    new Boolean[]{true, false}, Main.config.lyricsChatOutput,
                    v -> Component.translatable(Main.MOD_ID + ".screen.lyrics")
                            .append(Component.translatable(v ? "disc_jockey.lit.6fb07d2e67" : "disc_jockey.lit.04b2768529")),
                    (cb, v) -> {
                        Main.config.lyricsChatOutput = v;
                        saveConfig();
                    });
            lyricsToggleButton.setTooltip(Tooltip.create(
                    Component.translatable(Main.MOD_ID + ".screen.lyrics.tooltip")));
        } catch (Throwable t) {
            Main.LOGGER.warn("[Disc Jockey] 控件创建失败（26.4 API 变更）: {}", String.valueOf(t));
        }
        if (lyricsToggleButton != null) addRenderableWidget(lyricsToggleButton.button());

        // 公屏 / 私聊（通用 builder 绕过 booleanBuilder 重载歧义）
        try {
            lyricsOutputButton = new CycleBtn<Boolean>(
                    lx + 76, ly, 60, 18,
                    new Boolean[]{true, false}, Main.config.lyricsOutputToPublic,
                    v -> v ? Component.translatable(Main.MOD_ID + ".screen.lyrics.public")
                           : Component.translatable(Main.MOD_ID + ".screen.lyrics.private"),
                    (cb, v) -> {
                        Main.config.lyricsOutputToPublic = v;
                        saveConfig();
                    });
        } catch (Throwable t) {
            Main.LOGGER.warn("[Disc Jockey] 控件创建失败（26.4 API 变更）: {}", String.valueOf(t));
        }
        if (lyricsOutputButton != null) addRenderableWidget(lyricsOutputButton.button());

        
        lyricsOffsetMinusButton = Button.builder(
                        Component.translatable("disc_jockey.lit.336d5ebc54"),
                        b -> adjustLyricsOffset(-500))
                .bounds(lx + 140, ly, 18, 18).build();
        addRenderableWidget(lyricsOffsetMinusButton);

        
        lyricsOffsetEditBox = new net.minecraft.client.gui.components.EditBox(
                this.font, lx + 161, ly + 1, 56, 16,
                Component.translatable(Main.MOD_ID + ".screen.lyrics.offset"));
        lyricsOffsetEditBox.setMaxLength(8);
        lyricsOffsetEditBox.setResponder(text -> {
            try {
                long ms = Long.parseLong(text.replaceAll("[^+-?\\d]", ""));
                Song playing = djActiveSong();
                if (playing != null && playing.lyrics != null) {
                    playing.lyrics.setOffsetMillis(ms);
                    saveConfig();
                }
            } catch (NumberFormatException ignored) {  }
              catch (IOException e) {
                Main.LOGGER.warn("[DJ] 歌词偏移写入失败：{}", e.getMessage());
            }
        });
        refreshOffsetDisplay();
        addRenderableWidget(lyricsOffsetEditBox);

        
        lyricsOffsetPlusButton = Button.builder(
                        Component.translatable("disc_jockey.lit.26b17225b6"),
                        b -> adjustLyricsOffset(+500))
                .bounds(lx + 220, ly, 18, 18).build();
        addRenderableWidget(lyricsOffsetPlusButton);
        
        configButton = Button.builder(CONFIG, b ->
                openConfigScreenCompat()
        ).pos(10, height - 30).size(100, 20).build();
        addRenderableWidget(configButton);
        refreshSongsButton = Button.builder(
                Component.translatable(Main.MOD_ID + ".screen.refresh_songs"),
                b -> {
                    if (SongLoader.loadingSongs) {
                        minecraft.gui.chatListener().handleSystemMessage(
                                Component.translatable(Main.MOD_ID + ".screen.refresh_songs.already"), false);
                        return;
                    }
                    SongLoader.loadSongs();
                    markSongsDirty();   
                    minecraft.gui.chatListener().handleSystemMessage(
                            Component.translatable(Main.MOD_ID + ".screen.refresh_songs.done"), false);
                })
                .bounds(lx + 240, ly, 90, 18)
                .tooltip(Tooltip.create(
                        Component.translatable(Main.MOD_ID + ".screen.refresh_songs.tooltip")))
                .build();
        addRenderableWidget(refreshSongsButton);
        
        exportMidiButton = Button.builder(
                Component.translatable("disc_jockey.screen.export_midi"),
                btn -> {
                    SongListWidget.SongEntry entry = songListWidget.getSelected();
                    if (entry == null || entry.song == null) {
                        minecraft.gui.chatListener().handleSystemMessage(
                                Component.translatable("disc_jockey.export.select_song_first"),
                                false
                        );
                        return;
                    }
                    try {
                        NbsToMidiExporter.exportSong(entry.song);

                        String safeName = ((entry.song.displayName != null) ? entry.song.displayName : entry.song.fileName)
                                .replaceAll("[^a-zA-Z0-9_\\-\\s]", "_");
                        File midiDir = new File(Main.songsFolder.getParentFile(), "midi");
                        File midiFile = new File(midiDir, safeName + ".mid");

                        minecraft.gui.chatListener().handleSystemMessage(
                                Component.translatable(
                                        "disc_jockey.export.success",
                                        midiFile.getAbsolutePath()
                                ),
                                false
                        );

                        if (Desktop.isDesktopSupported() && midiDir.exists()) {
                            Desktop.getDesktop().open(midiDir);
                        }

                    } catch (Exception e) {
                        Main.LOGGER.error("MIDI export failed", e);
                        minecraft.gui.chatListener().handleSystemMessage(
                                Component.translatable("disc_jockey.export.failed"),
                                false
                        );
                    }
                }
        ).pos(10, height - 55).size(100, 20).build();
        addRenderableWidget(exportMidiButton);


        downloadNbsButton = Button.builder(
                Component.translatable(Main.MOD_ID + ".button.download_nbs"),
                btn -> downloadNbsFromGithub()
        ).pos(325, height - 30)
         .size(100, 20)
         .tooltip(Tooltip.create(Component.translatable(Main.MOD_ID + ".button.download_nbs.tooltip")))
         .build();
        addRenderableWidget(downloadNbsButton);
        
        exportWavButton = Button.builder(
                Component.translatable(Main.MOD_ID + ".button.wav_out"),
                btn -> {
                    SongListWidget.SongEntry entry = songListWidget.getSelected();
                    if (entry == null || entry.song == null) {
                        minecraft.gui.chatListener().handleSystemMessage(
                                Component.translatable("disc_jockey.lit.176848afab"),
                                false
                        );
                        return;
                    }
                    final Song song = entry.song;
                    setBoolField(btn, "active", false);
                        djWavExporting = true;   
                    new Thread(() -> {
                        try {
                            NbsToWavExporter.exportSong(song);   // → config/disc_jockey/wav/<名>.wav
                            minecraft.execute(() ->
                                    minecraft.gui.chatListener().handleSystemMessage(
                                            Component.translatable("disc_jockey.lit.fee4b4a9c4"),
                                            false
                                    )
                            );
                        } catch (Exception ex) {
                            Main.LOGGER.error("WAV export failed", ex);
                            minecraft.execute(() ->
                                    minecraft.gui.chatListener().handleSystemMessage(
                                            Component.translatable("disc_jockey.lit.f915a95e60"),
                                            false
                                    )
                            );
                        } finally {
                            minecraft.execute(() -> djWavExporting = false);  
                        }
                    }, "DJ-WAV-Export").start();
                }
        ).pos(115, height - 55).size(100, 20).build();
        addRenderableWidget(exportWavButton);
        editButton = Button.builder(
                Component.translatable("disc_jockey.screen.edit"),
                btn -> {
                    SongListWidget.SongEntry e = songListWidget.getSelected();
                    if (e == null || e.song == null) {
                        showMsg("§c" + Component.translatable("disc_jockey.editor.select_first").getString());
                        return;
                    }
                    openScreenSafe(new NoteBlockEditScreen(DiscJockeyScreen.this, e.song));
                }
        ).pos(10, 5).size(60, 20).build();   
        addRenderableWidget(editButton);
        
        try {
            this.spectrumStyleButton = new CycleBtn<SpectrumRendererManager.Style>(
                    220, height - 30, 100, 20,
                    SpectrumRendererManager.Style.values(), SpectrumRendererManager.getCurrentStyle(),
                    s -> Component.literal(s.displayName),
                    (cb, st) -> SpectrumRendererManager.setStyle(st));
        } catch (Throwable t) {
            Main.LOGGER.warn("[Disc Jockey] 控件创建失败（26.4 API 变更）: {}", String.valueOf(t));
        }
        if (this.spectrumStyleButton != null) addRenderableWidget(this.spectrumStyleButton.button());

        
        globalPlayButton = Button.builder(
                Component.translatable(Main.MOD_ID + ".screen.global_play"),
                b -> toggleGlobalPlay()
        ).pos(width - 440, 5).size(100, 20)
         .tooltip(Tooltip.create(
                 Component.translatable(Main.MOD_ID + ".screen.global_play.tooltip")))
         .build();
        addRenderableWidget(globalPlayButton);

        
        try {
            this.transposeButton = new CycleBtn<Integer>(
                    width - 330, 5, 100, 20,
                    TRANSPOSE_VALUES, Main.SONG_PLAYER.transpose,
                    v -> Component.literal("🎵 " + (v == 0 ? "0" : String.format("%+d", v))),
                    (cb, val) -> {
                        try {
                            Main.SONG_PLAYER.transpose = val;
                            if (Main.SONG_PLAYER.song != null) {
                                NoteClamper.buildFoldedNotes(Main.SONG_PLAYER.song, val);
                            }
                            if (Main.SONG_PLAYER.song != null && Main.SONG_PLAYER.running) {
                                Main.SONG_PLAYER.tuner.reset();
                            }
                        } catch (Throwable t) {
                            Main.LOGGER.error("Failed to set transpose", t);
                        }
                    });
        } catch (Throwable t) {
            Main.LOGGER.warn("[Disc Jockey] 控件创建失败（26.4 API 变更）: {}", String.valueOf(t));
        }
        if (this.transposeButton != null) addRenderableWidget(this.transposeButton.button());

        
        try {
            this.speedButton = new CycleBtn<Float>(
                    width - 220, 5, 100, 20,
                    SPEED_VALUES, getCurrentSpeed(),
                    v -> Component.literal("⚡ " + (v == 1.0F ? "1.0x" : String.format("%sx", v))),
                    (cb, v) -> {
                        try {
                            Main.PREVIEW_SPEED = v;
                            Main.SONG_PLAYER.speed = v;
                        } catch (Throwable t) {
                            Main.LOGGER.error("Failed to set playback speed", t);
                        }
                    });
        } catch (Throwable t) {
            Main.LOGGER.warn("[Disc Jockey] 控件创建失败（26.4 API 变更）: {}", String.valueOf(t));
        }
        if (this.speedButton != null) addRenderableWidget(this.speedButton.button());

        
        Button pianoButton = Button.builder(
                Component.translatable("disc_jockey.lit.5bf43f5717"),
                btn -> {
                    try {
                        PianoKeyboardScreen piano = new PianoKeyboardScreen(this);
                        openScreenSafe(piano);
                    } catch (Throwable t) {
                        Main.LOGGER.error("Failed to open Piano Keyboard screen", t);
                    }
                }
        ).pos(115, height - 30).size(100, 20).build();
        addRenderableWidget(pianoButton);

        
        importMidiButton = Button.builder(
                Component.translatable("disc_jockey.screen.import_midi"),
                btn -> {
                    try {
                        Screen midi = new MidiFileSelectScreen(this);
                        openScreenSafe(midi);
                    } catch (Throwable t) {
                        Main.LOGGER.error("Failed to open MIDI selector screen", t);
                        minecraft.gui.chatListener().handleSystemMessage(
                                Component.translatable("disc_jockey.lit.8bb43f9c2d")
                                        .append(t.getMessage()),
                                false
                        );
                    }
                }
        ).pos(width - 110, 5).size(100, 20).build();
        addRenderableWidget(importMidiButton);

        
        File midiDir = new File(Main.songsFolder.getParentFile(), "midi");
        String fullPath = midiDir.getAbsolutePath();
        String displayPath = fullPath;
        if (displayPath.length() > 26) {
            displayPath = "..." + displayPath.substring(displayPath.length() - 23);
        }

        midiPathHint = new StringWidget(
                width - 110,
                27,
                100,
                9,
                Component.literal(displayPath)
                        .withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC),
                this.font
        );
        setBoolField(midiPathHint, "active", false);
        setBoolField(midiPathHint, "visible", true);
        midiPathHint.setTooltip(Tooltip.create(Component.literal(fullPath)));
        addRenderableWidget(midiPathHint);

        
        djLyricsPanelButton = Button.builder(
                Component.translatable(djLyricsOpen ? "disc_jockey.screen.lyrics.panel.open2" : "disc_jockey.screen.lyrics.panel.open"),
                b -> { djLyricsOpen = !djLyricsOpen; djRefreshControls(); })
                .bounds(lx, ly - 22, 60, 20).build();   
        addRenderableWidget(djLyricsPanelButton);
        djToolsPanelButton = Button.builder(
                Component.translatable(djToolsOpen ? "disc_jockey.screen.tools.panel.open2" : "disc_jockey.screen.tools.panel.open"),
                b -> { djToolsOpen = !djToolsOpen; djRefreshControls(); })
                .bounds(75, 5, 60, 20).build();
        addRenderableWidget(djToolsPanelButton);
        djRefreshControls();
    }

    
    private boolean tryAutoConfigClient(Class<?> screenCls) {
        try {
            Class<?> cls = Class.forName("me.shedaniel.autoconfig.AutoConfigClient");
            Class<?> cfgCls = (Main.configHolder != null)
                    ? Main.configHolder.getConfig().getClass() : null;
            if (cfgCls == null) {
                try { cfgCls = Class.forName("semmiedev.disc_jockey.Config"); }
                catch (Throwable t) { cfgCls = null; }
            }

            for (java.lang.reflect.Method m : cls.getMethods()) {
                if (!java.lang.reflect.Modifier.isStatic(m.getModifiers())) continue;
                String nm = m.getName().toLowerCase();
                if (!nm.contains("configscreen") && !nm.contains("open")) continue;

                Class<?>[] ps = m.getParameterTypes();
                Object[] args;
                try {
                    if (ps.length == 0) {
                        args = new Object[0];
                    } else if (ps.length == 1) {
                        if (ps[0] == Class.class) {
                            if (cfgCls == null) continue;
                            args = new Object[]{cfgCls};
                        } else if (ps[0].isAssignableFrom(screenCls)) {
                            args = new Object[]{this};
                        } else continue;
                    } else if (ps.length == 2) {
                        Object a = null, b = null;
                        if (ps[0] == Class.class) a = cfgCls;
                        else if (ps[0].isAssignableFrom(screenCls)) a = this;
                        else continue;
                        if (ps[1] == Class.class) b = cfgCls;
                        else if (ps[1].isAssignableFrom(screenCls)) b = this;
                        else continue;
                        if (a == null || b == null) continue;
                        args = new Object[]{a, b};
                    } else continue;

                    Object r = m.invoke(null, args);
                    net.minecraft.client.gui.screens.Screen s = unwrapScreen(r);
                    if (s != null) {
                        Main.LOGGER.info("[DJ] 配置界面：AutoConfigClient 命中 {}", m.getName());
                        openScreenSafe(s);
                        return true;
                    }
                } catch (Throwable ignored) {}
            }
        } catch (Throwable ignored) {}
        return false;
    }

    
    private static net.minecraft.client.gui.screens.Screen unwrapScreen(Object r) {
        if (r == null) return null;
        if (r instanceof net.minecraft.client.gui.screens.Screen s) return s;
        try {
            if (r instanceof java.util.Optional<?> o) {
                if (!o.isPresent()) return null;
                Object v = o.get();
                if (v instanceof net.minecraft.client.gui.screens.Screen s2) return s2;
                return null;
            }
        } catch (Throwable ignored) {}
        for (String mn : new String[]{"get", "getScreen", "provide", "create", "make"}) {
            try {
                java.lang.reflect.Method m = r.getClass().getMethod(mn);
                Object v = m.invoke(r);
                if (v instanceof net.minecraft.client.gui.screens.Screen s) return s;
            } catch (Throwable ignored) {}
        }
        return null;
    }

    

    
    private void openConfigScreenCompat() {
        Class<?> screenCls = net.minecraft.client.gui.screens.Screen.class;

        
        if (FORCE_FALLBACK_CONFIG_SCREEN) {
            Main.LOGGER.info("[DJ] 配置界面：强制使用内置界面（FORCE_FALLBACK_CONFIG_SCREEN=true）");
            dispatchScreen(new FallbackConfigScreen(this));
            return;
        }

        
        if (tryAutoConfigClient(screenCls)) return;

        
        try {
            Class<?> autoConfig = Class.forName("me.shedaniel.autoconfig.AutoConfig");
            Class<?> cfgCls = (Main.configHolder != null)
                    ? Main.configHolder.getConfig().getClass() : null;
            if (cfgCls == null) cfgCls = Class.forName("semmiedev.disc_jockey.Config");

            java.lang.reflect.Method gcs =
                    autoConfig.getMethod("getConfigScreen", Class.class, screenCls);
            Object r = gcs.invoke(null, cfgCls, this);
            if (r instanceof net.minecraft.client.gui.screens.Screen s) {
                Main.LOGGER.info("[DJ] 配置界面：AutoConfig.getConfigScreen 命中");
                openScreenSafe(s);
                return;
            }
        } catch (Throwable ignored) {}

        
        try {
            java.lang.reflect.Method m = Main.class.getMethod("openConfigScreen", screenCls);
            Object r = m.invoke(null, this);
            if (r instanceof net.minecraft.client.gui.screens.Screen s) {
                openScreenSafe(s);
                return;
            }
        } catch (Throwable ignored) {}

        
        try {
            java.lang.reflect.Method m = Main.class.getMethod(
                    "openConfigScreen", net.minecraft.client.Minecraft.class, screenCls);
            Object r = m.invoke(null, minecraft, this);
            if (r instanceof net.minecraft.client.gui.screens.Screen s) {
                openScreenSafe(s);
                return;
            }
        } catch (Throwable ignored) {}

        
        try {
            java.lang.reflect.Method m = Main.class.getMethod("openConfigScreen");
            Object r = m.invoke(null);
            if (r instanceof net.minecraft.client.gui.screens.Screen s) {
                openScreenSafe(s);
                return;
            }
        } catch (Throwable ignored) {}

        
        for (String cn : new String[]{
                "semmiedev.disc_jockey.gui.screen.ConfigScreen",
                "semmiedev.disc_jockey.gui.ConfigScreen",
                "semmiedev.disc_jockey.ConfigScreen"}) {
            try {
                Class<?> c = Class.forName(cn);
                java.lang.reflect.Constructor<?> ctor = c.getConstructor(screenCls);
                Object r = ctor.newInstance(this);
                if (r instanceof net.minecraft.client.gui.screens.Screen s) {
                    openScreenSafe(s);
                    return;
                }
            } catch (Throwable ignored) {}
        }

        
        Main.LOGGER.warn("[DJ] 配置界面：Cloth Config 入口不可用，改用内置配置界面");
        dispatchScreen(new FallbackConfigScreen(this));
    }

    
    private static boolean dispatchScreenGeneric(Object mc, Object screen) {
        if (mc == null || screen == null) return false;
        Class<?> screenCls = screen.getClass();

        
        if (dispatchDiagnostic.get() == null) {
            String d = dumpScreenDispatchCandidates(mc);
            dispatchDiagnostic.set(d == null ? "" : d);
            Main.LOGGER.info("[Disc Jockey] 界面派发候选方法：{}", dispatchDiagnostic.get());
        }

        // ① 语义优先：已知/可能的派发方法名（含 26.4 可能的 rename）
        String[] preferred = {
                "setScreenAndShow", "openScreen", "setScreen", "showScreen",
                "displayScreen", "setGui", "openGui", "setCurrentScreen",
                "setScreenWithCallback", "pushScreen", "openScreenOnNextTick"
        };
        for (String want : preferred) {
            for (java.lang.reflect.Method m : mc.getClass().getMethods()) {
                if (!m.getName().equals(want)) continue;
                if (m.getParameterCount() != 1) continue;
                if (!m.getParameterTypes()[0].isAssignableFrom(screenCls)) continue;
                try {
                    m.setAccessible(true);
                    m.invoke(mc, screen);
                    return true;
                } catch (Throwable ignored) {}
            }
        }

        // ② 兜底：不再盲试"任何单参方法"（曾命中只写字段不 init 的方法，导致控件为 null 崩溃）。
        
        return forceSetScreenField(mc, screen);
    }

    
    private static final java.util.concurrent.atomic.AtomicReference<String> dispatchDiagnostic =
            new java.util.concurrent.atomic.AtomicReference<String>();

    
    private static boolean forceSetScreenField(Object mc, Object screen) {
        Class<?> sc = net.minecraft.client.gui.screens.Screen.class;
        Class<?> c = mc.getClass();
        while (c != null) {
            try {
                java.lang.reflect.Field f = c.getDeclaredField("screen");
                if (sc.isAssignableFrom(f.getType())) {
                    f.setAccessible(true);
                    f.set(mc, screen);
                    try {
                        java.lang.reflect.Method rw = screen.getClass().getMethod("rebuildWidgets");
                        rw.setAccessible(true);
                        rw.invoke(screen);
                    } catch (Throwable ignored) {
                        try {
                            java.lang.reflect.Method ini = sc.getDeclaredMethod("init");
                            ini.setAccessible(true);
                            ini.invoke(screen);
                        } catch (Throwable ignored2) {}
                    }
                    return true;
                }
            } catch (Throwable ignored) {}
            c = c.getSuperclass();
        }
        return false;
    }


    
    private void openScreenSafe(net.minecraft.client.gui.screens.Screen s) {
        dispatchScreen(s);
    }

    
    private static void dispatchScreen(net.minecraft.client.gui.screens.Screen s) {
        if (s == null) return;

        
        try {
            java.lang.reflect.Method m =
                    Main.class.getMethod("openScreenOnNextTick",
                            net.minecraft.client.gui.screens.Screen.class);
            m.invoke(null, s);
            return;
        } catch (Throwable ignored) {}

        
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && dispatchScreenGeneric(mc, s)) return;

        
        try {
            Main.setScreenCompatStatic(mc, s);
        } catch (Throwable ignored) {}
    }

    

    
    public static final class FallbackConfigScreen extends Screen {

        private final Screen parent;
        private final Object cfg;
        private final java.util.List<java.lang.reflect.Field> fields = new java.util.ArrayList<java.lang.reflect.Field>();
        private final java.util.List<Button> rows = new java.util.ArrayList<Button>();
        private int scroll = 0;
        private Button doneButton;

        FallbackConfigScreen(Screen parent) {
            super(configTitle());
            this.parent = parent;
            Object c = null;
            try {
                c = Main.config;
            } catch (Throwable ignored) {
                c = null;
            }
            if (c == null) {
                try {
                    java.lang.reflect.Field hf = Main.class.getDeclaredField("configHolder");
                    hf.setAccessible(true);
                    Object holder = hf.get(null);
                    c = holder.getClass().getMethod("getConfig").invoke(holder);
                } catch (Throwable ignored) {
                    c = null;
                }
            }
            this.cfg = c;
        }

        @Override
        protected void init() {
            fields.clear();
            rows.clear();
            if (cfg != null) {
                for (java.lang.reflect.Field f : cfg.getClass().getDeclaredFields()) {
                    int mod = f.getModifiers();
                    if (java.lang.reflect.Modifier.isStatic(mod)) continue;
                    if (java.lang.reflect.Modifier.isFinal(mod)) continue;
                    if (java.lang.reflect.Modifier.isTransient(mod)) continue;
                    Class<?> t = f.getType();
                    boolean ok = (t == boolean.class || t == Boolean.class
                            || t == int.class || t == Integer.class
                            || t == long.class || t == Long.class
                            || t == float.class || t == Float.class
                            || t == double.class || t == Double.class
                            || t == String.class || t.isEnum());
                    if (!ok) continue;
                    if (isExcludedField(f)) continue;
                    try {
                        f.setAccessible(true);
                        fields.add(f);
                    } catch (Throwable ignored) {}
                }
            }

            int w = Math.min(320, Math.max(120, width - 40));
            int x = (width - w) / 2;
            for (int i = 0; i < fields.size(); i++) {
                final int idx = i;
                Button.Builder bb = Button.builder(Component.translatable("disc_jockey.lit.d41d8cd98f"), btn -> cycleField(idx))
                        .pos(x, 0).size(w, 20);
                Tooltip tt = fieldTooltip(fields.get(i));
                if (tt != null) bb.tooltip(tt);
                Button b = bb.build();
                rows.add(b);
                addRenderableWidget(b);
            }
            doneButton = Button.builder(Component.translatable("gui.done"), btn -> goBack())
                    .pos(x, 0).size(w, 20).build();
            addRenderableWidget(doneButton);
            layout();
        }

        
        private void layout() {
            int w = Math.min(320, Math.max(120, width - 40));
            int x = (width - w) / 2;
            int top = 40;
            for (int i = 0; i < rows.size(); i++) {
                int y = top + i * 22 - scroll;
                Button b = rows.get(i);
                b.setPosition(x, y);
                b.setMessage(rowLabel(i));
                setBoolField(b, "visible", (y > 26 && y < height - 36));
            }
            if (doneButton != null) doneButton.setPosition(x, height - 28);
        }

        private Component rowLabel(int i) {
            java.lang.reflect.Field f = fields.get(i);
            Object v = null;
            try {
                v = f.get(cfg);
            } catch (Throwable ignored) {}
            String val;
            if (v instanceof Boolean) {
                val = boolLabel(((Boolean) v).booleanValue());
            } else if (v instanceof Enum) {
                val = enumLabel(f, (Enum<?>) v);
            } else {
                val = String.valueOf(v);
            }
            return Component.empty()
                    .append(fieldName(f))
                    .append(Component.translatable("disc_jockey.lit.f910c9ffb6"))
                    .append(Component.literal(val));
        }

        

        
        private static boolean hasKey(String key) {
            if (key == null || key.isEmpty()) return false;
            try {
                String s = Component.translatable(key).getString();
                return s != null && !s.isEmpty() && !s.equals(key);
            } catch (Throwable ignored) {
                return false;
            }
        }

        
        private static Component tr(String key, String fallback) {
            if (hasKey(key)) return Component.translatable(key);
            return Component.literal(fallback);
        }

        
        private static Component configTitle() {
            String[] ks = {
                    "text.autoconfig." + Main.MOD_ID + ".title",
                    "disc_jockey.screen.config"
            };
            for (String k : ks) {
                if (hasKey(k)) return Component.translatable(k);
            }
            return Component.translatable("disc_jockey.lit.8b327d6b13");
        }

        
        private static Component fieldName(java.lang.reflect.Field f) {
            String n = f.getName();
            String[] ps = {
                    "text.autoconfig." + Main.MOD_ID + ".option.",
                    "disc_jockey.config."
            };
            for (String p : ps) {
                String k = p + n;
                if (hasKey(k)) return Component.translatable(k);
            }
            return Component.literal(n);
        }

        
        private static String boolLabel(boolean v) {
            String[] ks = {
                    "text.cloth-config." + (v ? "true" : "false"),
                    v ? "gui.yes" : "gui.no"
            };
            for (String k : ks) {
                if (hasKey(k)) return Component.translatable(k).getString();
            }
            return v ? "true" : "false";
        }

        
        private static String enumLabel(java.lang.reflect.Field f, Enum<?> e) {
            String n = f.getName();
            String[] ps = {
                    "text.autoconfig." + Main.MOD_ID + ".option.",
                    "disc_jockey.config."
            };
            for (String p : ps) {
                String k = p + n + "." + e.name();
                if (hasKey(k)) return Component.translatable(k).getString();
            }
            return String.valueOf(e);
        }

        
        private static Tooltip fieldTooltip(java.lang.reflect.Field f) {
            String n = f.getName();
            String[] ps = {
                    "text.autoconfig." + Main.MOD_ID + ".option.",
                    "disc_jockey.config."
            };
            for (String p : ps) {
                String single = p + n + ".@Tooltip";
                if (hasKey(single)) {
                    return Tooltip.create(Component.translatable(single));
                }
                StringBuilder sb = new StringBuilder();
                for (int i = 0; i < 16; i++) {
                    String k = p + n + ".@Tooltip[" + i + "]";
                    if (!hasKey(k)) break;
                    if (sb.length() > 0) sb.append('\n');
                    sb.append(Component.translatable(k).getString());
                }
                if (sb.length() > 0) {
                    return Tooltip.create(Component.literal(sb.toString()));
                }
            }
            return null;
        }

        
        private static boolean isExcludedField(java.lang.reflect.Field f) {
            String n = f.getName();
            if ("configVersion".equals(n) || "favorites".equals(n) || "modrinthProjectId".equals(n)) return true;
            try {
                for (java.lang.annotation.Annotation a : f.getAnnotations()) {
                    String cn = a.annotationType().getName();
                    if (cn != null && cn.endsWith("Gui$Excluded")) return true;
                }
            } catch (Throwable ignored) {}
            return false;
        }

        
        private void cycleField(int idx) {
            if (cfg == null || idx < 0 || idx >= fields.size()) return;
            java.lang.reflect.Field f = fields.get(idx);
            try {
                Class<?> t = f.getType();
                Object cur = f.get(cfg);
                if (t == boolean.class || t == Boolean.class) {
                    f.set(cfg, Boolean.valueOf(!(cur != null && ((Boolean) cur).booleanValue())));
                } else if (t == String.class) {
                    showMsg("§7" + tr("disc_jockey.config.manual_edit",
                            "文本字段请手动编辑 config/disc_jockey.json").getString());
                    return;
                } else if (t.isEnum()) {
                    Object[] cs = t.getEnumConstants();
                    int ci = 0;
                    for (int k = 0; k < cs.length; k++) {
                        if (cs[k] == cur) { ci = k; break; }
                    }
                    f.set(cfg, cs[(ci + 1) % cs.length]);
                } else if (t == int.class || t == Integer.class || t == long.class || t == Long.class) {
                    int[] cand = new int[]{0, 1, 2, 3, 4, 5, 8, 10, 12, 16, 20, 24, 32, 48, 64, 100};
                    long cv = (cur instanceof Number) ? ((Number) cur).longValue() : 0L;
                    long nx = pickNextInt(cand, cv);
                    if (t == int.class || t == Integer.class) f.set(cfg, Integer.valueOf((int) nx));
                    else f.set(cfg, Long.valueOf(nx));
                } else {
                    double[] cand = new double[]{0, 0.25, 0.5, 0.75, 1, 1.25, 1.5, 2, 3, 4, 5, 10};
                    double cv = (cur instanceof Number) ? ((Number) cur).doubleValue() : 0D;
                    double nx = pickNextDouble(cand, cv);
                    if (t == float.class || t == Float.class) f.set(cfg, Float.valueOf((float) nx));
                    else f.set(cfg, Double.valueOf(nx));
                }
            } catch (Throwable t2) {
                Main.LOGGER.warn("[DJ] 配置字段修改失败: {}", String.valueOf(t2));
            }
            layout();
        }

        private static long pickNextInt(int[] cand, long cv) {
            for (int k = 0; k < cand.length; k++) {
                if (cand[k] == cv) return cand[(k + 1) % cand.length];
            }
            return cand[0];
        }

        private static double pickNextDouble(double[] cand, double cv) {
            for (int k = 0; k < cand.length; k++) {
                if (Math.abs(cand[k] - cv) < 1e-6D) return cand[(k + 1) % cand.length];
            }
            return cand[0];
        }

        private void goBack() {
            try {
                Main.configHolder.save();
            } catch (Throwable ignored) {}
            if (parent != null) dispatchScreen(parent);
        }

        @Override
        public void onClose() {
            try {
                Main.configHolder.save();
            } catch (Throwable ignored) {}
            super.onClose();
        }

        // 滚轮：两个签名都提供，不加 @Override，命中哪个算哪个（26.3/26.4 通吃）
        public boolean mouseScrolled(double mx, double my, double dx, double dy) {
            applyScroll(dy);
            return true;
        }

        public boolean mouseScrolled(double mx, double my, double delta) {
            applyScroll(delta);
            return true;
        }

        private void applyScroll(double delta) {
            int max = Math.max(0, fields.size() * 22 - (height - 80));
            scroll = (int) Math.max(0, Math.min(max, scroll + delta * 22));
            layout();
        }

        @Override
            public void tick() {
            layout();
}
    }

    

    
    private void toggleGlobalPlay() {
        if (globalPlaying) { stopGlobalPlay(); return; }

        SongListWidget.SongEntry e = songListWidget.getSelected();
        if (e == null || e.song == null) {
            globalChat(1, "§c" + Component.translatable("disc_jockey.editor.select_first").getString());
            return;
        }
        if (getConnection() == null) {
            globalChat(1, "§c[DiscJockey] 未连接到服务器，无法广播");
            return;
        }
        startGlobalPlay(e.song);
    }

    
    private static void startGlobalPlay(Song song) {
        stopGlobalPlay();

        
        java.util.Map<Integer, java.util.List<int[]>> byTick = new java.util.HashMap<>();
        long[] src = song.notes;
        int maxTick = 0;
        if (src != null) {
            for (long p : src) {
                int tick = (int) (p & 0xFFFFL);
                int inst = (int) ((p >>> 32) & 0xFFL);
                int noteId = Note.extractNoteId(p);
                byTick.computeIfAbsent(tick, k -> new java.util.ArrayList<>())
                      .add(new int[]{inst, noteId});
                if (tick > maxTick) maxTick = tick;
            }
        }
        if (byTick.isEmpty()) {
            globalChat(1, "§c[DiscJockey] 该曲没有音符");
            return;
        }

        // ★ 互斥：先停本地预览/播放，再激活官方频谱链路
        stopLocalPlaybackForGlobal();
        activateGlobalSpectrum();
        forceSpectrumGateOpen();       
        startGlobalSpectrumThread();   

        final int   fMax      = maxTick;
        final float speed     = Math.max(0.25F, getCurrentSpeed());
        final long  tickMs    = Math.max(20L,
                (long) (100000L / Math.max(1, song.tempo) / speed));

        globalPlaying = true;
        String name = (song.displayName != null) ? song.displayName : song.fileName;
        globalPlaySongName = name;
        globalPlaySong = song;
        muteCommandFeedback();   
        globalChat(2, "§a[DiscJockey] 开始全局广播：" + name + "（需要管理员权限）");
        globalChat(3, "§7[DiscJockey] 关闭菜单不会停止广播；重新打开 DJ 界面点同一按钮即可停止");

        globalPlayThread = new Thread(() -> {
            try {
                long t0 = System.currentTimeMillis();
                for (int t = 0; t <= fMax && globalPlaying; t++) {
                    djGlobalMs = globalPlaySong == null ? -1L : (long) globalPlaySong.ticksToMilliseconds(t);
                    long djSk = djConsumeGlobalSeekMs();
                    if (djSk >= 0L) {
                        t0 = System.currentTimeMillis() - djSk;
                        t = (int) (djSk / tickMs);
                        if (t < 0) t = 0;
                        if (t > fMax) t = fMax;
                        djGlobalMs = djSk;
                    }
                    java.util.List<int[]> at = byTick.get(t);
                    if (at != null) {
                        int sent = 0;
                        int transpose = Main.SONG_PLAYER.transpose;   
                        for (int[] n : at) {
                            if (sent++ >= MAX_GLOBAL_SOUNDS_PER_TICK) break;
                            int noteId = n[1] + transpose;
                            feedSpectrum(n[0], noteId);         
                            runGlobalCommand(buildPlaySound(n[0], noteId));
                        }
                    }
                    long want = t * tickMs;
                    long now  = System.currentTimeMillis() - t0;
                    if (want > now) Thread.sleep(Math.min(1000L, want - now));
                }
            } catch (InterruptedException ignored) {
            } catch (Throwable t) {
                Main.LOGGER.error("[DJ] 全局播放异常", t);
            } finally {
                if (globalPlaying) {
                    Minecraft mc0 = Minecraft.getInstance();
                    if (mc0 != null) mc0.execute(DiscJockeyScreen::stopGlobalPlay);
                    else stopGlobalPlay();
                }
            }
        }, "DJ-GlobalPlay");
        globalPlayThread.start();
    }

    private static void stopGlobalPlay() {
        globalPlaying = false;
        deactivateGlobalSpectrum();     
        if (globalPlayThread != null) {
            globalPlayThread.interrupt();
            globalPlayThread = null;
        }
        globalPlaySongName = null;
        globalPlaySong = null;
        djGlobalMs = -1L;
        resetGlobalLevels();          
        restoreCommandFeedback();     
        globalChat(2, "§7[DiscJockey] 已停止全局广播");
    }
    

    
    private static void stopLocalPlaybackForGlobal() {
        try { Main.PREVIEWER.stop(); } catch (Throwable ignored) {}
        try { Main.SONG_PLAYER.stop(); } catch (Throwable ignored) {}
    }

    
    private static void checkGlobalYieldToLocal() {
        if (!globalPlaying) return;
        try {
            boolean localPreview = Previewer.running
                    && songNoteCount(Previewer.getInstance().getSong()) > 0
                    && Main.PREVIEWER.getInstance().getSong() != globalPlaySong;
            boolean localSong = Main.SONG_PLAYER != null && Main.SONG_PLAYER.running;
            if (localPreview || localSong) {
                globalChat(2, "\u00a77[DiscJockey] 检测到本地播放，已停止全局广播");
                stopGlobalPlay();
            }
        } catch (Throwable ignored) {}
    }

    
    private static void activateGlobalSpectrum() {
        globalSpectrumActive = false;
        try {
            Main.PREVIEWER.stop();                 
            Main.SONG_PLAYER.stop();
        } catch (Throwable ignored) {}

        try {
            Object previewer = Previewer.getInstance();
            if (previewer == null) return;

            Object emptySong = createEmptySong();
            if (emptySong == null) return;

            java.lang.reflect.Field sf = findSongField(previewer.getClass());
            if (sf == null) return;
            sf.setAccessible(true);
            sf.set(previewer, emptySong);           

            Previewer.running = true;
            globalSpectrumActive = true;
            if (GLOBAL_SPECTRUM_DEBUG) System.out.println("[DJ] 频谱链路激活成功（空 Song 已注入）");
            globalLastTickNanos = 0L;
            startGlobalSpectrumThread();
        } catch (Throwable ignored) {
            globalSpectrumActive = false;
            if (GLOBAL_SPECTRUM_DEBUG) System.out.println("[DJ] 频谱链路激活失败，退回自算（仅 GUI 内可见）");
        }
    }

    
    private static void deactivateGlobalSpectrum() {
        globalSpectrumActive = false;
        try {
            Previewer.running = false;
            Object previewer = Previewer.getInstance();
            if (previewer != null) {
                java.lang.reflect.Field sf = findSongField(previewer.getClass());
                if (sf != null) { sf.setAccessible(true); sf.set(previewer, null); }
            }
        } catch (Throwable ignored) {}
        try {
            if (globalSpectrumThread != null) { globalSpectrumThread.interrupt(); globalSpectrumThread = null; }
        } catch (Throwable ignored) {}
        resetGlobalLevels();
    }

    
    private static java.lang.reflect.Field findSongField(Class<?> c0) {
        Class<?> c = c0;
        while (c != null && c != Object.class) {
            for (java.lang.reflect.Field f : c.getDeclaredFields()) {
                if (f.getType().getName().endsWith(".Song")) return f;
            }
            c = c.getSuperclass();
        }
        c = c0;
        while (c != null && c != Object.class) {
            try { return c.getDeclaredField("song"); } catch (Throwable ignored) {}
            c = c.getSuperclass();
        }
        return null;
    }

    
    private static Object createEmptySong() {
        try {
            Class<?> sc = Class.forName("semmiedev.disc_jockey.Song");
            Object s = sc.getDeclaredConstructor().newInstance();
            setIfPresent(sc, s, "notes", new long[0]);
            setIfPresent(sc, s, "foldedNotes", null);
            setIfPresent(sc, s, "length", (short) 0);
            setIfPresent(sc, s, "height", (short) 0);
            setIfPresent(sc, s, "tempo", (short) 1000);
            setIfPresent(sc, s, "loopStartTick", (short) 0);
            return s;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static void setIfPresent(Class<?> c, Object obj, String name, Object val) {
        Class<?> k = c;
        while (k != null && k != Object.class) {
            try {
                java.lang.reflect.Field f = k.getDeclaredField(name);
                f.setAccessible(true);
                f.set(obj, val);
                return;
            } catch (Throwable ignored) { k = k.getSuperclass(); }
        }
    }

    
    private static int songNoteCount(Object song) {
        if (song == null) return 0;
        Class<?> c = song.getClass();
        while (c != null && c != Object.class) {
            try {
                java.lang.reflect.Field f = c.getDeclaredField("notes");
                f.setAccessible(true);
                Object v = f.get(song);
                if (v instanceof long[] la) return la.length;
            } catch (Throwable ignored) {}
            c = c.getSuperclass();
        }
        return 0;
    }

    
    private static Object getSpectrumInstance() {
        if (cachedSpectrum != null) return cachedSpectrum;
        long now = System.currentTimeMillis();
        if (now - lastSpectrumLookupMs < SPECTRUM_RETRY_MS) return null;
        lastSpectrumLookupMs = now;
        for (String fn : new String[]{"SPECTRUM", "SPECTRUM_VISUALIZER", "spectrum",
                                      "spectrumVisualizer", "SPECTRUM_INSTANCE"}) {
            try {
                java.lang.reflect.Field f = Main.class.getDeclaredField(fn);
                f.setAccessible(true);
                Object v = f.get(null);
                if (v != null) { cachedSpectrum = v; return v; }
            } catch (Throwable ignored) {}
        }
        try {
            java.lang.reflect.Method m = Main.class.getMethod("getSpectrum");
            Object v = m.invoke(null);
            if (v != null) { cachedSpectrum = v; return v; }
        } catch (Throwable ignored) {}

        
        
        for (java.lang.reflect.Field f : Main.class.getDeclaredFields()) {
            if (!java.lang.reflect.Modifier.isStatic(f.getModifiers())) continue;
            try {
                f.setAccessible(true);
                Object v = f.get(null);
                if (v == null) continue;
                if (hasSpectrumArray(v)) {
                    cachedSpectrum = v;
                    if (GLOBAL_SPECTRUM_DEBUG) System.out.println("[DJ] 频谱实例命中(特征匹配): " + f.getName());
                    return v;
                }
            } catch (Throwable ignored) {}
        }
        return null;
    }

    
    private static boolean hasSpectrumArray(Object o) {
        Class<?> c = o.getClass();
        while (c != null && c != Object.class) {
            for (java.lang.reflect.Field f : c.getDeclaredFields()) {
                if (f.getType() != float[].class) continue;
                try {
                    f.setAccessible(true);
                    float[] a = (float[]) f.get(o);
                    if (a != null && a.length == SPECTRUM_BINS) return true;
                } catch (Throwable ignored) {}
            }
            c = c.getSuperclass();
        }
        return false;
    }

    
    private static void feedSpectrum(int instrumentId, int noteId) {
        if (!globalPlaying) return;
        int band = bandOfNote(noteId);
        if (band < 0 || band >= SPECTRUM_BINS) return;

        
        float vel = 0.75F + 0.25F * ((Math.abs(noteId * 37) % 100) / 100.0F);
        float energy = GLOBAL_PEAK_ENERGY * (1.0F - GLOBAL_VELOCITY_VAR + GLOBAL_VELOCITY_VAR * vel);
        if (energy > 1.0F) energy = 1.0F;

        
        if (globalSpectrumActive) {
            float[] peaks = getPreviewPeaks();
            if (peaks != null) {
                synchronized (LEVEL_LOCK) {
                    if (energy > peaks[band]) peaks[band] = energy;
                    if (band - 1 >= 0)                bumpPeak(peaks, band - 1, energy * GLOBAL_SPILL_1);
                    if (band + 1 < SPECTRUM_BINS)     bumpPeak(peaks, band + 1, energy * GLOBAL_SPILL_1);
                    if (band - 2 >= 0)                bumpPeak(peaks, band - 2, energy * GLOBAL_SPILL_2);
                    if (band + 2 < SPECTRUM_BINS)     bumpPeak(peaks, band + 2, energy * GLOBAL_SPILL_2);
                }
            }
        }

        
        synchronized (LEVEL_LOCK) {
            bumpBand(band, energy);
            if (band - 1 >= 0)                  bumpBand(band - 1, energy * GLOBAL_SPILL_1);
            if (band + 1 < SPECTRUM_BINS)       bumpBand(band + 1, energy * GLOBAL_SPILL_1);
        }
    }

    private static void bumpPeak(float[] peaks, int i, float v) {
        if (i < 0 || i >= peaks.length) return;
        if (v > peaks[i]) peaks[i] = v;
    }

    
    private static float[] getPreviewPeaks() {
        Object spec = getSpectrumInstance();
        if (spec == null) return null;
        Class<?> c = spec.getClass();
        while (c != null && c != Object.class) {
            try {
                java.lang.reflect.Field f = c.getDeclaredField("previewPeaks");
                f.setAccessible(true);
                Object v = f.get(spec);
                if (v instanceof float[] fa && fa.length == SPECTRUM_BINS) return fa;
            } catch (Throwable ignored) {}
            c = c.getSuperclass();
        }
        return null;
    }

    private static void bumpBand(int i, float v) {
        if (i < 0 || i >= SPECTRUM_BINS) return;
        if (v > globalTarget[i]) globalTarget[i] = v;   
    }

    
    private static int bandOfNote(int noteId) {
        if (GLOBAL_BAND_MODE == 0) {
            return Math.abs(noteId) % SPECTRUM_BINS;
        }
        int midi = noteId + 54;
        double freq = 440.0D * Math.pow(2.0D, (midi - 69.0D) / 12.0D);
        double t = Math.log(freq / 27.5D) / Math.log(4186.0D / 27.5D);   
        t = Math.max(0.0D, Math.min(1.0D, t));
        return (int) Math.round(t * (SPECTRUM_BINS - 1));
    }

    
    private static void tickGlobalLevels() {
        if (!globalPlaying) return;
        long now = System.nanoTime();
        if (globalLastTickNanos == 0L) { globalLastTickNanos = now; return; }
        double dt = (now - globalLastTickNanos) / 1_000_000_000.0D;
        globalLastTickNanos = now;
        if (dt <= 0D) return;
        if (dt > 0.25D) dt = 0.25D;          // 卡顿/切后台不要一次性掉光

        double decay  = Math.pow(GLOBAL_DECAY_PER_SEC, dt * GLOBAL_FALL_SPEED);
        float  attack = (float) (1.0D - Math.pow(1.0D - GLOBAL_ATTACK, Math.max(1.0D, dt * 60.0D)));

        synchronized (LEVEL_LOCK) {
            for (int i = 0; i < SPECTRUM_BINS; i++) {
                float tgt = globalTarget[i];
                if (tgt > globalLevels[i]) {
                    globalLevels[i] += (tgt - globalLevels[i]) * attack;
                } else {
                    globalLevels[i] *= (float) decay;
                }
                globalTarget[i] = (float) (tgt * decay);
                if (globalLevels[i] < 0.001F) globalLevels[i] = 0F;
                if (globalTarget[i] < 0.001F) globalTarget[i] = 0F;
            }
        }
        pushLevelsToOfficial();
    }

    
    private static void pushLevelsToOfficial() {
        if (!GLOBAL_FEED_HUD) return;
        
        if (!isSpectrumAlwaysVisible()) return;

        float[] src = new float[SPECTRUM_BINS];
        synchronized (LEVEL_LOCK) { System.arraycopy(globalLevels, 0, src, 0, SPECTRUM_BINS); }

        
        
        Object spec = getSpectrumInstance();
        if (spec != null) {
        Class<?> c = spec.getClass();
        while (c != null && c != Object.class) {
            for (java.lang.reflect.Field f : c.getDeclaredFields()) {
                if (f.getType() != float[].class) continue;
                try {
                    f.setAccessible(true);
                    float[] arr = (float[]) f.get(spec);
                    if (arr == null || arr.length != SPECTRUM_BINS) continue;
                    System.arraycopy(src, 0, arr, 0, SPECTRUM_BINS);
                } catch (Throwable ignored) {}
            }
            c = c.getSuperclass();
        }
        }   

        
        try {
            Object sm = Main.SMOOTHER;
            if (sm != null) {
                Class<?> sc = sm.getClass();
                while (sc != null && sc != Object.class) {
                    for (java.lang.reflect.Field f : sc.getDeclaredFields()) {
                        if (f.getType() != float[].class) continue;
                        try {
                            f.setAccessible(true);
                            float[] arr = (float[]) f.get(sm);
                            if (arr == null || arr.length != SPECTRUM_BINS) continue;
                            System.arraycopy(src, 0, arr, 0, SPECTRUM_BINS);
                        } catch (Throwable ignored) {}
                    }
                    sc = sc.getSuperclass();
                }
            }
        } catch (Throwable ignored) {}
    }

    
    private static boolean isSpectrumAlwaysVisible() {
        try {
            Object cfg = null;
            try {
                java.lang.reflect.Field f = Main.class.getDeclaredField("config");
                f.setAccessible(true);
                cfg = f.get(null);
            } catch (Throwable ignored) {}
            if (cfg == null) {
                try {
                    Class<?> cc = Class.forName("semmiedev.disc_jockey.Config");
                    java.lang.reflect.Field inst = cc.getDeclaredField("INSTANCE");
                    inst.setAccessible(true);
                    cfg = inst.get(null);
                } catch (Throwable ignored) {}
            }
            if (cfg != null) {
                Class<?> c = cfg.getClass();
                while (c != null && c != Object.class) {
                    try {
                        java.lang.reflect.Field f = c.getDeclaredField("spectrumAlwaysVisible");
                        f.setAccessible(true);
                        Object v = f.get(cfg);
                        if (v instanceof Boolean b) return b;
                    } catch (Throwable ignored) {}
                    c = c.getSuperclass();
                }
            }
        } catch (Throwable ignored) {}
        return true;
    }

    
    private static void forceSpectrumGateOpen() {
        Object spec = getSpectrumInstance();
        if (spec == null) return;
        Class<?> c = spec.getClass();
        while (c != null && c != Object.class) {
            for (java.lang.reflect.Field f : c.getDeclaredFields()) {
                if (f.getType() != boolean.class) continue;
                String n = f.getName().toLowerCase();
                if (!(n.contains("running") || n.contains("playing")
                   || n.contains("active")  || n.contains("enabled"))) continue;
                try {
                    f.setAccessible(true);
                    f.setBoolean(spec, true);
                    if (GLOBAL_SPECTRUM_DEBUG) System.out.println("[DJ] 闸门字段置位: " + f.getName());
                } catch (Throwable ignored) {}
            }
            c = c.getSuperclass();
        }
    }

    
    private static void ensureSpectrumGate() {
        if (!globalPlaying) return;
        try {
            Object previewer = Previewer.getInstance();
            if (previewer == null) { globalSpectrumActive = false; return; }

            java.lang.reflect.Field sf = findSongField(previewer.getClass());
            if (sf == null) { globalSpectrumActive = false; return; }
            sf.setAccessible(true);

            Object cur = sf.get(previewer);
            if (cur == null) {
                Object empty = createEmptySong();
                if (empty == null) { globalSpectrumActive = false; return; }
                sf.set(previewer, empty);
                if (GLOBAL_SPECTRUM_DEBUG) {
                    System.out.println("[DJ] 闸门自愈：空 Song 已重新注入");
                }
            }

            Previewer.running = true;
            globalSpectrumActive = true;
            forceSpectrumGateOpen();
        } catch (Throwable ignored) {
            globalSpectrumActive = false;
        }
    }

    
    private static void startGlobalSpectrumThread() {
        if (globalSpectrumThread != null && globalSpectrumThread.isAlive()) return;
        globalLastTickNanos = 0L;
        globalSpectrumThread = new Thread(() -> {
            int loop = 0;
            while (globalPlaying) {
                try {
                    
                    if (loop < 12 || loop % 16 == 0) ensureSpectrumGate();
                    loop++;
                    tickGlobalLevels();
                    Thread.sleep(16L);
                } catch (InterruptedException e) {
                    break;
                } catch (Throwable ignored) {}
            }
        }, "DJ-GlobalSpectrum");
        globalSpectrumThread.setDaemon(true);
        globalSpectrumThread.start();
    }

    
    private static void resetGlobalLevels() {
        synchronized (LEVEL_LOCK) {
            java.util.Arrays.fill(globalLevels, 0F);
            java.util.Arrays.fill(globalTarget, 0F);
        }
        globalLastTickNanos = 0L;
        pushLevelsToOfficial();
        try { Main.SMOOTHER.reset(); } catch (Throwable ignored) {}
    }



    
    private static String buildPlaySound(int instrument, int noteId) {
        String overrideSound = null; if (globalPlaySong != null) { try { Object c = globalPlaySong.customInstrumentOf(instrument); if (c != null) { java.lang.reflect.Field ff = c.getClass().getDeclaredField("file"); ff.setAccessible(true); Object v = ff.get(c); if (v instanceof String) { String s = (String) v; if (!s.isEmpty() && (s.startsWith("minecraft:") || s.indexOf(58) < 0)) overrideSound = s; } } } catch (Throwable ignored) { } }
        int i = (instrument >= 0 && instrument < NOTE_SOUND.length) ? instrument : 0;
        int k = noteId;
        while (k > 24) k -= 12;      
        while (k < 0)  k += 12;
        float pitch = (float) Math.pow(2.0D, (k - 12) / 12.0D);
        String ps = String.format(java.util.Locale.US, "%.4f", pitch);
        String vs = String.format(java.util.Locale.US, "%.2f", GLOBAL_VOLUME);
        return "execute as @a at @s run playsound " + (overrideSound != null ? overrideSound : NOTE_SOUND[i])
                + " master @s ~ ~ ~ " + vs + " " + ps;
    }

    
    private static Object getConnection() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) return null;
        try {
            Method m = mc.getClass().getMethod("getConnection");
            return m.invoke(mc);
        } catch (Throwable ignored) {}
        Class<?> c = mc.getClass();
        while (c != null) {
            for (String fn : new String[]{"connection", "packetListener", "clientPacketListener"}) {
                try {
                    java.lang.reflect.Field f = c.getDeclaredField(fn);
                    f.setAccessible(true);
                    return f.get(mc);
                } catch (Throwable ignored) {}
            }
            c = c.getSuperclass();
        }
        return null;
    }

    
    private static void globalChat(int minLevel, String text) {
        if (GLOBAL_CHAT_LEVEL >= minLevel) showMsg(text);
    }

    
    private static void muteCommandFeedback() {
        if (!GLOBAL_MUTE_FEEDBACK) return;
        runGlobalCommand("gamerule send_command_feedback false");
        globalFeedbackMuted = true;
    }

    
    private static void restoreCommandFeedback() {
        if (!GLOBAL_MUTE_FEEDBACK || !globalFeedbackMuted) return;
        globalFeedbackMuted = false;
        final String cmd = "gamerule send_command_feedback "
                + (GLOBAL_FEEDBACK_RESTORE ? "true" : "false");
        runGlobalCommand(cmd);
        
        new Thread(() -> {
            try { Thread.sleep(400); } catch (InterruptedException ignored) { return; }
            if (!globalPlaying) runGlobalCommand(cmd);
        }, "DJ-FeedbackRestore").start();
    }

    
    private static void runGlobalCommand(String cmd) {
        String c = cmd.startsWith("/") ? cmd.substring(1) : cmd;
        try {
            Object conn = getConnection();
            if (conn != null) {
                for (String mn : new String[]{"sendCommand", "sendUnsignedCommand",
                                              "sendChatCommand", "sendCommandUnsigned"}) {
                    try {
                        Method m = conn.getClass().getMethod(mn, String.class);
                        m.invoke(conn, c);
                        return;
                    } catch (Throwable ignored) {}
                }
            }
        } catch (Throwable ignored) {}

        
        try {
            Minecraft mcx = Minecraft.getInstance();
            net.minecraft.client.player.LocalPlayer p = (mcx == null) ? null : mcx.player;
            if (p != null) {
                
                for (String mn : new String[]{"command", "sendCommand",
                                              "chat", "sendChatMessage"}) {
                    try {
                        Method m = p.getClass().getMethod(mn, String.class);
                        m.invoke(p, c);
                        return;
                    } catch (Throwable ignored) {}
                }
            }
        } catch (Throwable ignored) {}
    }

    
    private static Float getCurrentSpeed() {
        try {
            // 预览/联播运行时，优先读 PREVIEW_SPEED
            if (Main.PREVIEWER.running) {
                return Main.PREVIEW_SPEED;
            }
            
            return Main.SONG_PLAYER.speed;
        } catch (Throwable t) {
            
            try {
                java.lang.reflect.Field f = Main.SONG_PLAYER.getClass().getDeclaredField("speed");
                f.setAccessible(true);
                return ((Number) f.get(Main.SONG_PLAYER)).floatValue();
            } catch (Throwable t2) {
                return 1.0F;
            }
        }
    }

    private static Component getPlaybackStateText() {
        if (!Main.SONG_PLAYER.running) {
            if (Main.SONG_PLAYER.didSongReachEnd) return SONGSTATE_FINISHED;
            if (Main.SONG_PLAYER.getSongElapsedSeconds() == 0.0) return SONGSTATE_STOPPED;
            return SONGSTATE_PAUSED;
        }
        return Main.SONG_PLAYER.tuner.isTuned() ? SONGSTATE_PLAYING : SONGSTATE_TUNING;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor context) {
        super.extractBackground(context);
        BlitCompat.blit(
                context,
                resolveListBackground(),
                5,
                32,
                width / 2,
                32 + 20 + 20 + 30 + 5 + 20 + 5,
                this.width / 2 - 10,
                20 + 20 + 30 + 5 + 20 + 5,
                32,
                32
        );
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor context) {
        super.extractRenderState(context);

        context.text(font, DROP_HINT, width / 2, 5, 0xFFFFFF);
        context.text(font, SELECT_SONG, (width / 4 * 3), 20, 0xFFFFFF);

        SongListWidget.SongEntry selected = songListWidget.getSelected();
        if (selected != null) {
            int cardX = 10, cardY = 32, cardW = width / 2 - 20, cardH = 36;
            context.fill(cardX + 2, cardY + 2, cardX + cardW, cardY + cardH, 0x55000000);
            context.fill(cardX, cardY, cardX + cardW, cardY + cardH, 0xFF2A2A2A);
            context.fill(cardX, cardY, cardX + 4, cardY + cardH, 0xFF00FFAA);
            context.text(
                    font,
                    Component.literal("♪ " + selected.song.displayName),
                    cardX + 8,
                    cardY + 6,
                    0xFFFFFFFF
            );
            context.text(
                    font,
                    Component.literal("by " + selected.song.author),
                    cardX + 8,
                    cardY + 20,
                    0xFFAAAAAA
            );
        }

        
        
                
        try {
            Song djLySong = djActiveSong();
            if (djLySong == null) djLySong = Main.PREVIEWER.getInstance().getSong();
            if (djLySong != null && djLySong.lyrics != null) {
                long djGm = djGlobalLrcMillis();
                long djLyMs = djGm >= 0L ? djGm
                        : (Main.SONG_PLAYER.running && Main.SONG_PLAYER.song == djLySong)
                                ? (long) (Main.SONG_PLAYER.getSongElapsedSeconds() * 1000.0)
                                : (long) djLySong.ticksToMilliseconds(Main.PREVIEWER.getInstance().getTick());
                int djLyIdx = djLySong.lyrics.indexAt(djLyMs);
                
                int djLyX = 10, djLyY = 155;
                int djLyH = Math.max(72, Math.min(140, height - 90 - djLyY - 10));
                context.fill(djLyX, djLyY, djLyX + width / 2 - 20, djLyY + djLyH, 0x66000000);
                for (int djLyK = -1; djLyK <= 2; djLyK++) {
                    int djLyI = djLyIdx + djLyK;
                    if (djLyI < 0 || djLyI >= djLySong.lyrics.size()) continue;
                    String djLyTxt = djLySong.lyrics.line(djLyI).text();
                    if (djLyTxt == null) djLyTxt = "";
                    context.text(font, Component.literal(djLyTxt), djLyX + 8,
                            djLyY + 8 + 16 * (djLyK + 1),
                            (djLyK == 0) ? 0xFFFFFFFF : 0xFF909090);
                }
            }
        } catch (Throwable djLyIgnored) {}
        renderSpectrum(context, this.width, this.height);

        
        if (globalPlaying) {
            String tip = "§6● 全局广播中" + (globalPlaySongName != null ? ("：" + globalPlaySongName) : "");
            context.text(font, Component.literal(tip), 12, height - 90, 0xFFFFAA00);
        }
    }


    

    
    public static final class CycleBtn<T> {
        private final Button button;
        private final T[] values;
        private final java.util.function.Function<T, Component> msg;
        private final java.util.function.BiConsumer<CycleBtn<T>, T> onChange;
        private int index;

        CycleBtn(int x, int y, int w, int h, T[] values, T initial,
                 java.util.function.Function<T, Component> msg,
                 java.util.function.BiConsumer<CycleBtn<T>, T> onChange) {
            this.values = values;
            this.msg = msg;
            this.onChange = onChange;
            this.index = indexOf(initial);
            this.button = Button.builder(msg.apply(values[index]), b -> {
                CycleBtn.this.index = (CycleBtn.this.index + 1) % values.length;
                syncMessage();
                if (CycleBtn.this.onChange != null) {
                    CycleBtn.this.onChange.accept(CycleBtn.this, values[CycleBtn.this.index]);
                }
            }).pos(x, y).size(w, h).build();
        }

        private int indexOf(T v) {
            for (int i = 0; i < values.length; i++) {
                if (java.util.Objects.equals(values[i], v)) return i;
            }
            return 0;
        }

        public T getValue() { return values[index]; }

        public void setValue(T v) {
            int ni = indexOf(v);
            if (ni != index) { index = ni; }
            syncMessage();
        }

        public Button button() { return button; }

        public void setTooltip(Tooltip t) {
            try { button.setTooltip(t); } catch (Throwable ignored) {}
        }

        private void syncMessage() {
            try { button.setMessage(msg.apply(values[index])); } catch (Throwable ignored) {}
        }
    }

    
    private static void setBoolField(Object widget, String field, boolean value) {
        if (widget == null) return;
        try {
            Class<?> c = widget.getClass();
            while (c != null) {
                try {
                    java.lang.reflect.Field f = c.getDeclaredField(field);
                    f.setAccessible(true);
                    f.setBoolean(widget, value);
                    return;
                } catch (NoSuchFieldException e) {
                    c = c.getSuperclass();
                }
            }
        } catch (Throwable ignored) {}
    }

    
    private boolean widgetsReady() {
        return playPauseButton != null && songState != null
                && timeBar != null && songTitle != null;
    }

    
    private void ensureWidgetsBuilt() {
        try {
            try {
                java.lang.reflect.Method m = getClass().getMethod("rebuildWidgets");
                m.setAccessible(true);
                m.invoke(this);
            } catch (Throwable ignored) {
                java.lang.reflect.Method m2 =
                        net.minecraft.client.gui.screens.Screen.class.getDeclaredMethod("init");
                m2.setAccessible(true);
                m2.invoke(this);
            }
        } catch (Throwable t) {
            Throwable root = (t instanceof java.lang.reflect.InvocationTargetException
                    && t.getCause() != null) ? t.getCause() : t;
            Main.LOGGER.warn("[Disc Jockey] 控件自愈失败: {}", String.valueOf(root));
        }
    }

    
    private static volatile Object listBackgroundCache = null;
    private static volatile boolean listBackgroundResolved = false;

    private static net.minecraft.resources.Identifier resolveListBackground() {
        if (listBackgroundResolved) {
            return (net.minecraft.resources.Identifier) listBackgroundCache;
        }
        Object found = null;

        
        for (String fn : new String[]{"INWORLD_MENU_LIST_BACKGROUND", "MENU_LIST_BACKGROUND"}) {
            try {
                java.lang.reflect.Field f = AbstractSelectionList.class.getDeclaredField(fn);
                f.setAccessible(true);
                Object v = f.get(null);
                if (v != null) { found = v; break; }
            } catch (Throwable ignored) {}
        }

        
        if (found == null) {
            for (String path : new String[]{
                    "textures/gui/inworld_menu_list_background.png",
                    "textures/gui/menu_list_background.png"}) {
                try {
                    java.lang.reflect.Method m = net.minecraft.resources.Identifier.class
                            .getMethod("fromNamespaceAndPath", String.class, String.class);
                    Object v = m.invoke(null, "minecraft", path);
                    if (v != null) { found = v; break; }
                } catch (Throwable ignored) {}
                try {
                    java.lang.reflect.Method m = net.minecraft.resources.Identifier.class
                            .getMethod("withDefaultNamespace", String.class);
                    Object v = m.invoke(null, path);
                    if (v != null) { found = v; break; }
                } catch (Throwable ignored) {}
            }
        }

        listBackgroundCache = found;
        listBackgroundResolved = true;
        if (found == null) {
            Main.LOGGER.warn("[Disc Jockey] 列表背景纹理解析失败，跳过背景绘制（不影响其它功能）");
        }
        return (net.minecraft.resources.Identifier) found;
    }

    
    private static String dumpScreenDispatchCandidates(Object mc) {
        if (mc == null) return "mc=null";
        StringBuilder sb = new StringBuilder();
        Class<?> sc = net.minecraft.client.gui.screens.Screen.class;
        for (java.lang.reflect.Method m : mc.getClass().getMethods()) {
            if (m.getParameterCount() != 1) continue;
            Class<?> p = m.getParameterTypes()[0];
            if (p.isPrimitive() || !p.isAssignableFrom(sc)) continue;
            sb.append("\n  ").append(m.getReturnType().getSimpleName())
              .append(" ").append(m.getName()).append("(")
              .append(p.getSimpleName()).append(")");
        }
        return sb.length() == 0 ? "(无候选)" : sb.toString();
    }

    public void tick() {
        super.tick();
        
        if (!widgetsReady()) {
            ensureWidgetsBuilt();
            if (!widgetsReady()) return;
        }
        refreshOffsetDisplay();
        songState.setMessage(getPlaybackStateText());
        timeBar.update();
        Song djPv2 = Main.PREVIEWER.getInstance().getSong();
        boolean djPv2Live = djPv2 != null && songNoteCount(djPv2) > 0;
        playPauseButton.setValue(djPv2Live ? (Main.PREVIEWER.running && !Main.PREVIEWER.paused) : Main.SONG_PLAYER.running);
        Song song = null;
        if (Main.SONG_PLAYER.running) {
            song = Main.SONG_PLAYER.getSong();
        } else if (Main.PREVIEWER.isRunning() || Main.PREVIEWER.paused) {
            song = Main.PREVIEWER.getInstance().getSong();
        }
        songTitle.setMessage(
                song != null ? Component.literal(song.displayName) : PLEASE_SELECT_SONG
        );
            if (song != null) {
            if (song.keySignature == null) song.detectKeySignature();
            if (song.keySignature != null) {
                String k = song.keySignature;
                if (!k.equals(this.lastShownKey)) {
                    this.lastShownKey = k;
                    net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
                    mc.gui.hud.getChat().addClientSystemMessage(
                        net.minecraft.network.chat.Component.literal("§e[Disc Jockey] §fProbable Key Signature Recognition(可能的调号): §a" + k)
                    );
                }
            }
        } else {
            this.lastShownKey = null;
        }

        
        //   必须同时判断 song != null，才算"真的在预览"。
        boolean previewActive = (Main.PREVIEWER.running || Main.PREVIEWER.paused)
                && songNoteCount(Main.PREVIEWER.getInstance().getSong()) > 0
                && !globalPlaying;
        previewButton.setMessage(previewActive ? PREVIEW_STOP : PREVIEW);
        playButton.setMessage(Main.SONG_PLAYER.running ? PLAY_STOP : PLAY);
        // ★ 互斥：本地播放/预览一旦启动，全局广播自动让位
        checkGlobalYieldToLocal();


        if (speedButton != null) {
            Float cur = getCurrentSpeed();
            if (!cur.equals(speedButton.getValue())) {
                speedButton.setValue(cur);
            }
        }
        if (transposeButton != null) {
            Integer tv = Main.SONG_PLAYER.transpose;
            if (!tv.equals(transposeButton.getValue())) {
                transposeButton.setValue(tv);
            }
        }
        if (globalPlayButton != null) {
            globalPlayButton.setMessage(globalPlaying
                    ? Component.translatable(Main.MOD_ID + ".screen.global_play.stop")
                    : Component.translatable(Main.MOD_ID + ".screen.global_play"));
        }

        if (shouldFilter) {
            shouldFilter = false;
            songListWidget.setScrollAmount(0);
            List<SongListWidget.SongEntry> entries = new java.util.ArrayList<>();
            boolean empty = query.isEmpty();
            int fav = 0;
            for (Song s : SongLoader.SONGS) {
                if (empty || s.searchableFileName.contains(query) || s.searchableName.contains(query)) {
                    if (s.entry != null) {
                        s.entry.songListWidget = songListWidget;
                        if (s.entry.favorite) entries.add(fav++, s.entry);
                        else entries.add(s.entry);
                    }
                }
            }
            songListWidget.safeReplaceEntries(entries);
        }
    }

    
    private void renderSpectrum(GuiGraphicsExtractor context, int screenWidth, int screenHeight) {
        
        
        float[] levels;
        if (globalPlaying) {
            levels = new float[SPECTRUM_BINS];
            synchronized (LEVEL_LOCK) { System.arraycopy(globalLevels, 0, levels, 0, SPECTRUM_BINS); }
        } else {
            levels = Main.SMOOTHER.getSmoothedLevels();
        }
        SpectrumRendererManager.getCurrent().render(
                context,
                screenWidth,
                screenHeight,
                levels,
                15,
                screenHeight - 75
        );
    }

    
    private int lerpColor(int a, int b, float t) {
        t = Math.max(0, Math.min(1, t));
        int ai = (a >> 24) & 0xFF;
        int ri = (a >> 16) & 0xFF;
        int gi = (a >> 8) & 0xFF;
        int bi = a & 0xFF;
        int ar = (b >> 24) & 0xFF;
        int rr = (b >> 16) & 0xFF;
        int gr = (b >> 8) & 0xFF;
        int br = b & 0xFF;
        int r = (int) (ri + (rr - ri) * t);
        int g = (int) (gi + (gr - gi) * t);
        int bb = (int) (bi + (br - bi) * t);
        int aa = (int) (ai + (ar - ai) * t);
        return (aa << 24) | (r << 16) | (g << 8) | bb;
    }

    
    
    
    
    //   MouseButtonEvent.isRightMouse() / x() / y()
    
    
    // 该名字在 26.3 / 26.4 都不存在 → 它从来不是覆写，只是个被别处调用的
    
    

    
    private boolean overSongList(double mx, double my) {
        if (songListWidget == null) return false;
        int lx = width / 2;
        int ly = 32;
        int lw = width / 2 - 10;
        int lh = height - 64 - 32;
        return mx >= lx && mx < lx + lw && my >= ly && my < ly + lh;
    }

    
    private SongListWidget.SongEntry entryAt(double mx, double my) {
        if (songListWidget == null) return null;
        for (String mn : new String[]{"getEntryAtPosition", "getEntryAt", "getHoveredEntry"}) {
            try {
                java.lang.reflect.Method m =
                        songListWidget.getClass().getMethod(mn, double.class, double.class);
                Object v = m.invoke(songListWidget, mx, my);
                if (v instanceof SongListWidget.SongEntry e) return e;
            } catch (Throwable ignored) {}
        }
        for (String mn : new String[]{"getEntryAtPosition", "getEntryAt"}) {
            try {
                java.lang.reflect.Method m =
                        songListWidget.getClass().getMethod(mn, int.class, int.class);
                Object v = m.invoke(songListWidget, (int) mx, (int) my);
                if (v instanceof SongListWidget.SongEntry e) return e;
            } catch (Throwable ignored) {}
        }
        return songListWidget.getSelected();
    }

    @Override
    public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doubled) {
        
        // 这样「播放 / 预览 / 检测音符盒 / 搜索框」等按钮完全不受影响，
        
        if (event.isRightMouse() && overSongList(event.x(), event.y())) {
            SongListWidget.SongEntry e = entryAt(event.x(), event.y());
            if (e != null && e.song != null) {
                openScreenSafe(new SongDetailScreen(this, e.song));
                return true;
            }
        }
        
        if (doubled && event.button() == 0 && timeBar != null && songListWidget != null) {
            double djTx = timeBar.getX(), djTy = timeBar.getY();
            double djTw = this.width / 2 - 20, djTh = 30.0;
            if (event.x() >= djTx && event.x() <= djTx + djTw && event.y() >= djTy && event.y() <= djTy + djTh) {
                try {
                    semmiedev.disc_jockey.Song djTgt = null;
                    try { if (Main.PREVIEWER.running || Main.PREVIEWER.paused) djTgt = Main.PREVIEWER.getInstance().getSong(); } catch (Throwable djA) {}
                    if (djTgt == null) djTgt = Main.SONG_PLAYER.song;
                    if (djTgt != null) {
                        java.util.List<semmiedev.disc_jockey.gui.SongListWidget.SongEntry> djKids = songListWidget.getModifiableChildren();
                        for (int djI = 0; djI < djKids.size(); djI++) {
                            semmiedev.disc_jockey.gui.SongListWidget.SongEntry djE = djKids.get(djI);
                            if (djE == null || djE.song == null) continue;
                            if (djE.song == djTgt || (djTgt.fileName != null && djTgt.fileName.equals(djE.song.fileName))) {
                                songListWidget.setSelected(djE);
                                try {
                                    java.lang.reflect.Method djSm = songListWidget.getClass().getMethod("setScrollAmount", double.class);
                                    djSm.invoke(songListWidget, (double) (djI * songListWidget.getItemHeight()));
                                } catch (Throwable djB) {
                                    try {
                                        java.lang.reflect.Method djEv = songListWidget.getClass().getDeclaredMethod("ensureVisible", Object.class);
                                        djEv.setAccessible(true); djEv.invoke(songListWidget, djE);
                                    } catch (Throwable djC) {}
                                }
                                break;
                            }
                        }
                    }
                } catch (Throwable djD) {}
                return true;
            }
        }
        return super.mouseClicked(event, doubled);
    }

    @Override
    public void onFilesDrop(List<Path> paths) {
        String str = paths.stream()
                .map(Path::getFileName)
                .map(Path::toString)
                .collect(Collectors.joining(", "));
        if (str.length() > 300) str = str.substring(0, 300) + "...";

        
        openScreenSafe(new ConfirmScreen(
                confirmed -> {
                    if (confirmed) {
                        paths.forEach(p -> {
                            try {
                                File f = p.toFile();
                                if (SongLoader.SONGS.stream()
                                        .anyMatch(s -> s.fileName.equalsIgnoreCase(f.getName()))) {
                                    return;
                                }
                                Song s = SongLoader.loadSong(f);
                                if (s != null) {
                                    try {
                                        Files.copy(p, Main.songsFolder.toPath().resolve(f.getName()));
                                    } catch (IOException ignored) {}
                                    SongLoader.SONGS.add(s);
                                }
                            } catch (Exception e) {
                                Main.LOGGER.warn("Failed to copy song file", e);
                            }
                        });
                        SongLoader.sort();
                    }
                    openScreenSafe(this);
                },
                Component.translatable(Main.MOD_ID + ".screen.drop_confirm"),
                Component.literal(str)
        ));
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    
    @Override
    public void onClose() {
        
        if (globalPlaying) {
            globalChat(3, "§6[DiscJockey] 全局广播仍在后台进行，重新打开 DJ 界面可停止");
        }
        new Thread(() -> Main.configHolder.save()).start();
        if (parent != null) {
            openScreenSafe(parent);
        } else {
            super.onClose();
        }
    }
    
    public void markSongsDirty() {
        this.shouldFilter = true;
    }
    
    private static void showMsg(String text) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) return;
        Component c = Component.literal(text);
        try {
            Object gui = mc.gui;
            if (gui != null) {
                for (Method m : gui.getClass().getMethods()) {
                    if (m.getParameterCount() == 0 && m.getName().equals("chatListener")) {
                        Object cl = m.invoke(gui);
                        if (cl == null) break;
                        for (Method hm : cl.getClass().getMethods()) {
                            if (hm.getName().equals("handleSystemMessage")
                                    && hm.getParameterCount() == 2
                                    && hm.getParameterTypes()[0].isAssignableFrom(Component.class)) {
                                hm.invoke(cl, c, false);
                                return;
                            }
                        }
                        break;
                    }
                }
            }
        } catch (Throwable ignored) {}
        Main.LOGGER.info("[DJ] {}", text);
    }

    
    
    public static void djProjectStatic(semmiedev.disc_jockey.Song song) {
        if (song == null) return;
        net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;
        int need = song.uniqueNotes == null ? 0 : song.uniqueNotes.size();
        int have = 0;
        try {
            Object inv = mc.player.getClass().getMethod("getInventory").invoke(mc.player);
            Object item = net.minecraft.world.level.block.Blocks.NOTE_BLOCK.asItem();
            for (java.lang.reflect.Method m : inv.getClass().getMethods()) {
                if (m.getName().equals("countItem") && m.getParameterCount() == 1) {
                    Object r = m.invoke(inv, item);
                    if (r instanceof Number) { have = ((Number) r).intValue(); break; }
                }
            }
        } catch (Throwable ig64) {}
        int missing = Math.max(0, need - have);
        boolean creative = false, perm = false;
        try { creative = mc.player.isCreative(); } catch (Throwable ig64) {}
        try { creative = creative || (mc.gameMode != null && mc.gameMode.getPlayerMode() == net.minecraft.world.level.GameType.CREATIVE); } catch (Throwable ig64) {}
        try { perm = djPerm64(mc.player, 2); } catch (Throwable ig64) {}
        try {
            semmiedev.disc_jockey.gui.hud.BlocksOverlay.amountOfNoteBlocks = missing;
            semmiedev.disc_jockey.gui.hud.BlocksOverlay.itemStacks = new net.minecraft.world.item.ItemStack[]{
                    net.minecraft.world.level.block.Blocks.NOTE_BLOCK.asItem().getDefaultInstance()};
            semmiedev.disc_jockey.gui.hud.BlocksOverlay.amounts = new int[]{missing};
        } catch (Throwable ig64) {}
        try { djMsg64(net.minecraft.network.chat.Component.literal(
                "\u00a7a[DJ] \u9700 " + need + " \u5dee " + missing + " \u521b\u9020=" + creative + " \u6743\u9650=" + perm), false); } catch (Throwable ig64) {}
        if (!creative && !perm && missing > 0) {
            try { djMsg64(net.minecraft.network.chat.Component.literal(
                    "\u00a7c[DJ] \u751f\u5b58\u6750\u6599\u4e0d\u8db3\uff0c\u53d6\u6d88\u653e\u7f6e"), false); } catch (Throwable ig64) {}
        } else {
            if (creative && !perm && missing > 0) djCmd64("give @s minecraft:note_block " + missing);
            try {
                java.lang.reflect.Method gm = Class.forName("semmiedev.disc_jockey.JukeboxProjectorItem")
                        .getMethod("generateSongTemplate",
                                net.minecraft.world.level.Level.class,
                                net.minecraft.core.BlockPos.class,
                                semmiedev.disc_jockey.Song.class);
                gm.invoke(null, mc.level, mc.player.blockPosition().offset(2, 0, 0), song);
            } catch (Throwable ig64) {
                djCmd64("setblock ~2 ~ ~ minecraft:note_block");
            }
            if (perm) djCmd64("setblock ~2 ~1 ~ minecraft:note_block");
        }
        try { onCloseStatic64(mc); } catch (Throwable ig64) {}
    }
    private static void djCmd64(String cmd) {
        try {
            net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
            Object conn = mc.getClass().getMethod("getConnection").invoke(mc);
            if (conn == null) return;
            for (java.lang.reflect.Method m : conn.getClass().getMethods()) {
                if ((m.getName().equals("sendCommand") || m.getName().equals("sendChat"))
                        && m.getParameterCount() == 1 && m.getParameterTypes()[0] == String.class) {
                    m.invoke(conn, cmd); return;
                }
            }
        } catch (Throwable ig64) {}
    }
    private static void onCloseStatic64(net.minecraft.client.Minecraft mc) {
        try {
            java.lang.reflect.Method ms = semmiedev.disc_jockey.Main.class.getMethod("setScreenCompatStatic",
                    net.minecraft.client.Minecraft.class, net.minecraft.client.gui.screens.Screen.class);
            ms.invoke(null, mc, null); return;
        } catch (Throwable ig64) {}
        try {
            for (java.lang.reflect.Method dm : mc.getClass().getMethods()) {
                if (dm.getName().equals("setScreen") && dm.getParameterCount() == 1) { dm.invoke(mc, (Object) null); return; }
            }
        } catch (Throwable ig64) {}
    }

    public static void djMsg64(net.minecraft.network.chat.Component c, boolean b) {
        try {
            Object p = net.minecraft.client.Minecraft.getInstance().player;
            if (p != null) {
                for (Class<?> k = p.getClass(); k != null; k = k.getSuperclass()) {
                    for (java.lang.reflect.Method m : k.getDeclaredMethods()) {
                        if ((m.getName().equals("displayClientMessage") || m.getName().equals("sendSystemMessage") || m.getName().equals("sendMessage")) && m.getParameterCount() >= 1) {
                            try { m.setAccessible(true); if (m.getParameterCount() == 1) m.invoke(p, c); else m.invoke(p, c, b); return; } catch (Throwable ig) {}
                        }
                    }
                }
            }
        } catch (Throwable ig) {}
        try { System.out.println("[DJ] " + c.toString()); } catch (Throwable ig) {}
    }
    public static boolean djPerm64(Object p, int level) {
        try {
            for (Class<?> k = p.getClass(); k != null; k = k.getSuperclass()) {
                for (java.lang.reflect.Method m : k.getDeclaredMethods()) {
                    if ((m.getName().equals("hasPermissions") || m.getName().equals("getPermissionLevel")) && m.getParameterCount() <= 1) {
                        try {
                            m.setAccessible(true);
                            Object r = m.getParameterCount() == 0 ? m.invoke(p) : m.invoke(p, level);
                            if (r instanceof Number) return ((Number) r).intValue() >= level;
                            if (r instanceof Boolean) return (Boolean) r;
                        } catch (Throwable ig) {}
                    }
                }
            }
        } catch (Throwable ig) {}
        return false;
    }
    /** DJ_WELD_MATRIX: 主菜单 = 拿不到 level/player/gameMode */
    private boolean djInMenu263() {
        try {
            net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
            return mc == null || mc.level == null || mc.player == null || mc.gameMode == null;
        } catch (Throwable ignored) { return true; }
    }
    /** 播放: 主菜单 或 进世界后非生存 都焊死 */
    private boolean djWeldPlay263() {
        if (djInMenu263()) return true;
        try {
            net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
            return mc.gameMode.getPlayerMode() == null
                    || mc.gameMode.getPlayerMode() != net.minecraft.world.level.GameType.SURVIVAL;
        } catch (Throwable ignored) { return true; }
    }
    /** 全局播放: 只在主菜单焊死; 进世界后任何模式都放行 */
    private boolean djWeldGlobal263() { return djInMenu263(); }
    /** 只在需要时置灰, 生存模式完全不干预 (保住 ⑦ 重开GUI常亮 / 预览) */
    private void djClampMatrix263() {
        if (djWeldPlay263() && playButton != null) playButton.active = false;
        if (djWeldGlobal263() && globalPlayButton != null) globalPlayButton.active = false;
        // previewButton / playPauseButton / stopButton 一律不焊
    }

}
