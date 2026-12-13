package semmiedev.disc_jockey;

import com.mojang.logging.LogUtils;
import org.slf4j.Logger;

import javax.sound.midi.*;
import java.io.File;
import java.io.IOException;
import java.util.*;


public final class MidiToNbsImporter {

    private static final Logger LOGGER = LogUtils.getLogger();

    
    private static final int NBS_TICKS_PER_SECOND = 10;

    
    private static final int MAX_EVENTS = 500_000;

    
    private static final int SIGNED_MIN = -33;
    private static final int SIGNED_MAX = 54;

    
    private static final int VANILLA_INSTRUMENT_COUNT = 16;

    
    private static void log(String s) {
        LOGGER.info(s);
    }

    private MidiToNbsImporter() {}

    
    
    

    public static Song importMidi(File file) {
        if (file == null || !file.isFile()) {
            log("[MidiToNbsImporter] 文件无效: " + file);
            return null;
        }

        Sequence sequence;
        try {
            sequence = MidiSystem.getSequence(file);
        } catch (InvalidMidiDataException | IOException e) {
            log("[MidiToNbsImporter] 解析失败: " + e);
            return null;
        }

        
        if (sequence == null) {
            log("[MidiToNbsImporter] Sequence 为 null");
            return null;
        }

        float divisionType = sequence.getDivisionType();
        if (divisionType != Sequence.PPQ) {
            log("[MidiToNbsImporter] 不支持的 divisionType=" + divisionType + "，按 PPQ 继续尝试");
        }
        int division = sequence.getResolution();
        if (division <= 0) {
            log("[MidiToNbsImporter] 非法 division=" + division + "，回退 96");
            division = 96;
        }

        
        Track[] tracks = sequence.getTracks();
        if (tracks == null || tracks.length == 0) {
            log("[MidiToNbsImporter] 无轨道");
            return null;
        }

        List<Track> usable = new ArrayList<>();
        for (Track t : tracks) {
            if (t == null) continue;
            for (int i = 0; i < t.size(); i++) {
                MidiEvent me = t.get(i);
                if (me != null && me.getMessage() instanceof ShortMessage sm
                        && sm.getCommand() == ShortMessage.NOTE_ON && sm.getData2() > 0) {
                    usable.add(t);
                    break;
                }
            }
        }
        if (usable.isEmpty()) {
            log("[MidiToNbsImporter] 未找到任何音符");
            return null;
        }

        // 取 tempo（默认 120 BPM = 500000 us/quarter）
        int microsecondsPerQuarter = 500_000;
        for (Track t : tracks) {
            if (t == null) continue;
            boolean found = false;
            for (int i = 0; i < t.size(); i++) {
                MidiEvent me = t.get(i);
                if (me == null || !(me.getMessage() instanceof MetaMessage mm)) continue;
                if (mm.getType() == 0x51) { 
                    byte[] d = mm.getData();
                    if (d != null && d.length >= 3) {
                        int v = ((d[0] & 0xFF) << 16) | ((d[1] & 0xFF) << 8) | (d[2] & 0xFF);
                        if (v > 0) {
                            microsecondsPerQuarter = v;
                            found = true;
                            break;
                        }
                    }
                }
            }
            if (found) break;
        }

        double quartersPerSecond = 1_000_000.0 / microsecondsPerQuarter;
        double ticksPerSecond = quartersPerSecond * division;   // MIDI tick / 秒
        if (ticksPerSecond <= 0) ticksPerSecond = NBS_TICKS_PER_SECOND;

        // 统一基准：先把 MIDI tick 按 10 tick/s 归一化为 NBS tick，
        
        double tickRatio = ticksPerSecond / NBS_TICKS_PER_SECOND;
        if (tickRatio <= 0) tickRatio = 1.0;
        int tempo = NBS_TICKS_PER_SECOND * 100;   

        log("[MidiToNbsImporter] division=" + division
                + ", usPerQuarter=" + microsecondsPerQuarter
                + ", midiTicksPerSecond=" + String.format("%.2f", ticksPerSecond)
                + ", tickRatio=" + String.format("%.4f", tickRatio)
                + ", tempo=" + tempo);

        
        List<RawEvent> raws = new ArrayList<>();

        for (int ti = 0; ti < usable.size(); ti++) {
            Track track = usable.get(ti);

            
            int channel = -1;
            int gmProgram = 0;
            boolean hasProgram = false;
            for (int i = 0; i < track.size(); i++) {
                MidiEvent me = track.get(i);
                if (me == null || !(me.getMessage() instanceof ShortMessage sm)) continue;
                if (sm.getCommand() == ShortMessage.PROGRAM_CHANGE) {
                    gmProgram = sm.getData1();
                    hasProgram = true;
                } else if (sm.getCommand() == ShortMessage.NOTE_ON && channel < 0) {
                    channel = sm.getChannel();
                }
            }
            final boolean isDrum = (channel == 9);
            final int trackInstrument = clampToVanilla(mapGmToNbs(gmProgram));
            if (!hasProgram && !isDrum) {
                log("[MidiToNbsImporter] ⚠ track " + ti
                        + " 无 PROGRAM_CHANGE，按 GM 默认 program 0（钢琴）处理");
            }

            for (int i = 0; i < track.size(); i++) {
                MidiEvent me = track.get(i);
                if (me == null || !(me.getMessage() instanceof ShortMessage sm)) continue;
                if (sm.getCommand() != ShortMessage.NOTE_ON) continue;
                if (sm.getData2() <= 0) continue;

                int note = sm.getData1();
                int nbsTick = (int) Math.round(me.getTick() / tickRatio);
                if (nbsTick < 0) nbsTick = 0;
                if (nbsTick > Short.MAX_VALUE) nbsTick = Short.MAX_VALUE;

                
                int inst = isDrum ? mapDrumNoteToNbs(note) : trackInstrument;

                raws.add(new RawEvent(nbsTick, ti, inst, note, sm.getData2()));

                if (raws.size() >= MAX_EVENTS) {
                    log("[MidiToNbsImporter] ⚠ 音符数超过上限 " + MAX_EVENTS + "，截断");
                    break;
                }
            }
            if (raws.size() >= MAX_EVENTS) break;
        }

        if (raws.isEmpty()) {
            log("[MidiToNbsImporter] 无有效音符");
            return null;
        }

        
        Map<Long, RawEvent> dedup = new LinkedHashMap<>();
        for (RawEvent r : raws) {
            long k = ((long) r.tick) * 1000L + r.note;
            RawEvent old = dedup.get(k);
            if (old == null || r.velocity > old.velocity) dedup.put(k, r);
        }
        List<RawEvent> events = new ArrayList<>(dedup.values());
        events.sort(Comparator.comparingInt(a -> a.tick));

        
        Map<Integer, Integer> hist = new TreeMap<>();
        for (RawEvent e : events) hist.merge(e.instrument, 1, Integer::sum);
        StringBuilder sb = new StringBuilder("[MidiToNbsImporter] 乐器分布:");
        for (Map.Entry<Integer, Integer> en : hist.entrySet()) {
            sb.append("\n  [").append(en.getKey()).append("] ").append(nameOf(en.getKey()))
              .append(" x").append(en.getValue());
        }
        log(sb.toString());

        
        if (events.isEmpty()) return null;

        long[] notes = new long[events.size()];
        int maxTick = 0;
        int maxLayer = 0;
        Map<Integer, Integer> lastLayerByTick = new HashMap<>();

        for (int idx = 0; idx < events.size(); idx++) {
            RawEvent e = events.get(idx);
            int tick = e.tick;
            int note = e.note;

            
            int nbsKey = note - 21;
            int signedNoteId = nbsKey - 33;
            if (signedNoteId < SIGNED_MIN) signedNoteId = SIGNED_MIN;
            if (signedNoteId > SIGNED_MAX) signedNoteId = SIGNED_MAX;

            int instrument = clampToVanilla(e.instrument);

            
            int layer = lastLayerByTick.getOrDefault(tick, -1) + 1;
            if (layer < 0) layer = 0;
            if (layer > 255) layer = 255;
            lastLayerByTick.put(tick, layer);

            long p = pack(tick, layer, instrument);
            p = Note.packNoteId(p, signedNoteId);
            notes[idx] = p;

            if (tick > maxTick) maxTick = tick;
            if (layer > maxLayer) maxLayer = layer;
        }

        
        Song song = new Song();
        song.notes = notes;
        song.foldedNotes = null;
        song.length = (short) Math.max(0, Math.min(Short.MAX_VALUE, maxTick + 1));
        song.height = (short) Math.max(1, Math.min(Short.MAX_VALUE, maxLayer + 1));
        song.tempo = (short) Math.max(1, Math.min(Short.MAX_VALUE, tempo));
        song.loopStartTick = 0;

        String baseName = file.getName();
        if (baseName.toLowerCase().endsWith(".mid")) {
            baseName = baseName.substring(0, baseName.length() - 4);
        } else if (baseName.toLowerCase().endsWith(".midi")) {
            baseName = baseName.substring(0, baseName.length() - 5);
        }
        song.fileName = baseName + ".nbs";
        song.displayName = baseName;
        song.name = baseName;
        song.searchableFileName = song.fileName.toLowerCase(Locale.ROOT);
        song.searchableName = baseName.toLowerCase(Locale.ROOT);
        song.author = "Disc Jockey Plus";
        song.originalAuthor = "";
        song.description = "";
        song.entry = null;

        
        song.formatVersion = 4;
        song.vanillaInstrumentCount = (byte) VANILLA_INSTRUMENT_COUNT;

        
        song.uniqueNotes.clear();
        Set<Long> seen = new LinkedHashSet<>();
        for (long p : song.notes) {
            int instrument = (int) ((p >>> 32) & 0xFFL);
            int noteId = Note.extractNoteId(p);
            long k = ((long) instrument << 8) | (noteId & 0xFF);
            if (seen.add(k)) {
                song.uniqueNotes.add(new Note(Note.INSTRUMENTS[instrument], (byte) noteId));
            }
        }

        
        double midiSeconds = sequence.getMicrosecondLength() / 1_000_000.0;
        double nbsSeconds = song.length * (100.0 / song.tempo);
        log("[MidiToNbsImporter] 时长自检: MIDI=" + String.format("%.2f", midiSeconds)
                + "s, NBS=" + String.format("%.2f", nbsSeconds) + "s");
        if (midiSeconds > 0.5 && (nbsSeconds < midiSeconds * 0.5 || nbsSeconds > midiSeconds * 2.0)) {
            log("[MidiToNbsImporter] ⚠ 时长偏差过大，请检查 tickRatio 换算");
        }

        log("[MidiToNbsImporter] ✓ 导入完成: " + song.fileName
                + " | 音符 " + notes.length
                + " | ticks=" + song.length
                + " | tempo=" + song.tempo);
        return song;
    }

    
    // 音高 / 乐器映射
    

    
    private static long pack(int tick, int layer, int instrument) {
        int inst = Math.max(0, Math.min(15, instrument));
        return ((long) tick & 0xFFFFL)
                | (((long) layer & 0xFFFFL) << 16)
                | (((long) inst & 0xFFL) << 32);
    }

