package semmiedev.disc_jockey;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;


public final class RedstoneTrackExporter {
    private RedstoneTrackExporter() {}

    public static boolean SPLIT_BY_LAYER = true;   

    private static final String[] INST_BLOCK = {
        "minecraft:dirt", "minecraft:oak_planks", "minecraft:stone", "minecraft:sand",
        "minecraft:glass", "minecraft:white_wool", "minecraft:clay", "minecraft:gold_block",
        "minecraft:packed_ice", "minecraft:bone_block", "minecraft:iron_block",
        "minecraft:soul_sand", "minecraft:pumpkin", "minecraft:emerald_block",
        "minecraft:hay_block", "minecraft:glowstone", "minecraft:copper_block",
        "minecraft:exposed_copper", "minecraft:weathered_copper", "minecraft:oxidized_copper"
    };

    private static final String K = "minecraft:stone";
    private static final String G = "minecraft:glass";
    private static final String A = "minecraft:air";

    
    private static final String WIRE_Z =   
        "minecraft:redstone_wire[east=none,west=none,north=side,south=side]";
    private static final String WIRE_X =   
        "minecraft:redstone_wire[east=side,west=side,north=none,south=none]";
    private static final String WIRE_J =   
        "minecraft:redstone_wire[east=side,west=none,north=side,south=side]";
    private static final String WIRE_S =   // 阶梯竖井：让游戏按高度差自行判定 up/side
        "minecraft:redstone_wire[east=side,west=side,north=none,south=none]";

    
    private static final String WIRE_R_E =   
        "minecraft:redstone_wire[east=side,west=none,north=side,south=side]";
    private static final String WIRE_R_W =   
        "minecraft:redstone_wire[east=none,west=side,north=side,south=side]";
    private static final String WIRE_UP_R =  
        "minecraft:redstone_wire[east=side,west=side,north=none,south=none]";
    
    private static final String WIRE_R_BUS =
        "minecraft:redstone_wire[east=side,west=side,north=side,south=side]";

    
    private static final String FACE_POS = System.getProperty("dj.posFacing", "west");
    private static final String FACE_NEG = System.getProperty("dj.negFacing", "east");
    
    private static final String FACE_LEFT  = System.getProperty("dj.leftFacing",  "south");
    private static final String FACE_RIGHT = System.getProperty("dj.rightFacing", "north");
    private static final String WIRE_J_W =   
        "minecraft:redstone_wire[east=side,west=none,north=side,south=side]";
    private static final String WIRE_J_E =   
        "minecraft:redstone_wire[east=none,west=side,north=side,south=side]";

