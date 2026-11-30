package semmiedev.disc_jockey;


public class RateLimiter {

    
    private double tokens;
    
    private double cosmeticTokens;
    
    private long lastRefillNanos;

    
    private long last100MsSpanAt;
    private int last100MsSpanEstimatedPackets;
    private long reducePacketsUntil;
    private long stopPacketsUntil;
    private long lastLookSentAt;
    private long lastSwingSentAt;

    public RateLimiter() {
        reset();
    }

    public void reset() {
        this.tokens = 0.0;
        this.cosmeticTokens = 0.0;
        this.lastRefillNanos = System.nanoTime();
        this.last100MsSpanAt = -1L;
        this.last100MsSpanEstimatedPackets = 0;
        this.reducePacketsUntil = -1L;
        this.stopPacketsUntil = -1L;
        this.lastLookSentAt = -1L;
        this.lastSwingSentAt = -1L;
    }

    

    public int getMaxCosmeticPacketsPer100ms() {
        try {
            return Main.config.playbackPacketRatelimit.getReducePacketsPer100Millis();
        } catch (Throwable t) {
            return 0;   
        }
    }

    public int getMaxPacketsPer100ms() {
        try {
            return Main.config.playbackPacketRatelimit.getMaxPacketsPer100Millis();
        } catch (Throwable t) {
            return 0;   
        }
    }

    

    
    private void refill() {
        long now = System.nanoTime();
        long last = this.lastRefillNanos;
        if (last <= 0L) {
            this.lastRefillNanos = now;
            return;
        }
        double dtMs = (now - last) / 1_000_000.0;
        this.lastRefillNanos = now;
        if (dtMs <= 0.0) return;
        if (dtMs > 500.0) dtMs = 500.0;   // 卡顿/切后台：最多补 500ms 的量

        int maxPer100 = getMaxPacketsPer100ms();
        if (maxPer100 <= 0) {
            this.tokens = 1.0;            
        } else {
            double rate = maxPer100 / 100.0;          // 令牌 / 毫秒
            double cap = maxPer100;                   
            this.tokens = Math.min(cap, this.tokens + rate * dtMs);
        }

        int cosPer100 = getMaxCosmeticPacketsPer100ms();
        if (cosPer100 <= 0) {
            this.cosmeticTokens = 1.0;
        } else {
            double rate = cosPer100 / 100.0;
            double cap = cosPer100;
            this.cosmeticTokens = Math.min(cap, this.cosmeticTokens + rate * dtMs);
        }
    }

    

    
    public void tick() {
        refill();
        long now = Util.now();
        if (this.last100MsSpanAt == -1L || now - this.last100MsSpanAt >= 100L) {
            this.last100MsSpanAt = now;
            this.last100MsSpanEstimatedPackets = 0;
        }
    }

    

    
    public void onPacketSent() {
        refill();
        if (this.tokens >= 1.0) this.tokens -= 1.0;
        this.last100MsSpanEstimatedPackets++;
        checkLimits();
    }

    public void onLookPacketSent() {
        this.lastLookSentAt = Util.now();
        refill();
        if (this.cosmeticTokens >= 1.0) this.cosmeticTokens -= 1.0;
        onPacketSent();
    }

    public void onSwingPacketSent() {
        this.lastSwingSentAt = Util.now();
        refill();
        if (this.cosmeticTokens >= 1.0) this.cosmeticTokens -= 1.0;
        onPacketSent();
    }

    
    public void checkLimits() {
        int cos = getMaxCosmeticPacketsPer100ms();
        int max = getMaxPacketsPer100ms();
        long now = Util.now();
        if (cos > 0 && this.last100MsSpanEstimatedPackets >= cos) {
            
            this.reducePacketsUntil = Math.max(this.reducePacketsUntil, now + 30L);
        }
        if (max > 0 && this.last100MsSpanEstimatedPackets >= max) {
            
            this.stopPacketsUntil = Math.max(this.stopPacketsUntil, now + 50L);
            this.reducePacketsUntil = Math.max(this.reducePacketsUntil, now + 50L);
        }
    }

    

    public boolean canSendCosmeticPacket() {
        refill();
        if (this.reducePacketsUntil > 0L && Util.now() < this.reducePacketsUntil) return false;
        return this.cosmeticTokens >= 1.0;
    }

    public boolean canSendAnyPacket() {
        refill();
        if (this.stopPacketsUntil > 0L && Util.now() < this.stopPacketsUntil) return false;
        return this.tokens >= 1.0;
    }

    public boolean canSendLookPacket() {
        refill();
        return ((this.lastLookSentAt == -1L || Util.now() - this.lastLookSentAt >= 50L)
                && canSendCosmeticPacket());
    }

    public boolean canSendSwingPacket() {
        refill();
        return ((this.lastSwingSentAt == -1L || Util.now() - this.lastSwingSentAt >= 50L)
                && canSendCosmeticPacket());
    }
}