    private static int clampToVanilla(int instrument) {
        return (instrument < 0 || instrument >= VANILLA_INSTRUMENT_COUNT) ? 0 : instrument;
    }

    
    private static int mapGmToNbs(int gmProgram) {
        if (gmProgram < 0 || gmProgram > 127) return 0;

        
        switch (gmProgram) {
            case 10: case 11:            return 8;   // 音乐盒 / 颤音琴 → CHIME
            case 12: case 13:            return 9;   // 马林巴 / 木琴   → XYLOPHONE
            case 14:                     return 7;   
            case 105:                    return 14;  
            case 114:                    return 10;  
            default: break;
        }

        int family = gmProgram / 8;      
        return switch (family) {
            case 0  -> 0;    
            case 1  -> 8;    
            case 2  -> 6;    
            case 3  -> 5;    
            case 4  -> 1;    
            case 5  -> 0;    
            case 6  -> 0;    // 合奏/人声       → HARP
            case 7  -> 6;    
            case 8  -> 6;    
            case 9  -> 6;    
            case 10 -> 13;   
            case 11 -> 8;    
            case 12 -> 8;    
            case 13 -> 5;    
            case 14 -> 10;   
            case 15 -> 2;    
            default -> 0;
        };
    }

    
    private static int mapDrumNoteToNbs(int note) {
        if (note == 35 || note == 36) return 2;                                   
        if (note == 38 || note == 40) return 3;                                   
        if (note == 42 || note == 44 || note == 46 || note == 54) return 4;       
        if (note == 49 || note == 51 || note == 53 || note == 55
                || note == 57 || note == 59) return 4;                            
        if (note >= 41 && note <= 50) return 2;                                   
        return 2;
    }

    
    private static String nameOf(int id) {
        String[] n = {"Harp", "Bass", "BDrum", "Snare", "Click", "Guitar", "Flute", "Bell",
                "Chime", "Xylo", "IronXyl", "CowBell", "Didger", "Bit", "Banjo", "Pling"};
        return (id >= 0 && id < n.length) ? n[id] : "?" + id;
    }

    
    
    

    private static final class RawEvent {
        final int tick;
        final int track;
        final int instrument;
        final int note;
        final int velocity;

        RawEvent(int tick, int track, int instrument, int note, int velocity) {
            this.tick = tick;
            this.track = track;
            this.instrument = instrument;
            this.note = note;
            this.velocity = velocity;
        }
    }
}