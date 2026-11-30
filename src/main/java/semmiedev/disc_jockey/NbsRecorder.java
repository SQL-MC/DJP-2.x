package semmiedev.disc_jockey;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.NoteBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;


public final class NbsRecorder {

    private NbsRecorder() {}

    
    private static volatile boolean recording = false;
    private static volatile long startNanos = 0L;
    private static volatile BlockPos center = null;
    private static volatile int radius = 8;

    
    private static final List<long[]> captured =
            Collections.synchronizedList(new ArrayList<long[]>());

    private static volatile boolean hookTried = false;
    private static volatile boolean hookOk = false;

    
    private static volatile long dedupTick = -1L;
    private static volatile long dedupKey = 0L;

    // ---------------- 诊断统计（排查"录不到"用，停止录制时打印） ----------------
    private static volatile long statPolls = 0L;         
    private static volatile long statQueueNonEmpty = 0L; 
    private static volatile long statEvents = 0L;        
    private static volatile long statCaptured = 0L;      
    private static volatile long statOutRadius = 0L;     
    private static volatile long statNotNoteBlock = 0L;  
    private static volatile long statBadNote = 0L;       
    private static volatile String statQueueField = "(未找到)";

    
    private static final int NOTE_ID_OFFSET = 0;

    
    @Deprecated
    private static final boolean USE_MIXIN = false;

    

    
    private static final long QUEUE_POLL_MS = 4L;
    
    private static final java.util.Set<Object> seenEvents =
            Collections.newSetFromMap(new java.util.IdentityHashMap<Object, Boolean>());

    private static volatile Field queueFieldCache = null;
    private static volatile Thread queuePollThread = null;
    private static volatile boolean queueMode = false;

    public static final int MIN_RADIUS = 1;
    
    public static final int MAX_RADIUS = 64;
    public static final int DEFAULT_RADIUS = 8;

    
    public static final int MIN_TEMPO = 100;    
    public static final int MAX_TEMPO = 10000;  
    public static final int DEFAULT_TEMPO = 1000;

    
    private static int tempo = DEFAULT_TEMPO;
    
    private static volatile int recTempo = DEFAULT_TEMPO;
    
    private static String customName = null;

    
    private static long tickNanos() {
        int t = (recTempo > 0) ? recTempo : DEFAULT_TEMPO;
        long ns = 100_000_000_000L / t;
        return (ns <= 0L) ? 1_000_000L : ns;   
    }

    

    public static boolean isRecording() { return recording; }

    public static int getRadius() { return radius; }

    public static void setRadius(int r) {
        radius = Math.max(MIN_RADIUS, Math.min(MAX_RADIUS, r));
    }