    public static File exportSong(Song song) throws IOException {
        Result r = build(song);
        File dir = new File("config/disc_jockey/redstone");
        if (!dir.exists() && !dir.mkdirs()) throw new IOException("cannot create " + dir);
        String nm = str(song, "fileName");
        if (nm == null || nm.isEmpty()) nm = str(song, "name");
        File out = new File(dir, safeName(nm) + ".mcfunction");
        Files.writeString(out.toPath(), r.commands, StandardCharsets.UTF_8);
        placeInWorld(r.commands);       
        return out;
    }

    
    public static Result build(Song song) {
        long[] a = (long[]) val(song, "notes");
        if (a == null || a.length == 0) a = (long[]) val(song, "foldedNotes");
        if (a == null) a = new long[0];
        List<N> all = new ArrayList<>();
        for (long p : a) all.add(new N(
            (int)(p & 0xFFFFL), (int)((p >>> 16) & 0xFFFFL),
            (int)((p >>> 32) & 0xFFL), Note.extractNoteId(p)));
        if (all.isEmpty()) throw new IllegalStateException("no notes to export");

        int tempo = intOf(song, "tempo", 1000);
        if (tempo <= 0) tempo = 1000;
        final double msPerTickD = 100000.0 / tempo;
        Integer tickOverride = Integer.getInteger("dj.tickUnits");
        int units = (tickOverride != null) ? Math.max(1, tickOverride)
                : Math.max(1, (int) Math.round(msPerTickD / 100.0));   // 仅显示 / 手动覆盖
        final double rtPerTickGlobal = (tickOverride != null) ? units : msPerTickD / 100.0;   // 每 NBS tick 的红石档数(1 档 = 0.1s)
        
        
        // 0=回到 V3(略顿)  1=默认(比 V3 快 1 档)  2/3=更快  -1/-2=补回更慢。
        
        int bridgeComp = Math.max(-3, Math.min(3, Integer.getInteger("dj.bridgeComp", 0)));
        
        int centerTp = Math.max(0, Math.min(2, Integer.getInteger("dj.centerTp", 2)));
        List<Object> customs = customs(song);
        int vc = vanillaCount(song);

        
        TreeMap<Integer, TreeMap<Integer, N>> grid = new TreeMap<>();
        TreeSet<Integer> laneSet = new TreeSet<>();
        for (N n : all) {
            laneSet.add(n.layer);
            grid.computeIfAbsent(n.tick, k -> new TreeMap<>()).put(n.layer, n);
        }
        int[] sparse = new int[grid.size()];
        { int i = 0; for (int k : grid.keySet()) sparse[i++] = k; }
        // DJ_RTFIX: 大间隔插入空帧, 使每档 repeater 的延迟 <= 4rt 可表达(休止符不再被 clamp 削平).
        boolean denseFrames = !"false".equalsIgnoreCase(System.getProperty("dj.denseFrames", "true"));
        int denseAdded = 0;
        List<Integer> dense = new ArrayList<>();
        if (denseFrames) {
            for (int g = 0; g < sparse.length; g++) {
                dense.add(sparse[g]);
                if (g + 1 >= sparse.length) continue;
                int gap = sparse[g + 1] - sparse[g];
                int need = (int) Math.max(1, Math.ceil(gap * rtPerTickGlobal / 4.0));
                for (int j = 1; j < need; j++) {
                    int cand = sparse[g] + (int) Math.round(gap * (double) j / need);
                    if (!grid.containsKey(cand)) { dense.add(cand); denseAdded++; }
                }
            }
        } else {
            for (int v : sparse) dense.add(v);
        }
        int F = dense.size();
        int[] frames = new int[F];
        { int i = 0; for (int k : dense) frames[i++] = k; }
        int L = laneSet.size();
        int[] laneIds = new int[L];
        { int i = 0; for (int k : laneSet) laneIds[i++] = k; }

        // 每片帧数：让 dX≈dY（4*levels ≈ 2T+4），也支持 -Ddj.slice / -Ddj.side 强制
        int T = Integer.getInteger("dj.slice", 0);
        if (T <= 0) {
            int side = Integer.getInteger("dj.side", 0);
            if (side > 0) T = Math.max(2, (side - 4) / 2);
            else T = Math.max(2, (int) Math.round(Math.sqrt(2.0 * F)));
        }
        T = Math.max(1, Math.min(T, F));
        int levels = (F + T - 1) / T;
        int W = 2 * T + 2;                 
        int ZC = 2 * L;                    // 阶梯/回送专用 Z 行（在所有音轨之外）
        int M = all.size();

        List<String> cmds = new ArrayList<>();
        cmds.add("# DJ_V6_PULSE_TP  notes=" + M + "  frames=" + F + "  lanes=" + L
            + "  slice=" + T + "  levels=" + levels
            + "  dX=" + (W + 2) + " dY=" + (4 * levels) + " dZ=" + (ZC + 1)
            + "  tempo=" + tempo + " units=" + units + " rtPerTick=" + String.format("%.3f", rtPerTickGlobal) + " denseAdd=" + denseAdded
            + "  pitchBase=12(note24->2.0,noOctaveFold)  bridgeComp=" + bridgeComp
            + " centerTp=" + centerTp + " pulse=button");

        
        
        int first = Math.max(2, Integer.getInteger("dj.feedFirst", 6));
        if ((first & 1) == 1) first++;            
        int span = Math.max(4, Integer.getInteger("dj.feedSpan", 10));
        if ((span & 1) == 1) span++;
        int zMid = 2 * (L / 2) + 1;              
        for (int lv = 0; lv < levels; lv++) {
            int Y = 4 * lv;                       // 支撑层 Y / 轨面 Y+1 / 发声留空 Y+2
            boolean rev = (lv % 2 == 1);          
            String face = rev ? FACE_NEG : FACE_POS;
            int xIn  = rev ? W : 0;               
            int xOut = rev ? 0 : W;               
            int sOut = xOut == 0 ? -1 : 1;        
            int xFirst = rev ? W - 1 : 1;         
            int from = lv * T, to = Math.min(F, from + T);

            // ---- 图4/图5：整层下垫 K ----
            for (int x = 0; x <= W; x++)
                for (int z = 0; z <= ZC; z++) cmds.add(sb(x, Y, z, K));

            
            
            // 放朝北/朝南的中继器补能；X>=1 的音轨区一列粉都不加，绝不穿轨。
            String j = rev ? WIRE_J_E : WIRE_J_W;
            for (int z = 0; z <= ZC; z++) {
                boolean lane = (z < ZC && (z & 1) == 0);
                if (isFeed(z, zMid, first, span)) {
                    // 用户规格：R15 ... R1 -> L / I 中继器 -> 重置 R15
                    String fz = (z < zMid) ? FACE_LEFT : FACE_RIGHT;
                    cmds.add(sb(xIn, Y + 1, z,
                        "minecraft:repeater[facing=" + fz + ",delay=1]"));
                } else {
                    cmds.add(sb(xIn, Y + 1, z, lane ? j : WIRE_Z));
                }
            }
            if (lv == 0) {
                
                cmds.add(sb(xIn, Y + 1, zMid,
                    "minecraft:stone_button[face=floor,facing=east]"));
            }

            
            // 上一层玻璃阶梯末级 R 落在本层 (xIn, Y+1, zMid)，但本层下垫/母线循环会刷回 K/R。
            
            if (lv > 0) {
                int sIn = (xIn == 0) ? -1 : 1;
                for (int zd = zMid - 1; zd <= zMid + 1; zd++) {
                    if (zd < 0 || zd > ZC) continue;
                    boolean mid = (zd == zMid);
                    cmds.add(sb(xIn,       Y,     zd, mid ? G : K));
                    cmds.add(sb(xIn + sIn, Y,     zd, mid ? G : A));
                    cmds.add(sb(xIn,       Y + 1, zd, mid ? WIRE_R_BUS : WIRE_Z));
                    cmds.add(sb(xIn + sIn, Y + 1, zd, A));
                }
            }

            // ---- 各轨：RRNPNPNPNPNP（图1/3 + 图2） ----
            
            int kMax = 0;
            for (int r = 0; r < L; r++) {
                int z = 2 * r, k = 0;
                for (int zz = Math.min(z, zMid) + 1; zz < Math.max(z, zMid); zz++)
                    if (isFeed(zz, zMid, first, span)) k++;
                kMax = Math.max(kMax, k);
            }
            for (int r = 0; r < L; r++) {
                int z = 2 * r;
                
                // 用户规格：主线中继器【之前】的轨要多达一个 tick 抵消 L/I 的 delay。
                int kRep = 0;
                for (int zz = Math.min(z, zMid) + 1; zz < Math.max(z, zMid); zz++)
                    if (isFeed(zz, zMid, first, span)) kRep++;
                double phaseOffset = (lv == 0) ? (kMax - kRep) : Math.max(-1, Math.min(0, -(kRep + bridgeComp)));
                double actualRt = 0;
                int zeroRun = 0;
                int maxWireRun = Math.max(4, Integer.getInteger("dj.maxWireRun", 12));
                cmds.add(sb(xFirst, Y + 1, z, WIRE_X));       
                for (int k = 0; k < T; k++) {
                    int g = from + k;
                    if (g >= F) break;
                    int nx = rev ? (W - 2 - 2 * k) : (2 + 2 * k);
                    int px = rev ? (W - 3 - 2 * k) : (3 + 2 * k);
                    TreeMap<Integer, N> m = grid.get(frames[g]);
                    N n = (m == null) ? null : m.get(laneIds[r]);
                    if (n != null) emitNote(cmds, n, nx, Y, z, customs, vc);
                    else {                                   
                        cmds.add(sb(nx, Y, z, K));
                        cmds.add(sb(nx, Y + 1, z, K));
                    }
                    // DJ_RTFIX: 累计误差扩散; d=0 用红石粉直通(无延迟), 快歌不再被 1 档下限拖慢.
                    double targetNext = (frames[g] - frames[from]) * rtPerTickGlobal + phaseOffset;
                    if (g + 1 < F) targetNext += (frames[g + 1] - frames[g]) * rtPerTickGlobal;
                    else targetNext += rtPerTickGlobal;
                    int d = (int) Math.max((lv > 0) ? 1 : 0, Math.min(4, Math.round(targetNext - actualRt)));
                    if (d == 0) {
                        zeroRun++;
                        if (zeroRun >= maxWireRun) { d = 1; zeroRun = 0; }
                    } else zeroRun = 0;
                    actualRt += d;
                    if (k < T - 1) cmds.add(sb(px, Y + 1, z, d == 0 ? WIRE_X
                        : "minecraft:repeater[facing=" + face + ",delay=" + d + "]"));
                        else cmds.add(sb(px, Y + 1, z, (z == zMid - 1 || z == zMid || z == zMid + 1) ? "minecraft:repeater[facing=" + face + ",delay=1]" : K));
                }
            }

            
            
            // 不写任何红石粉，PR/ARU/PR 接口与玻璃阶梯一律不动。
            if (centerTp != 0) {
                // DJ_RTFIX: 1/4 与 3/4 处各补一个跟随传送符, 中心 1/2 保留, TreeSet 去重.
                TreeSet<Integer> tpx = new TreeSet<>();
                tpx.add(centerX(W));
                if (centerTp >= 2) {
                    tpx.add(fractionX(W, 1, 4));
                    tpx.add(fractionX(W, 3, 4));
                }
                for (int x : tpx) {
                    cmds.add(sb(x, Y, zMid, K));
                    cmds.add(sb(x, Y + 1, zMid, "minecraft:command_block[facing=up]"));
                    cmds.add("data merge block ~" + x + " ~" + (Y + 1) + " ~" + zMid
                        + " {Command:\"tp @a[distance=..100] ~ ~ ~\",auto:0b}");
                }
            }

            
            // 否则下一层的整层下垫/母线循环会把上一层阶梯刷回 K/R。
        }

        
        emitRisers(cmds, levels, W, ZC, zMid);
        // 接口全部层最终绝对覆盖：第二列三行恒为 power=0 的 R -> PR / ARU / PR
        emitJoints(cmds, levels, W, ZC, zMid);
        
        emitCenterTp(cmds, levels, W, zMid, centerTp);

        String info = "DJ_V6_PULSE_TP  notes=" + M + "  frames=" + F + "  lanes=" + L
            + "  slice=" + T + "  levels=" + levels
            + "  dX=" + (W + 2) + " dY=" + (4 * levels) + " dZ=" + (ZC + 1)
            + "  tempo=" + tempo + "  units=" + units
            + "  trigger=stone_button(middle of lv0 bus)";
        return new Result(String.join("\n", cmds) + "\n", info);
    }

    
    private static void emitRisers(List<String> out, int levels, int W, int ZC, int zMid) {
        for (int lv = 0; lv + 1 < levels; lv++) {
            int Y = 4 * lv;
            boolean rev = (lv % 2 == 1);
            int xOut = rev ? 0 : W;
            int sOut = (xOut == 0) ? -1 : 1;
            int x0 = xOut;
            int x1 = xOut + sOut;
            int x2 = xOut + 2 * sOut;

            
            for (int zd = zMid - 1; zd <= zMid + 1; zd++) {
                if (zd < 0 || zd > ZC) continue;
                boolean mid = (zd == zMid);
                out.add(sb(x1, Y,     zd, mid ? G : A));   
                out.add(sb(x2, Y,     zd, A));
                out.add(sb(x1, Y + 5, zd, A));
                out.add(sb(x2, Y + 5, zd, A));
                if (!mid) {
                    out.add(sb(x0, Y,     zd, K));          
                        /* DJ_JOINT_FIX: 保留下一层接口中继器 */
                    
                    
                    // 俯视变成 PR / ARU / PR（emitJoints 最后统一覆盖为接口专用 R）。
                    out.add(sb(x0, Y + 1, zd, WIRE_X));
                }
            }

            // 侧视 RA / GR / RG / GR / RG：全部是 R（power=0），不写 D，不留 K 硌脑袋。
            out.add(sb(x0, Y,     zMid, G));
            out.add(sb(x0, Y + 1, zMid, WIRE_R_BUS));
            out.add(sb(x1, Y + 1, zMid, G));
            out.add(sb(x0, Y + 2, zMid, G));
            out.add(sb(x1, Y + 2, zMid, WIRE_UP_R));
            out.add(sb(x0, Y + 3, zMid, WIRE_UP_R));
            out.add(sb(x1, Y + 3, zMid, G));
            out.add(sb(x0, Y + 4, zMid, G));
            out.add(sb(x1, Y + 4, zMid, WIRE_UP_R));
            out.add(sb(x0, Y + 5, zMid, WIRE_R_BUS));
            out.add(sb(x1, Y + 5, zMid, A));

            
            
            for (int y = Y; y <= Y + 5; y++) {
                if (zMid - 1 >= 0)     out.add(sb(x1, y, zMid - 1, A));
                if (zMid + 1 <= ZC)    out.add(sb(x1, y, zMid + 1, A));
                out.add(sb(x2, y, zMid, A));
            }
        }
    }

    
    private static void emitNote(List<String> out, N n, int X, int Y, int Z,
                                 List<Object> customs, int vc) {
        int inst = n.instr & 0xFF;
        Object ci = null; boolean custom = false;
        if (inst >= vc) {
            int idx = inst - vc;
            if (idx >= 0 && idx < customs.size()) { ci = customs.get(idx); custom = true; }
        }
        String file = custom ? str(ci, "file") : "";
        if (file != null) file = file.trim();

        if (custom && file != null && !file.isEmpty()) {
            int bp = intOf(ci, "pitch", 45);
            int press = intOf(ci, "press", 0);
            double p = djPitch(n.noteId, bp, press);
            out.add(sb(X, Y - 1, Z, G));                    
            out.add(sb(X, Y, Z, K));
            out.add(sb(X, Y + 1, Z, "minecraft:command_block[facing=north]"));
            String cmd = "playsound " + file + " master @a ~ ~ ~ 1 " + p + " 1";
            out.add("data merge block ~" + X + " ~" + (Y + 1) + " ~" + Z
                + " {Command:\"" + esc(cmd) + "\",auto:0b}");
            return;
        }
        int note = n.noteId;
        while (note < 0) note += 12;
        while (note > 24) note -= 12;
        String block = inst < INST_BLOCK.length ? INST_BLOCK[inst] : INST_BLOCK[0];
        boolean falling = block.endsWith("sand") || block.endsWith("glass")
                       || block.endsWith("gravel") || block.endsWith("concrete_powder");
        if (falling) out.add(sb(X, Y - 1, Z, G));           
        out.add(sb(X, Y, Z, block));
        out.add(sb(X, Y + 1, Z, "minecraft:note_block[note=" + note + "]"));
    }

    
    private static double djPitch(int noteId, int bp, int press) {
        if (press == 1) return 1.0;
        int base = Integer.getInteger("dj.pitchBase", 12);
        double p = Math.pow(2.0, (noteId - base) / 12.0);
        p = Math.max(0.0, Math.min(2.0, p));
        return Math.round(p * 1000.0) / 1000.0;
    }

    
    
