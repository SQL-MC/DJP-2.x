package semmiedev.disc_jockey;

import net.minecraft.client.Minecraft;


public class PacketThrottle {

    
    private static final int MAX_PACKETS_PER_TICK = 1000;

    
    private static final long WINDOW_NANOS = 50L * 1_000_000L;

    private static int packetsThisWindow = 0;
    private static long windowStartNanos = System.nanoTime();
    private static long lastGameTime = Long.MIN_VALUE;

    private static long lastSendTime = 0;

    
    private static final long MIN_INTERVAL_MS = 0;

    
    public static boolean canSend() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return false;

        long now = System.nanoTime();

        
        long gt = Long.MIN_VALUE;
        try {
            gt = mc.level.getGameTime();
        } catch (Throwable ignored) {
            
        }
        boolean gameTimeAdvanced = (gt != Long.MIN_VALUE && gt != lastGameTime);

        
        boolean windowElapsed = (now - windowStartNanos) >= WINDOW_NANOS;

        if (gameTimeAdvanced || windowElapsed) {
            lastGameTime = gt;
            windowStartNanos = now;
            packetsThisWindow = 0;
        }

        if (packetsThisWindow >= MAX_PACKETS_PER_TICK) {
            return false;
        }

        packetsThisWindow++;
        lastSendTime = System.currentTimeMillis();
        return true;
    }

    
    public static boolean canSendInterval() {
        if (MIN_INTERVAL_MS <= 0L) return true;
        long now = System.currentTimeMillis();
        if (now - lastSendTime < MIN_INTERVAL_MS) return false;
        lastSendTime = now;
        return true;
    }
}
