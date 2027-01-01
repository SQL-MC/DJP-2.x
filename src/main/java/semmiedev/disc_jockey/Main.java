package semmiedev.disc_jockey;


import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.logging.LogUtils;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientChatReceivedEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.neoforge.registries.DeferredRegister;

import org.slf4j.Logger;

import semmiedev.disc_jockey.gui.screen.spectrum.SpectrumRendererManager;
import semmiedev.disc_jockey.gui.screen.spectrum.SpectrumVisualizer;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.Supplier;

@Mod(Main.MOD_ID)
public class Main {
    public static final String MOD_ID = "disc_jockey";
    public static final Component NAME = Component.translatable("disc_jockey.lit.6aa95a749d");

    public static final Logger LOGGER = LogUtils.getLogger();

    
    public interface TickListener {
        void onStartTick(net.minecraft.client.multiplayer.ClientLevel level);
    }
    public static final List<TickListener> TICK_LISTENERS = new ArrayList<>();

    public static final String VERSION;

    static {
        String v = "unknown";
        try (InputStream in = Main.class.getClassLoader()
                .getResourceAsStream("assets/disc_jockey/version.txt")) {
            if (in != null) {
                v = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))
                        .readLine().trim();
            }
        } catch (Exception ignored) {}
        VERSION = v;
    }

    public static final Previewer PREVIEWER = new Previewer();
    public static final SongPlayer SONG_PLAYER = new SongPlayer();
    public static final SpectrumVisualizer SPECTRUM = new SpectrumVisualizer();
    static { LyricsPlayer.register(); }

    public static final SpectrumDataSmoother SMOOTHER = new SpectrumDataSmoother();

    public static File songsFolder;

    public static semmiedev.disc_jockey.Config config;

    
    public static final ConfigHolder<semmiedev.disc_jockey.Config> configHolder =
            new ConfigHolder<>(() -> config, () -> semmiedev.disc_jockey.Config.SPEC.save());

    public static final class ConfigHolder<T> {
        private final Supplier<T> getter;
        private final Runnable saver;
        public ConfigHolder(Supplier<T> getter, Runnable saver) {
            this.getter = getter; this.saver = saver;
        }
        public T getConfig() { return getter.get(); }
        public void save() { saver.run(); }
    }

    private static boolean sentWelcome = false;

    private static KeyMapping openScreenKeyBind;
    private static KeyMapping muteKey;
    private static KeyMapping loopKey;
    private static KeyMapping transposeDownKey;
    private static KeyMapping transposeUpKey;
    private static KeyMapping djKey;
    private static KeyMapping pianoKey;

    public static float PREVIEW_SPEED = 1.0F;

    private static boolean mutedByDJ = false;

    
    private static Screen lastScreen = null;

    private static double savedMusicVolume = -1D;

    private static void muteGameMusic() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) return;
        try {
            var opt = mc.options.getSoundSourceOptionInstance(SoundSource.MUSIC);
            if (opt == null) return;
            if (savedMusicVolume < 0D) savedMusicVolume = (Double) opt.get();
            opt.set(0.0D);
        } catch (Throwable t) {
            LOGGER.warn("muteGameMusic failed: {}", t.getMessage());
        }
    }

    
    

    
    private void onScreenInit(net.neoforged.neoforge.client.event.ScreenEvent.Init.Post event) {
        Screen scr = event.getScreen();
        boolean isTitle = scr instanceof net.minecraft.client.gui.screens.TitleScreen;
        boolean isPause = scr instanceof net.minecraft.client.gui.screens.PauseScreen;
        if (!isTitle && !isPause) return;

        event.addListener(Button.builder(Component.translatable("disc_jockey.lit.42d5c49be9"),
                b -> Main.setScreenCompatStatic(net.minecraft.client.Minecraft.getInstance(),
                        new semmiedev.disc_jockey.gui.screen.DiscJockeyScreen(null)))
                .pos(10, 10).size(100, 20).build());
    }

    private static void restoreGameMusic() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || savedMusicVolume < 0D) return;
        try {
            var opt = mc.options.getSoundSourceOptionInstance(SoundSource.MUSIC);
            if (opt == null) return;
            opt.set(savedMusicVolume);
            savedMusicVolume = -1D;
        } catch (Throwable t) {
            LOGGER.warn("restoreGameMusic failed: {}", t.getMessage());
        }
    }

    private static final ConcurrentLinkedQueue<Screen> pendingScreens = new ConcurrentLinkedQueue<>();

    /** DJ_REG_MERGE: Custom Disc 物品以反射取出, 不引入编译期依赖(4 工程源码均无 custom_disc.*). */
    public static java.util.List<Object> djCustomDiscItems() {
        java.util.List<Object> out = new java.util.ArrayList<>();
        try {
            Class<?> c = Class.forName("custom_disc.items.ModItems");
            for (String n : new String[]{"BLANK_DISC", "JUKEBOX_MINECART_ITEM"}) {
                try { Object v = c.getField(n).get(null); if (v != null) out.add(v); }
                catch (Throwable ignored) {}
            }
        } catch (Throwable ignored) {}
        return out;
    }

    /** DJ_REG_MERGE: 以 Main 为单点触发 Custom Disc 侧注册; 类加载天然幂等, 重复入口不会二次注册. */
    private static void registerCustomDisc() {
        for (String cn : new String[]{"custom_disc.items.ModItems", "custom_disc.entity.ModEntities"}) {
            try { Class.forName(cn); } catch (Throwable ignored) {}
        }
        try {
            Class<?> n = Class.forName("custom_disc.network.ModNetwork");
            try { n.getMethod("register").invoke(null); } catch (Throwable ignored) {}
        } catch (Throwable ignored) {}
        System.out.println("[Disc Jockey] Custom Disc 注册已并入 Main, 物品数=" + djCustomDiscItems().size());
    }
    public static void openScreenOnNextTick(Screen screen) {
        if (screen != null) pendingScreens.offer(screen);
    }

    
    public static final DeferredRegister.Items ITEMS =
            DeferredRegister.createItems(MOD_ID);
    public static final DeferredRegister<CreativeModeTab> TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, MOD_ID);

    /** DJ_CD_V2: 口袋唱片机, 与投影仪同处 Main 单点注册. */
    public static final Supplier<net.minecraft.world.item.Item> POCKET_JUKEBOX_ITEM =
            ITEMS.registerItem("pocket_jukebox",
                    p -> new semmiedev.disc_jockey.wax.core.WaxPocketJukeboxItem(p.stacksTo(1)));
    public static final Supplier<JukeboxProjectorItem> JUKEBOX_PROJECTOR_ITEM =
            ITEMS.registerItem("jukebox_projector",
                    props -> {
                        JukeboxProjectorItem item =
                                new JukeboxProjectorItem(props.stacksTo(16));
                        JukeboxProjectorItem.INSTANCE = item;
                        return item;
                    });
    public static ItemStack JUKEBOX_PROJECTOR_STACK() {
        try { return new ItemStack(JUKEBOX_PROJECTOR_ITEM.get()); } catch (Throwable ignored) { return ItemStack.EMPTY; }
    }
    
    public static Item JUKEBOX_PROJECTOR() { try { return JUKEBOX_PROJECTOR_ITEM.get(); } catch (Throwable ignored) { return null; } }

    public static final Supplier<CreativeModeTab> DJ_TAB = TABS.register("dj_tab",
            () -> CreativeModeTab.builder()
                    .title(Component.translatable(MOD_ID, "jukebox_projector"))
                    .icon(() -> Config.INSTANCE.enableJukeboxProjectorItem ? new ItemStack(JUKEBOX_PROJECTOR_ITEM.get()) : ItemStack.EMPTY)
                                         .displayItems((params, output) -> {
                         if (Config.INSTANCE.enableJukeboxProjectorItem) {
                             try { output.accept(JUKEBOX_PROJECTOR_ITEM.get()); } catch (Throwable ignored) {}
                         }
                         try { output.accept(POCKET_JUKEBOX_ITEM.get()); } catch (Throwable ignored) {}
                         try { output.accept(semmiedev.disc_jockey.wax.core.WaxRegistry.BLANK_DISC.get()); } catch (Throwable ignored) {}
                         try { output.accept(semmiedev.disc_jockey.wax.core.WaxRegistry.WRITTEN_DISC.get()); } catch (Throwable ignored) {}
                         })
                    .build());

    public Main(IEventBus bus, ModContainer container) {
        ITEMS.register(bus);
        TABS.register(bus);
        semmiedev.disc_jockey.wax.core.WaxRegistry.register(bus);
        bus.addListener(semmiedev.disc_jockey.wax.net.WaxNetwork::onRegisterPayloads);
        registerCustomDisc();
        bus.addListener((net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent e) -> {
            if (e.getTabKey() == DiscJockeyCreativeTab.KEY) {
                for (Object it : djCustomDiscItems()) if (it != null) e.accept((net.minecraft.world.level.ItemLike) it);
            }
        });
        container.registerConfig(ModConfig.Type.CLIENT, Config.SPEC);
        config = Config.INSTANCE;
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(
                (net.neoforged.neoforge.client.event.ClientTickEvent.Post e) -> refundProjectorIfDisabled(net.minecraft.client.Minecraft.getInstance())); 
        // DJ_264_NEO_TICK: 26.3 wax tick drivers
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.client.event.ClientTickEvent.Post e) -> {
            semmiedev.disc_jockey.wax.audio.WaxPlayer.tick();
            semmiedev.disc_jockey.wax.audio.WaxNbsBridge.tick();
            semmiedev.disc_jockey.wax.audio.WaxVanillaPlay.tick();
            semmiedev.disc_jockey.wax.audio.WaxNbsSoundEmitter.tick();
        });
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.tick.ServerTickEvent.Post e) -> semmiedev.disc_jockey.wax.net.WaxDispatch.tick());

        songsFolder = new File(FMLPaths.CONFIGDIR.get().toFile()
                + File.separator + MOD_ID + File.separator + "songs");
        if (!songsFolder.isDirectory()) songsFolder.mkdirs();
        SongLoader.loadSongs();

        bus.addListener((FMLClientSetupEvent e) -> onClientSetup());
        bus.addListener(this::onRegisterKeyMappings);

        NeoForge.EVENT_BUS.addListener(this::onRegisterCommands);
        NeoForge.EVENT_BUS.addListener(this::onClientTick);
        NeoForge.EVENT_BUS.addListener(this::onRenderGui);
        NeoForge.EVENT_BUS.addListener(this::onClientChat);
        NeoForge.EVENT_BUS.addListener(this::onScreenInit);        
        NeoForge.EVENT_BUS.addListener(this::onClientDisconnect);  

        LyricsChat.register();
    }

    
    @SubscribeEvent
    public void onRegisterKeyMappings(RegisterKeyMappingsEvent event) {
        openScreenKeyBind = new KeyMapping(MOD_ID + ".key_bind.open_screen",
                InputConstants.KEY_J, KeyMapping.Category.MISC);
        muteKey = new KeyMapping(MOD_ID + ".key_bind.preview_mute",
                InputConstants.KEY_M, KeyMapping.Category.MISC);
        loopKey = new KeyMapping(MOD_ID + ".key_bind.preview_loop",
                InputConstants.KEY_L, KeyMapping.Category.MISC);
        transposeDownKey = new KeyMapping(MOD_ID + ".key_bind.transpose_down",
                InputConstants.KEY_LBRACKET, KeyMapping.Category.MISC);
        transposeUpKey = new KeyMapping(MOD_ID + ".key_bind.transpose_up",
                InputConstants.KEY_RBRACKET, KeyMapping.Category.MISC);
        djKey = new KeyMapping("🎵", InputConstants.KEY_B, KeyMapping.Category.MISC);
        pianoKey = new KeyMapping("🎹", InputConstants.KEY_P, KeyMapping.Category.MISC);

        event.register(openScreenKeyBind);
        event.register(muteKey);
        event.register(loopKey);
        event.register(transposeDownKey);
        event.register(transposeUpKey);
        event.register(djKey);
        event.register(pianoKey);
    }
    private void onClientSetup() {
        LOGGER.info("[Disc Jockey] Client setup complete (NeoForge 26.3).");
    }

    private void onClientChat(ClientChatReceivedEvent e) {
        
    }

    
    @SubscribeEvent
    public void onClientTick(ClientTickEvent.Post event) {
        Minecraft client = Minecraft.getInstance();
        if (client == null) return;

        
        if (client.level != null) {
            try {
                if (SONG_PLAYER.running && !mutedByDJ) muteGameMusic();

                for (TickListener listener : new ArrayList<>(TICK_LISTENERS)) {
                    if (listener instanceof Previewer) continue;
                    listener.onStartTick(client.level);
                }
                
                AudioLevelCollector.update();
            } catch (Exception e) {
                LOGGER.error("Tick crashed, stopping safely", e);
                SONG_PLAYER.stop();
                PREVIEWER.stop();
                restoreGameMusic();
            }
        }

        
        
        //   SoundManager 分支（不依赖 level/player）→ 主菜单可预览，
        
        if (Previewer.isRunning()) {
            try {
                Previewer.getInstance().onStartTick(client.level);
            } catch (Exception e) {
                LOGGER.error("Previewer tick crashed", e);
                Previewer.stop();
            }
        }

        
        
        SPECTRUM.tick();
        SMOOTHER.tick();

        
        Screen nextScreen;
        while ((nextScreen = pendingScreens.poll()) != null) {
            setScreenCompat(client, nextScreen);
        }

        if (!sentWelcome) {
            sentWelcome = true;
            sendSystemMessage(client,
                    Component.translatable("disc_jockey.lit.75277de896"), false);
        }

        if (openScreenKeyBind != null && openScreenKeyBind.consumeClick()) {
            if (SongLoader.loadingSongs) {
                sendSystemMessage(client, Component.translatable(MOD_ID + ".still_loading"), false);
                SongLoader.showToast = true;
            } else {
                setScreenCompat(client, new semmiedev.disc_jockey.gui.screen.DiscJockeyScreen(null));
            }
        }

        if (muteKey != null && muteKey.consumeClick()) {
            Previewer.previewMute = !Previewer.previewMute;
            sendSystemMessage(client, Component.literal("§b[Disc Jockey] §fPreview "
                    + (Previewer.previewMute ? "§cMuted" : "§aUnmuted")), true);
        }

        if (loopKey != null && loopKey.consumeClick()) {
            Previewer.loopPreview = !Previewer.loopPreview;
            sendSystemMessage(client, Component.literal("§b[Disc Jockey] §fPreview Loop "
                    + (Previewer.loopPreview ? "§aON" : "§cOFF")), true);
        }

        boolean transposed = false;
        int newVal = Main.SONG_PLAYER.transpose;
        if (transposeDownKey != null && transposeDownKey.consumeClick()) {
            newVal = Main.SONG_PLAYER.transpose - 1;
            if (newVal < -24) newVal = -24;
            transposed = true;
        }
        if (transposeUpKey != null && transposeUpKey.consumeClick()) {
            newVal = Main.SONG_PLAYER.transpose + 1;
            if (newVal > 24) newVal = 24;
            transposed = true;
        }
        if (transposed) {
            Main.SONG_PLAYER.transpose = newVal;
            if (Main.SONG_PLAYER.song != null) {
                NoteClamper.buildFoldedNotes(Main.SONG_PLAYER.song, newVal);
            }
            if (Main.SONG_PLAYER.song != null && Main.SONG_PLAYER.running) {
                Main.SONG_PLAYER.tuner.reset();
            }
            String display = String.format(java.util.Locale.ROOT, "%+d", newVal);
            if (display.equals("+0")) display = "0";
            sendSystemMessage(client, Component.literal("§b[Disc Jockey] §fTranspose §e" + display), true);
        }

        // --- B / P 快捷键开界面 ---
        Screen currentScreen = getCurrentScreen(client);
        while (djKey != null && djKey.consumeClick()) {
            if (currentScreen == null) {
                setScreenCompat(client, new semmiedev.disc_jockey.gui.screen.DiscJockeyScreen(null));
            } else if (currentScreen instanceof semmiedev.disc_jockey.gui.screen.DiscJockeyScreen) {
                ((semmiedev.disc_jockey.gui.screen.DiscJockeyScreen) currentScreen).onClose();
            }
        }
        while (pianoKey != null && pianoKey.consumeClick()) {
            try {
                Class<?> pianoClass = Class.forName("semmiedev.disc_jockey.gui.screen.PianoKeyboardScreen");
                java.lang.reflect.Constructor<?> ctor = pianoClass.getConstructor(Screen.class);
                setScreenCompat(client, (Screen) ctor.newInstance(currentScreen));
            } catch (Throwable t) {
                LOGGER.warn("无法打开钢琴界面：{}", t.getMessage());
            }
        }

        
        
    }

    
    @SubscribeEvent
    public void onRenderGui(RenderGuiEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) return;

        Screen screen = getCurrentScreen(mc);
        boolean inDjScreen = screen != null
                && screen.getClass().getName().contains("DiscJockeyScreen");

        
        
        if (!config.spectrumAlwaysVisible && !inDjScreen) return;

        // ★ 修复5b：只在世界内要求"正在播放"；主菜单交给数据源自己决定
        if (mc.level != null && !SONG_PLAYER.running && !Previewer.isRunning()) return;

        GuiGraphicsExtractor graphics = event.getGuiGraphics();
        int width = graphics.guiWidth();
        int height = graphics.guiHeight();
        int bottomY = height - 75;

        SpectrumRendererManager.render(graphics, width, height,
                SMOOTHER.getSmoothedLevels(), 15, bottomY);
    }

    
    
    public void onRegisterCommands(RegisterClientCommandsEvent event) {
        DiscjockeyCommand.register(event.getDispatcher());
    }

    
    public static Screen openConfigScreen(Screen parent) {
        return new ConfigScreen(parent);
    }

    // ==================== 断线 / 退出 ====================
    @SubscribeEvent
    public void onClientDisconnect(ClientPlayerNetworkEvent.LoggingOut event) {
        PREVIEWER.stop();
        SONG_PLAYER.stop();
        restoreGameMusic();
    }

    

    private static Screen getCurrentScreen(Minecraft mc) {
        return lastScreen;
    }

    private static int getScreenHeight(Minecraft mc) {
        try {
            return mc.getWindow().getGuiScaledHeight();
        } catch (Throwable ignored) {
            return 480;
        }
    }

    private static void renderSpectrumStandalone(GuiGraphicsExtractor graphics) {
        try {
            int w = graphics.guiWidth();
            int h = graphics.guiHeight();
            if (w <= 0 || h <= 0) return;
            SpectrumRendererManager.render(graphics, w, h, SMOOTHER.getSmoothedLevels(), 15, h - 55);
        } catch (Throwable ignored) {}
    }

    private static void setScreenCompat(Minecraft mc, Screen screen) {
        if (mc == null) return;
        lastScreen = screen;
        mc.setScreenAndShow(screen);
    }

    public static void setScreenCompatStatic(Object mc, Screen screen) {
        Minecraft client = Minecraft.getInstance();
        if (client == null) return;
        client.execute(() -> setScreenCompat(client, screen));
    }

    
    private static void sendSystemMessage(Minecraft mc, Component msg, boolean overlay) {
        if (mc == null) return;
        if (mc.player != null) {
            mc.player.sendSystemMessage(msg);
        } else {
            LOGGER.info("[DJ] {}", msg.getString());
        }
    }

    public static void playSafeOnMainMenu(int noteId, float volume) {
        try {
            Minecraft mc = Minecraft.getInstance();
            playNoteViaSoundManager(mc, noteId, volume);
        } catch (Throwable t) {
            LOGGER.warn("Main menu play failed (noteId={}): {}", noteId, t.getMessage());
        }
    }

    private static void playNoteViaSoundManager(Minecraft mc, int noteId, float volume) {
        try {
            float pitch = 0.5f + (noteId / 87.0f) * 1.5f;
            pitch = Math.max(0.5f, Math.min(2.0f, pitch));
            volume = Math.max(0.0f, Math.min(1.0f, volume));

            SoundEvent se = SoundEvents.NOTE_BLOCK_HARP.value();
            mc.getSoundManager().play(SimpleSoundInstance.forUI(
                    se, pitch, volume));
        } catch (Throwable t) {
            LOGGER.warn("playNoteViaSoundManager failed (noteId={}): {}", noteId, t.getMessage());
        }
    }

    
    private static int djRefundCooldown = 0;
    public static void refundProjectorIfDisabled(net.minecraft.client.Minecraft client) {
        if (client == null) return;
        boolean on = config != null && config.enableJukeboxProjectorItem;
        if (on != djLastEnabled) {
            djLastEnabled = on;
            try { reloadCreativeTabs(client, on); }
            catch (Throwable t) { System.out.println("[Disc Jockey] reload FAILED: " + t); }
        }
        if (on) return;
        if (++djRefundCooldown < 20) return;
        djRefundCooldown = 0;
        if (!client.hasSingleplayerServer()) return;
        final net.minecraft.client.server.IntegratedServer srv = client.getSingleplayerServer();
        if (srv == null || client.player == null) return;
        // DJ_CME_FIX: 投递到服务端线程, 避免渲染线程改容器时 advancement 触发器 HashMap 并发修改.
        srv.execute(() -> {
            try {
                if (client.player == null) return;
                net.minecraft.server.level.ServerPlayer sp = srv.getPlayerList().getPlayer(client.player.getUUID());
                if (sp == null) return;
                net.minecraft.world.entity.player.Inventory inv = sp.getInventory();
                int total = 0;
                for (int i = 0; i < inv.getContainerSize(); i++) {
                    net.minecraft.world.item.ItemStack st = inv.getItem(i);
                    if (st.isEmpty()) continue;
                    String id = BuiltInRegistries.ITEM.getKey(st.getItem()).toString();
                    if (!id.contains("jukebox_projector")) continue;
                    total += st.getCount();
                    inv.removeItem(i, st.getCount());
                }
                if (total <= 0) return;
                net.minecraft.world.item.Item[] djMats = { net.minecraft.world.item.Items.NETHERITE_INGOT, net.minecraft.world.item.Items.JUKEBOX };
                int[] djCounts = { total * 6, total * 3 };
                for (int djM = 0; djM < 2; djM++) {
                    int djLeft = djCounts[djM];
                    net.minecraft.world.item.Item djMat = djMats[djM];
                    for (int djI = 0; djI < inv.getContainerSize() && djLeft > 0; djI++) {
                        net.minecraft.world.item.ItemStack djCur = inv.getItem(djI);
                        if (!djCur.isEmpty() && djCur.getItem() == djMat && djCur.getCount() < 64) {
                            int djAdd = Math.min(djLeft, 64 - djCur.getCount());
                            inv.setItem(djI, new net.minecraft.world.item.ItemStack(djMat, djCur.getCount() + djAdd));
                            djLeft -= djAdd;
                        }
                    }
                    for (int djI = 0; djI < inv.getContainerSize() && djLeft > 0; djI++) {
                        if (inv.getItem(djI).isEmpty()) {
                            int djAdd = Math.min(djLeft, 64);
                            inv.setItem(djI, new net.minecraft.world.item.ItemStack(djMat, djAdd));
                            djLeft -= djAdd;
                        }
                    }
                }
                sp.containerMenu.broadcastFullState();
                System.out.println("[Disc Jockey] refunded " + total + " projectors on server thread: +" + (total * 6) + " netherite_ingot, +" + (total * 3) + " jukebox");
            } catch (Throwable t) { System.out.println("[Disc Jockey] refund FAILED: " + t); }
        });
    }

    
    private static boolean djLastEnabled = true;
    private static Object djTabRef = null; 
    public static void reloadCreativeTabs(net.minecraft.client.Minecraft client, boolean on) {
        try {
            Object proj = null;
            try { proj = Class.forName("semmiedev.disc_jockey.JukeboxProjectorItem").getField("INSTANCE").get(null); } catch (Throwable t) {}
            if (proj == null) { try { Object h = Class.forName("semmiedev.disc_jockey.Main").getField("JUKEBOX_PROJECTOR_ITEM").get(null); proj = h.getClass().getMethod("get").invoke(h); } catch (Throwable t) {} }
            if (proj == null) { try { proj = Class.forName("semmiedev.disc_jockey.Main").getField("JUKEBOX_PROJECTOR").get(null); } catch (Throwable t) {} }
            net.minecraft.world.item.ItemStack addStack = null;
            if (on) {
                addStack = new net.minecraft.world.item.ItemStack(JUKEBOX_PROJECTOR_ITEM.get());
            } 
            Object reg = null;
            String regField = "none";
            for (java.lang.reflect.Field f : BuiltInRegistries.class.getDeclaredFields()) {
                if (f.getName().toUpperCase().contains("CREATIVE")) { try { f.setAccessible(true); reg = f.get(null); regField = f.getName(); } catch (Throwable t) {} break; }
            }
            int changed = 0;
            if (reg != null) {
                java.lang.reflect.Method itM = null;
                for (java.lang.reflect.Method m : reg.getClass().getMethods()) { if (m.getName().equals("iterator") && m.getParameterCount() == 0) { itM = m; break; } }
                if (itM != null) {
                    java.util.Iterator<?> tabs = (java.util.Iterator<?>) itM.invoke(reg);
                    while (tabs.hasNext()) {
                        Object tab = tabs.next();
                        for (java.lang.reflect.Field f : tab.getClass().getDeclaredFields()) {
                            if (!f.getName().toLowerCase().contains("displayitems")) continue;
                            try {
                                f.setAccessible(true);
                                Object col = f.get(tab);
                                if (!(col instanceof java.util.Collection)) continue;
                                java.util.Collection<Object> cc = (java.util.Collection<Object>) col;
                                boolean has = false;
                                java.util.Iterator<Object> ci = cc.iterator();
                                while (ci.hasNext()) {
                                    Object s = ci.next();
                                    if (s == null) continue;
                                    try {
                                        Object k = BuiltInRegistries.ITEM.getKey(((net.minecraft.world.item.ItemStack) s).getItem());
                                        if (k != null && k.toString().contains("jukebox_projector")) {
                                            has = true;
                                            if (!on) { try { ci.remove(); changed++; } catch (Throwable t) { System.out.println("[Disc Jockey] reload remove FAILED: " + t); } }
                                        }
                                    } catch (Throwable t) {}
                                }
                                if (!on && has) djTabRef = tab; 
                                if (on && !has && addStack != null && tab == djTabRef) {
                                    try { cc.add(addStack); changed++; }
                                    catch (Throwable t) {
                                        try { java.util.List<Object> nl = new java.util.ArrayList<Object>(cc); nl.add(addStack); f.set(tab, nl); changed++; }
                                        catch (Throwable t2) { System.out.println("[Disc Jockey] reload add FAILED: " + t2); }
                                    }
                                }
                            } catch (Throwable t) { System.out.println("[Disc Jockey] reload tab FAILED: " + t); }
                        }
                    }
                }
            }
            // 确证名: Minecraft.setScreenAndShow(Screen), 不是 setScreen/setGuiScreen.
            Object scr = null;
            java.lang.reflect.Field sf = null;
            for (Class<?> k = client.getClass(); k != null && sf == null; k = k.getSuperclass()) { try { sf = k.getDeclaredField("screen"); } catch (Throwable t) {} }
            if (sf != null) { try { sf.setAccessible(true); scr = sf.get(client); } catch (Throwable t) {} }
            boolean refreshed = false;
            if (scr != null) {
                try { client.setScreenAndShow(null); client.setScreenAndShow((net.minecraft.client.gui.screens.Screen) scr); refreshed = true; }
                catch (Throwable t) { System.out.println("[Disc Jockey] reload screen FAILED: " + t); }
            }
            System.out.println("[Disc Jockey] reload: on=" + on + " proj=" + (proj != null) + " stack=" + (addStack != null) +
                " reg=" + regField + " changed=" + changed + " djTab=" + (djTabRef != null) + " screen=" + (scr == null ? "null" : scr.getClass().getSimpleName()) + " refreshed=" + refreshed);
        } catch (Throwable t) { System.out.println("[Disc Jockey] reload FAILED: " + t); }
    }
}