    public static int getTempo() { return tempo; }

    
    public static void setTempo(int t) {
        tempo = Math.max(MIN_TEMPO, Math.min(MAX_TEMPO, t));
    }

    
    public static double ticksPerSecond() {
        return tempo / 100.0D;
    }

    
    public static String getCustomName() { return customName; }

    
    public static void setCustomName(String n) {
        if (n == null) { customName = null; return; }
        String s = n.trim();
        customName = s.isEmpty() ? null : s;
    }

    
    private static String buildSongName() {
        String base;
        if (customName != null && !customName.trim().isEmpty()) {
            base = customName.trim();
        } else {
            base = "Recording_" + new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.ROOT).format(new Date());
        }
        return base.replaceAll("[\\\\/:*?\"<>|]", "_");
    }

    
    public static int noteCount() { return captured.size(); }

    
    public static boolean isHookOk() { return hookOk; }

    
    public static boolean start(BlockPos c, int r) {
        if (recording) return false;
        center = (c != null) ? c.immutable() : null;
        setRadius(r);
        synchronized (captured) { captured.clear(); }
        dedupTick = -1L;
        dedupKey = 0L;
        startNanos = System.nanoTime();
        recTempo = (tempo > 0) ? tempo : DEFAULT_TEMPO;   
        recording = true;
        installHook();
        seenEvents.clear();
        statPolls = statQueueNonEmpty = statEvents = statCaptured = 0L;
        statOutRadius = statNotNoteBlock = statBadNote = 0L;
        ensurePollThread();   
        Main.LOGGER.info("[DJ] 音符盒录制开始：半径 {}，速度 {}（{} TPS，1 tick={}ms），中心 {}",
                radius, recTempo, String.format(Locale.ROOT, "%.2f", recTempo / 100.0D),
                (tickNanos() / 1_000_000L),
                (center == null ? "(跟随玩家)" : center.toShortString()));
        return true;
    }

    
    public static double elapsedSeconds() {
        if (!recording) return 0.0D;
        return (System.nanoTime() - startNanos) / 1_000_000_000.0D;
    }

    
    public static void cancel() {
        recording = false;
        synchronized (captured) { captured.clear(); }
        seenEvents.clear();
    }

    
    public static String stopAndSave() {
        if (!recording) return null;
        recording = false;
        seenEvents.clear();

        // ★ 诊断：无论成功与否都打印一次，用于定位"录不到"到底卡在哪一环
        Main.LOGGER.info("[DJ] 录制诊断：队列字段={} | 轮询={} 非空={} | 事件={} 记入={} | 丢弃[半径外={} 非音符盒={} 音高读失败={}]",
                statQueueField, statPolls, statQueueNonEmpty, statEvents, statCaptured,
                statOutRadius, statNotNoteBlock, statBadNote);

        List<long[]> snap;
        synchronized (captured) { snap = new ArrayList<long[]>(captured); }
        captured.clear();

        if (snap.isEmpty()) {
            Main.LOGGER.warn("[DJ] 录制结束但没有捕获到任何音符盒发声，未生成文件");
            return null;
        }

        try {
            Song song = new Song();
            song.name = buildSongName();
            song.fileName = song.name + ".nbs";
            song.displayName = song.name + " (" + song.fileName + ")";
            song.author = playerName();
            song.originalAuthor = "";
            song.description = "Recorded in-game by Disc Jockey";
            song.tempo = (short) recTempo;
            song.height = 1;                 
            song.timeSignature = 4;
            song.vanillaInstrumentCount = 10; 
            song.formatVersion = 0;

            long[] arr = new long[snap.size()];
            int maxTick = 0;
            for (int i = 0; i < arr.length; i++) {
                long[] e = snap.get(i);
                int tick = (int) e[0];
                int layer = 0;
                int inst = (int) e[1] & 0xFF;
                int noteId = (int) e[2];
                if (tick > maxTick) maxTick = tick;

                long packed = ((long) tick)
                            | ((long) layer << 16)
                            | ((long) inst << 32);
                arr[i] = Note.packNoteId(packed, noteId);
            }
            song.notes = arr;
            song.length = (short) Math.max(1, maxTick + 1);
            song.ensureDefaults();
            song.detectKeySignature();

            File dir = Main.songsFolder;
            if (dir == null) {
                Main.LOGGER.warn("[DJ] Main.songsFolder 未初始化，录音未保存");
                return null;
            }
            if (!dir.isDirectory()) dir.mkdirs();

            File out = new File(dir, song.fileName);
            song.save(out);
            Main.LOGGER.info("[DJ] 录制保存完成：{} 个音符 → {}", arr.length, out.getAbsolutePath());

            
            try {
                SongLoader.loadSongs();
            } catch (Throwable t) {
                Main.LOGGER.warn("[DJ] 录制后刷新歌曲列表失败：{}", String.valueOf(t));
            }
            return song.fileName;
        } catch (Throwable t) {
            Main.LOGGER.error("[DJ] 录制保存失败", t);
            return null;
        }
    }

    
    public static void onNoteBlockEvent(BlockPos pos, long nanoTime) {
        if (!recording || pos == null) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) return;
        final long ts = (nanoTime > 0L) ? nanoTime : System.nanoTime();
        final BlockPos p = pos.immutable();
        try {
            mc.execute(() -> capture(mc, p, ts));
        } catch (Throwable t) {
            
            capture(mc, p, ts);
        }
    }

    

    private static void capture(Minecraft mc, BlockPos pos, long ts) {
        if (!recording) return;
        if (mc == null || mc.level == null) return;

        if (!inRange(mc, pos)) { statOutRadius++; return; }

        BlockState st = mc.level.getBlockState(pos);
        if (!(st.getBlock() instanceof NoteBlock)) { statNotNoteBlock++; return; }

        int note = readNote(st);            
        if (note < 0 || note > 24) { statBadNote++; return; }

        int inst = readInstrument(st);      
        long tick = (ts - startNanos) / tickNanos();
        if (tick < 0L) tick = 0L;

        
        
        long key = (((long) inst) << 32) | (((long) note) << 8) | (tick & 0xFFL);
        if (tick == dedupTick && key == dedupKey) return;
        dedupTick = tick;
        dedupKey = key;

        
        captured.add(new long[]{ tick, inst, note + NOTE_ID_OFFSET });
        statCaptured++;
    }

    
    private static boolean inRange(Minecraft mc, BlockPos pos) {
        BlockPos c = center;
        if (c == null) {
            try {
                if (mc.player != null) c = mc.player.blockPosition();
            } catch (Throwable t) {}
        }
        if (c == null) return true;
        return Math.abs(pos.getX() - c.getX()) <= radius
            && Math.abs(pos.getY() - c.getY()) <= radius
            && Math.abs(pos.getZ() - c.getZ()) <= radius;
    }

    
    private static int readNote(BlockState st) {
        if (st == null) return -1;
        
        Object prop = staticProp("net.minecraft.world.level.block.state.properties.BlockStateProperties", "NOTE");
        if (prop == null) prop = staticProp("net.minecraft.world.level.block.NoteBlock", "NOTE");
        if (prop != null) {
            Object v = invokeGetValue(st, prop);
            if (v instanceof Integer i) return i.intValue();
        }
        
        
        try {
            for (Object p : st.getProperties()) {
                Object v = invokeGetValue(st, p);
                if (v instanceof Integer i && i >= 0 && i <= 24) return i;
            }
        } catch (Throwable t) {}
        return -1;
    }

    
    private static Object staticProp(String className, String fieldName) {
        try {
            Class<?> c = Class.forName(className);
            return c.getField(fieldName).get(null);
        } catch (Throwable t) {
            return null;
        }
    }

    
    private static int readInstrument(BlockState st) {
        try {
            for (String cn : new String[]{
                    "net.minecraft.world.level.block.state.properties.BlockStateProperties",
                    "net.minecraft.world.level.block.NoteBlock"}) {
                Class<?> c;
                try { c = Class.forName(cn); } catch (Throwable t) { continue; }
                for (String fn : new String[]{"NOTE_BLOCK_INSTRUMENT", "INSTRUMENT"}) {
                    try {
                        Field f = c.getField(fn);
                        Object prop = f.get(null);
                        Object v = invokeGetValue(st, prop);
                        if (v != null) return toNbsInstrument(v);
                    } catch (Throwable t) {}
                }
            }
        } catch (Throwable t) {}
        return 0;   
    }

    
    private static Object invokeGetValue(BlockState st, Object prop) {
        try {
            Method gm = BlockState.class.getMethod("getValue", Property.class);
            return gm.invoke(st, prop);
        } catch (Throwable t) {
            return null;
        }
    }

    private static Object invokeGetValue(BlockState st, String propFieldName) {
        Object prop = staticProp("net.minecraft.world.level.block.state.properties.BlockStateProperties", propFieldName);
        if (prop == null) prop = staticProp("net.minecraft.world.level.block.NoteBlock", propFieldName);
        if (prop == null) return null;
        try {
            return invokeGetValue(st, prop);
        } catch (Throwable t) {
            return null;
        }
    }

    
    private static int toNbsInstrument(Object inst) {
        try {
            Object[] table = Note.NBS_V4;
            for (int i = 0; i < table.length; i++) {
                if (table[i] != null && table[i].equals(inst)) return i;
            }
            String nm = String.valueOf(inst);
            for (int i = 0; i < table.length; i++) {
                if (table[i] != null && String.valueOf(table[i]).equalsIgnoreCase(nm)) return i;
            }
        } catch (Throwable t) {}
        return 0;
    }

    private static String playerName() {
        try {
            Minecraft mc = Minecraft.getInstance();
            if (mc != null && mc.player != null) {
                return mc.player.getName().getString();
            }
        } catch (Throwable t) {}
        return "";
    }

    

    
    
    private static void installHook() {
        if (hookTried) return;
        hookTried = true;

        
        boolean queue = tryServerBlockEventQueue();

        
        boolean netty = false;
        if (!queue) netty = tryNettyPipeline();

        
        if (!queue && !netty) tryNeoForgeEventBus();

        if (!hookOk) {
            Main.LOGGER.warn("[DJ] 音符盒包监听未注册成功；"
                    + "录制仍可用，但只会记录本 mod 自身发出的音符（自己弹琴 / MIDI 广播）");
        }
    }

    

    
    private static boolean tryServerBlockEventQueue() {
        Object level = resolveServerLevel();
        if (level == null) {
            Main.LOGGER.info("[DJ] 单人服务端 Level 不可用（应为联机客户端），跳过队列轮询");
            return false;
        }
        Field qf = resolveQueueField(level);
        if (qf == null) {
            Main.LOGGER.warn("[DJ] 找不到方块事件队列字段，跳过队列轮询");
            return false;
        }
        queueMode = true;
        hookOk = true;
        Main.LOGGER.info("[DJ] 音符盒包监听已注册（服务端方块事件队列轮询，无需 Mixin）");
        return true;
    }

    
    private static Object resolveServerLevel() {
        try {
            Minecraft mc = Minecraft.getInstance();
            if (mc == null) return null;

            Object server = null;
            for (String mn : new String[]{"getSingleplayerServer"}) {
                try {
                    server = mc.getClass().getMethod(mn).invoke(mc);
                    if (server != null) break;
                } catch (Throwable ignored) { }
            }
            if (server == null) {
                for (String fn : new String[]{"singleplayerServer", "integratedServer", "server"}) {
                    try {
                        Field f = mc.getClass().getDeclaredField(fn);
                        f.setAccessible(true);
                        server = f.get(mc);
                        if (server != null) break;
                    } catch (Throwable ignored) { }
                }
            }
            if (server == null) return null;

            for (String mn : new String[]{"overworld", "getOverworld"}) {
                try {
                    Object l = server.getClass().getMethod(mn).invoke(server);
                    if (l != null) return l;
                } catch (Throwable ignored) { }
            }
            for (String mn : new String[]{"getAllLevels", "getLevels"}) {
                try {
                    Object r = server.getClass().getMethod(mn).invoke(server);
                    if (r instanceof Iterable<?>) {
                        for (Object o : (Iterable<?>) r) if (o != null) return o;
                    }
                } catch (Throwable ignored) { }
            }
            return null;
        } catch (Throwable t) {
            return null;
        }
    }

    
    private static Field resolveQueueField(Object level) {
        if (queueFieldCache != null) return queueFieldCache;
        List<String> candidates = new ArrayList<>();
        Class<?> c = level.getClass();
        while (c != null && c != Object.class) {
            for (Field f : c.getDeclaredFields()) {
                try {
                    String g = f.getGenericType().getTypeName();
                    String fn = f.getName().toLowerCase();
                    String tn = f.getType().getTypeName();
                    boolean hit = (g != null && g.contains("BlockEvent"))
                               || fn.contains("blockevent")
                               || (tn != null && tn.contains("BlockEvent"));
                    if (!hit) continue;
                    // 只接受能装元素的容器（List/Set/Queue/Collection）
                    if (!java.util.Collection.class.isAssignableFrom(f.getType())) continue;
                    candidates.add(c.getSimpleName() + "." + f.getName() + " : " + g);
                    f.setAccessible(true);
                    queueFieldCache = f;
                    statQueueField = c.getSimpleName() + "." + f.getName();
                    Main.LOGGER.info("[DJ] 方块事件队列字段命中：{}（候选 {} 个：{}）",
                            statQueueField, candidates.size(), candidates);
                    return f;
                } catch (Throwable ignored) { }
            }
            c = c.getSuperclass();
        }
        Main.LOGGER.warn("[DJ] 未找到方块事件队列字段（level 类={}）",
                level == null ? "null" : level.getClass().getName());
        return null;
    }

    
    private static void ensurePollThread() {
        if (!queueMode) return;
        if (queuePollThread != null && queuePollThread.isAlive()) return;
        queuePollThread = new Thread(() -> {
            while (recording) {
                try {
                    drainQueue();
                    Thread.sleep(QUEUE_POLL_MS);
                } catch (InterruptedException e) {
                    break;
                } catch (Throwable ignored) { }
            }
        }, "DJ-BlockEventPoll");
        queuePollThread.setDaemon(true);
        queuePollThread.start();
    }

    
    private static void drainQueue() {
        try {
            statPolls++;
            for (Object level : resolveAllServerLevels()) {
                drainOneLevel(level);
            }
        } catch (Throwable ignored) { }
    }

    private static void drainOneLevel(Object level) {
        try {
            if (level == null) return;
            Field qf = resolveQueueField(level);
            if (qf == null) return;

            Object v = qf.get(level);
            if (!(v instanceof java.util.Collection<?> col)) return;

            Object[] snap;
            synchronized (col) {
                if (col.isEmpty()) {
                    seenEvents.clear();      
                    return;
                }
                statQueueNonEmpty++;
                snap = col.toArray();
            }
            if (seenEvents.size() > 4096) seenEvents.clear();

            for (Object o : snap) {
                if (o == null) continue;
                
                if (!seenEvents.add(o)) continue;

                Object pos = null;
                for (String mn : new String[]{"pos", "getPos"}) {
                    try {
                        pos = o.getClass().getMethod(mn).invoke(o);
                        if (pos != null) break;
                    } catch (Throwable ignored) { }
                }
                if (pos == null) {
                    
                    for (String fn : new String[]{"pos", "position"}) {
                        try {
                            java.lang.reflect.Field ff = o.getClass().getDeclaredField(fn);
                            ff.setAccessible(true);
                            pos = ff.get(o);
                            if (pos != null) break;
                        } catch (Throwable ignored) { }
                    }
                }
                if (pos instanceof BlockPos bp) {
                    statEvents++;
                    
                    onNoteBlockEvent(bp, System.nanoTime());
                }
            }
        } catch (Throwable ignored) { }
    }

    
    private static List<Object> resolveAllServerLevels() {
        List<Object> out = new ArrayList<>();
        Object ow = resolveServerLevel();
        if (ow != null) out.add(ow);
        try {
            Minecraft mc = Minecraft.getInstance();
            if (mc == null) return out;
            Object server = null;
            try { server = mc.getClass().getMethod("getSingleplayerServer").invoke(mc); }
            catch (Throwable ignored) { }
            if (server == null) return out;
            for (String mn : new String[]{"getAllLevels", "getLevels"}) {
                try {
                    Object r = server.getClass().getMethod(mn).invoke(server);
                    if (r instanceof Iterable<?>) {
                        for (Object o : (Iterable<?>) r) {
                            if (o != null && !out.contains(o)) out.add(o);
                        }
                    }
                    break;
                } catch (Throwable ignored) { }
            }
        } catch (Throwable ignored) { }
        return out;
    }

    
    private static boolean tryNettyPipeline() {
        try {
            Class.forName("io.netty.channel.ChannelInboundHandlerAdapter");
        } catch (Throwable t) {
            Main.LOGGER.warn("[DJ] Netty 不可用，跳过管道注入");
            return false;
        }
        try {
            Object conn = getConnectionObj();
            if (conn == null) {
                Main.LOGGER.warn("[DJ] 取不到客户端 connection，跳过管道注入");
                return false;
            }
            Object channel = findFieldByTypeName(conn, "io.netty.channel.Channel");
            if (channel == null) {
                Main.LOGGER.warn("[DJ] 取不到 netty Channel，跳过管道注入");
                return false;
            }
            Object pipeline = channel.getClass().getMethod("pipeline").invoke(channel);
            if (pipeline == null) return false;

            
            Object hook = Class.forName("semmiedev.disc_jockey.NbsRecorder$NettyHook")
                    .getDeclaredConstructor().newInstance();
            Class<?> handlerIface = Class.forName("io.netty.channel.ChannelHandler");

            try {
                pipeline.getClass()
                        .getMethod("addBefore", String.class, String.class, handlerIface)
                        .invoke(pipeline, "handler", "dj_nbs_recorder", hook);
            } catch (Throwable t) {
                
                pipeline.getClass()
                        .getMethod("addLast", String.class, handlerIface)
                        .invoke(pipeline, "dj_nbs_recorder", hook);
            }
            hookOk = true;
            Main.LOGGER.info("[DJ] 音符盒包监听已注册（Netty pipeline）");
            return true;
        } catch (Throwable t) {
            Main.LOGGER.warn("[DJ] Netty 管道注入失败：{}", String.valueOf(t));
            return false;
        }
    }

    
    static final class NettyHook extends io.netty.channel.ChannelInboundHandlerAdapter {
        @Override
        public void channelRead(io.netty.channel.ChannelHandlerContext ctx, Object msg)
                throws Exception {
            try {
                NbsRecorder.onPacketObject(msg);
            } catch (Throwable ignored) { }
            super.channelRead(ctx, msg);   
        }
    }

    
    private static Object getConnectionObj() {
        try {
            Minecraft mc = Minecraft.getInstance();
            if (mc == null) return null;
            try {
                Method m = mc.getClass().getMethod("getConnection");
                Object v = m.invoke(mc);
                if (v != null) return v;
            } catch (Throwable t) { }
            Class<?> c = mc.getClass();
            while (c != null) {
                for (String fn : new String[]{"connection", "packetListener",
                                              "clientPacketListener"}) {
                    try {
                        Field f = c.getDeclaredField(fn);
                        f.setAccessible(true);
                        Object v = f.get(mc);
                        if (v != null) return v;
                    } catch (Throwable t) { }
                }
                c = c.getSuperclass();
            }
        } catch (Throwable t) { }
        return null;
    }

    
    private static Object findFieldByTypeName(Object o, String typeName) {
        Class<?> want;
        try { want = Class.forName(typeName); } catch (Throwable t) { return null; }
        Class<?> c = o.getClass();
        while (c != null) {
            for (Field f : c.getDeclaredFields()) {
                if (!want.isAssignableFrom(f.getType())) continue;
                try {
                    f.setAccessible(true);
                    Object v = f.get(o);
                    if (v != null) return v;
                } catch (Throwable t) { }
            }
            c = c.getSuperclass();
        }
        return null;
    }

    
    public static void onPacketObject(Object packet) {
        if (!recording || packet == null) return;
        try {
            if (!packet.getClass().getName().contains("ClientboundBlockEventPacket")) return;
            BlockPos bp = extractBlockPos(packet);
            if (bp != null) onNoteBlockEvent(bp, System.nanoTime());
        } catch (Throwable ignored) { }
    }

    private static boolean tryNeoForgeEventBus() {
        Object bus = null;
        try {
            Class<?> nf = Class.forName("net.neoforged.neoforge.common.NeoForge");
            java.lang.reflect.Field f = nf.getField("EVENT_BUS");
            bus = f.get(null);
        } catch (Throwable t) {
            return false;   
        }
        String[] eventCandidates = new String[]{
                "net.neoforged.neoforge.client.event.ClientPacketEvent",
                "net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent",
                "net.neoforged.neoforge.network.event.RegisterPayloadHandlerEvent",
        };
        for (String ecn : eventCandidates) {
            Class<?> evCls;
            try { evCls = Class.forName(ecn); } catch (Throwable t) { continue; }
            try {
                Object proxy = Proxy.newProxyInstance(
                        NbsRecorder.class.getClassLoader(),
                        new Class<?>[]{ java.util.function.Consumer.class },
                        (p, method, args) -> {
                            try {
                                if (args != null && args.length > 0 && args[0] != null) {
                                    BlockPos bp = extractBlockPos(args[0]);
                                    if (bp == null) bp = extractBlockPosFromPacketField(args[0]);
                                    if (bp != null) onNoteBlockEvent(bp, System.nanoTime());
                                }
                            } catch (Throwable t) {}
                            return null;
                        });
                Method add = null;
                for (Method m : bus.getClass().getMethods()) {
                    if (m.getName().equals("addListener") && m.getParameterCount() == 1) { add = m; break; }
                }
                if (add == null) continue;
                add.invoke(bus, proxy);
                hookOk = true;
                Main.LOGGER.info("[DJ] 音符盒包监听已注册（NeoForge {}）", ecn);
                return true;
            } catch (Throwable t) {
                Main.LOGGER.warn("[DJ] NeoForge {} 注册失败：{}", ecn, String.valueOf(t));
            }
        }
        return false;
    }

    
    private static BlockPos extractBlockPosFromPacketField(Object ev) {
        try {
            for (Method m : ev.getClass().getMethods()) {
                if (m.getParameterCount() != 0) continue;
                String n = m.getName().toLowerCase();
                if (!(n.contains("packet") || n.contains("payload"))) continue;
                Object v = m.invoke(ev);
                if (v == null) continue;
                BlockPos bp = extractBlockPos(v);
                if (bp != null) return bp;
            }
        } catch (Throwable t) {}
        return null;
    }

    
    private static Object makeHandlerProxy(Class<?> iface) {
        try {
            return Proxy.newProxyInstance(
                    NbsRecorder.class.getClassLoader(),
                    new Class<?>[]{ iface },
                    (proxy, method, args) -> {
                        try {
                            if (args != null) {
                                for (Object a : args) {
                                    if (a == null) continue;
                                    BlockPos bp = extractBlockPos(a);
                                    if (bp != null) {
                                        onNoteBlockEvent(bp, System.nanoTime());
                                        break;
                                    }
                                }
                            }
                        } catch (Throwable t) {  }
                        return defaultValue(method.getReturnType());
                    });
        } catch (Throwable t) {
            return null;
        }
    }

    
    private static BlockPos extractBlockPos(Object o) {
        try {
            for (Method m : o.getClass().getMethods()) {
                if (m.getParameterCount() != 0) continue;
                if (!m.getReturnType().getName().endsWith("BlockPos")) continue;
                Object v = m.invoke(o);
                if (v instanceof BlockPos bp) return bp;
            }
        } catch (Throwable t) {}
        return null;
    }

    private static Object defaultValue(Class<?> rt) {
        if (rt == boolean.class) return Boolean.FALSE;
        if (rt == void.class) return null;
        if (rt == int.class) return Integer.valueOf(0);
        if (rt == long.class) return Long.valueOf(0L);
        if (rt == float.class) return Float.valueOf(0F);
        if (rt == double.class) return Double.valueOf(0D);
        if (rt == short.class) return Short.valueOf((short) 0);
        if (rt == byte.class) return Byte.valueOf((byte) 0);
        if (rt == char.class) return Character.valueOf((char) 0);
        return null;
    }
}