    private static int centerX(int W) {
        int x = (W / 2) & ~1;                       
        return Math.max(2, Math.min(W - 2, x));
    }

    
    /** 沿 X 的 num/den 处: 与 centerX 同款对齐偶数列, 夹在 [2, W-2], 避开 xIn/xOut 母线列. */
    private static int fractionX(int W, int num, int den) {
        int x = (int) Math.round(W * (double) num / den);
        x &= ~1;
        return Math.max(2, Math.min(W - 2, x));
    }

    private static void emitCenterTp(List<String> out, int levels, int W, int zMid, int mode) {
        if (mode == 0) return;
        int xC = centerX(W);
        
        int dx = xC - 1;
        out.add(sb(1, 0, zMid, "minecraft:command_block"));
        out.add("data merge block ~1 ~0 ~" + zMid
            + " {Command:\"tp @a[distance=..100] ~" + dx + " ~1 ~\",auto:0b}");
    }

    private static void emitJoints(List<String> out, int levels, int W, int ZC, int zMid) {
        for (int lv = 0; lv < levels; lv++) {
            int Y = 4 * lv;
            boolean rev = (lv % 2 == 1);
            int xIn  = rev ? W : 0;
            int xOut = rev ? 0 : W;
            for (int zd = zMid - 1; zd <= zMid + 1; zd++) {
                if (zd < 0 || zd > ZC) continue;
                out.add(sb(xOut, Y + 1, zd, WIRE_R_BUS));
            }
            if (lv > 0) {
                for (int zd = zMid - 1; zd <= zMid + 1; zd++) {
                    if (zd < 0 || zd > ZC) continue;
                    if (zd == zMid) out.add(sb(xIn, Y + 1, zd, WIRE_R_BUS));
                }
            }
        }
    }

    
    private static boolean isFeed(int z, int zMid, int first, int span) {
        if ((z & 1) == 0 || z == zMid) return false;
        int d = Math.abs(z - zMid);
        return d >= first && ((d - first) % span == 0);
    }

    private static String sb(int x, int y, int z, String block) {
        return "setblock ~" + x + " ~" + y + " ~" + z + " " + block + " replace";
    }
    private static String esc(String s) {
        return s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n");
    }
    private static String safeName(String s) {
        if (s == null || s.trim().isEmpty()) return "exported_song";
        StringBuilder b = new StringBuilder();
        for (char ch : s.replaceAll("(?i)\\.nbs$", "").toCharArray()) {
            if (Character.isLetterOrDigit(ch) || ch == '_' || ch == '-' || ch == '.') b.append(ch);
            else b.append('_');
        }
        return b.length() == 0 ? "exported_song" : b.toString();
    }
    private static Object val(Object o, String name) {
        if (o == null) return null;
        try { java.lang.reflect.Field f = o.getClass().getDeclaredField(name);
              f.setAccessible(true); return f.get(o); } catch (Throwable ignored) { return null; }
    }
    private static String str(Object o, String name) { Object v = val(o, name); return v == null ? null : v.toString(); }
    private static int intOf(Object o, String name, int def) {
        Object v = val(o, name); return v instanceof Number ? ((Number) v).intValue() : def;
    }
    @SuppressWarnings("unchecked")
    private static List<Object> customs(Song song) {
        Object v = val(song, "customInstruments");
        return v instanceof List ? (List<Object>) v : Collections.emptyList();
    }
    private static int vanillaCount(Song song) {
        int v = intOf(song, "vanillaInstrumentCount", 0) & 0xFF;
        return v > 0 ? v : 20;
    }
    private static final class N {
        final int tick, layer, instr, noteId;
        N(int t, int l, int i, int n) { tick = t; layer = l; instr = i; noteId = n; }
    }
    public static final class Result {
        public final String commands, info;
        Result(String c, String i) { commands = c; info = i; }
    }

    
    public static void placeInWorld(String commands) {
        final java.util.List<String> lines = new java.util.ArrayList<>();
        for (String s : commands.split("\\R")) {
            String t = s.trim();
            if (t.isEmpty() || t.startsWith("#")) continue;
            lines.add(t);
        }
        if (lines.isEmpty()) return;
        try {
            Object mc = Class.forName("net.minecraft.client.Minecraft").getMethod("getInstance").invoke(null);
            if (mc == null) { System.out.println("[DJ_REDSTONE] no Minecraft instance"); return; }
            Object player = djField(mc, "player");
            Object conn = (player == null) ? null : djField(player, "connection");
            if (conn == null) conn = djMethod0(mc, "getConnection");
            if (conn == null) { System.out.println("[DJ_REDSTONE] no connection"); return; }
            java.lang.reflect.Method send = null; boolean slash = false;
            for (java.lang.reflect.Method m : conn.getClass().getMethods()) {
                if (m.getParameterCount() == 1 && m.getParameterTypes()[0] == String.class
                        && m.getName().toLowerCase().contains("sendcommand")) { send = m; break; }
            }
            if (send == null) for (java.lang.reflect.Method m : conn.getClass().getMethods()) {
                if (m.getParameterCount() == 1 && m.getParameterTypes()[0] == String.class
                        && m.getName().toLowerCase().contains("chat")) { send = m; slash = true; break; }
            }
            if (send == null && player != null) for (java.lang.reflect.Method m : player.getClass().getMethods()) {
                if (m.getParameterCount() == 1 && m.getParameterTypes()[0] == String.class
                        && m.getName().toLowerCase().contains("chat")) { send = m; slash = true; break; }
            }
            if (send == null) { System.out.println("[DJ_REDSTONE] no command sender"); return; }
            java.lang.reflect.Method exec = null;
            for (java.lang.reflect.Method m : mc.getClass().getMethods()) {
                if (m.getName().equals("execute") && m.getParameterCount() == 1
                        && m.getParameterTypes()[0] == Runnable.class) { exec = m; break; }
            }
            int[] pos = djPos(player);
            if (pos != null) {
                final int PX = pos[0] + 3, PY = pos[1], PZ = pos[2];
                java.util.List<String> abs = new java.util.ArrayList<>(lines.size());
                int minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE;
                int minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE, maxZ = Integer.MIN_VALUE;
                java.util.regex.Pattern pt = java.util.regex.Pattern.compile("~(-?\\d+)?");
                java.util.regex.Pattern cc = java.util.regex.Pattern.compile(
                    "^(?:setblock|data merge block)\\s+(-?\\d+)\\s+(-?\\d+)\\s+(-?\\d+)");
                for (String raw : lines) {
                    java.util.regex.Matcher mt = pt.matcher(raw);
                    StringBuffer s2 = new StringBuffer(); int k = 0;
                    while (mt.find() && k < 3) {
                        String num = mt.group(1);
                        int v = (num == null || num.isEmpty()) ? 0 : Integer.parseInt(num);
                        int a = (k == 0) ? PX + v : (k == 1) ? PY + v : PZ + v;
                        mt.appendReplacement(s2, java.util.regex.Matcher.quoteReplacement(String.valueOf(a)));
                        k++;
                    }
                    mt.appendTail(s2);
                    String out = s2.toString(); abs.add(out);
                    java.util.regex.Matcher cm = cc.matcher(out);
                    if (cm.find()) {
                        int X = Integer.parseInt(cm.group(1)), Y = Integer.parseInt(cm.group(2)), Z = Integer.parseInt(cm.group(3));
                        minX = Math.min(minX, X); maxX = Math.max(maxX, X);
                        minY = Math.min(minY, Y);
                        minZ = Math.min(minZ, Z); maxZ = Math.max(maxZ, Z);
                    }
                }
                lines.clear(); lines.addAll(abs);
                if (minX != Integer.MAX_VALUE) {
                    lines.add(0, "fill " + (minX - 1) + " " + (minY - 1) + " " + (minZ - 1)
                        + " " + (maxX + 1) + " " + (minY - 1) + " " + (maxZ + 1)
                        + " minecraft:stone replace");
                }
            } else System.out.println("[DJ_REDSTONE] no player pos; 保持相对坐标");

            final java.lang.reflect.Method fSend = send, fExec = exec;
            final Object fMc = mc, fConn = conn, fPlayer = player;
            final boolean fSlash = slash;
            Thread th = new Thread(() -> {
                int from = 0;
                while (from < lines.size()) {
                    final int a = from, b = Math.min(lines.size(), from + 200);
                    from = b;
                    Runnable batch = () -> {
                        for (int i = a; i < b; i++) {
                            String cmd = fSlash ? "/" + lines.get(i) : lines.get(i);
                            try { fSend.invoke(fSlash ? fPlayer : fConn, cmd); }
                            catch (Throwable t) { try { fSend.invoke(fConn, cmd); } catch (Throwable ignored) {} }
                        }
                    };
                    if (fExec != null) { try { fExec.invoke(fMc, batch); } catch (Throwable e) { batch.run(); } }
                    else batch.run();
                    try { Thread.sleep(40); } catch (InterruptedException e) { break; }
                }
                System.out.println("[DJ_REDSTONE] placed " + lines.size() + " commands (DJ_V6_PULSE_TP)");
            }, "DJ-Redstone-Place");
            th.setDaemon(true); th.start();
        } catch (Throwable t) {
            System.out.println("[DJ_REDSTONE] place skipped: " + t);
        }
    }
    private static int[] djPos(Object player) {
        if (player == null) return null;
        try {
            return new int[]{
                (Integer) player.getClass().getMethod("getBlockX").invoke(player),
                (Integer) player.getClass().getMethod("getBlockY").invoke(player),
                (Integer) player.getClass().getMethod("getBlockZ").invoke(player)};
        } catch (Throwable ignored) {}
        for (String mn : new String[]{"blockPosition", "getOnPos"}) {
            try {
                Object p = player.getClass().getMethod(mn).invoke(player);
                return new int[]{
                    (Integer) p.getClass().getMethod("getX").invoke(p),
                    (Integer) p.getClass().getMethod("getY").invoke(p),
                    (Integer) p.getClass().getMethod("getZ").invoke(p)};
            } catch (Throwable ignored) {}
        }
        return null;
    }
    private static Object djField(Object o, String name) {
        for (Class<?> c = o.getClass(); c != null; c = c.getSuperclass()) {
            try { java.lang.reflect.Field f = c.getDeclaredField(name); f.setAccessible(true); return f.get(o); }
            catch (Throwable ignored) {}
        }
        return null;
    }
    private static Object djMethod0(Object o, String name) {
        try { return o.getClass().getMethod(name).invoke(o); } catch (Throwable ignored) { return null; }
    }
}
