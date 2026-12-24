package semmiedev.disc_jockey.gui;


import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.network.chat.Component;
import semmiedev.disc_jockey.Main;
import semmiedev.disc_jockey.Song;

public class SongTimeSliderWidget extends AbstractSliderButton {

    public SongTimeSliderWidget(int x, int y, int width, int height) {
        super(x, y, width, height, Component.empty(), 0);
    }

    private static String padZeroes(int number, int length) {
        StringBuilder builder = new StringBuilder("" + number);
        while (builder.length() < length) {
            builder.insert(0, '0');
        }
        return builder.toString();
    }

    private static String formatTimestamp(int seconds) {
        return padZeroes(seconds / 60, 2) + ":" + padZeroes(seconds % 60, 2);
    }

    
    
    private static boolean previewActive() {
        try {
            Song s = Main.PREVIEWER.getInstance().getSong();
            return s != null && s.notes != null && s.notes.length > 0
                    && (Main.PREVIEWER.running || Main.PREVIEWER.paused);
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static Song activeSong() {
        try {
            Song djG = semmiedev.disc_jockey.gui.screen.DiscJockeyScreen.djGlobalLrcSong();
            if (djG != null) return djG;
        } catch (Throwable ignored) {}
        try {
            if (previewActive()) return Main.PREVIEWER.getInstance().getSong();
        } catch (Throwable ignored) {}
        return Main.SONG_PLAYER.song;
    }

    private static double elapsedSeconds() {
        try {
            long djM = semmiedev.disc_jockey.gui.screen.DiscJockeyScreen.djGlobalLrcMillis();
            if (djM >= 0L) return djM / 1000.0D;
        } catch (Throwable ignored) {}
        try {
            if (previewActive()) {
                Song s = Main.PREVIEWER.getInstance().getSong();
                if (s != null) return s.ticksToMilliseconds(Main.PREVIEWER.getInstance().getTick()) / 1000.0D;
            }
        } catch (Throwable ignored) {}
        return Main.SONG_PLAYER.getSongElapsedSeconds();
    }

    @Override
    protected void updateMessage() {
        Song song = activeSong();
        if (song == null) {
            setMessage(Component.empty());
            return;
        }
        String prefix = (semmiedev.disc_jockey.gui.screen.DiscJockeyScreen.djGlobalLrcSong() != null) ? "§6● " : (previewActive() ? "\u266a " : "");
        
        String djSongName = (song.displayName != null && !song.displayName.isEmpty())
                ? song.displayName : song.fileName;
        if (djSongName != null && !djSongName.isEmpty()) prefix = prefix + djSongName + "  ";
        setMessage(Component.literal(prefix
                + formatTimestamp((int) elapsedSeconds()) + " / "
                + formatTimestamp((int) song.getLengthInSeconds())));
    }

    // DJ_SEEK_DEBOUNCE: 拖动期间只记目标, 松手稳定后提交一次 seek
    private long djLastUserMs = -1L;
    private double djPendingValue = -1D;
    private boolean djUserDragging() {
        long djNow = System.currentTimeMillis();
        if (djLastUserMs >= 0L && (djNow - djLastUserMs) < 220L) return true;
        if (djPendingValue >= 0D) {
            double djV = djPendingValue;
            djPendingValue = -1D; djLastUserMs = djNow;
            try {
                Song djG = semmiedev.disc_jockey.gui.screen.DiscJockeyScreen.djGlobalLrcSong();
                if (djG != null)
                    semmiedev.disc_jockey.gui.screen.DiscJockeyScreen.djGlobalSeekMillis(
                            (long) (djV * djG.getLengthInSeconds() * 1000.0D));
            } catch (Throwable ignored) {}
            return true;
        }
        return false;
    }

    @Override
    protected void applyValue() {
        try {
            Song djGs = semmiedev.disc_jockey.gui.screen.DiscJockeyScreen.djGlobalLrcSong();
            if (djGs != null) {
                djPendingValue = value; djLastUserMs = System.currentTimeMillis();
                return;
            }
        } catch (Throwable ignored) {}
        if (previewActive()) {
            Song s = Main.PREVIEWER.getInstance().getSong();
            double total = s.getLengthInSeconds();
            Main.PREVIEWER.seekToSeconds(value * total);
            return;
        }
        if (Main.SONG_PLAYER.song == null) return;
        double total = Main.SONG_PLAYER.song.getLengthInSeconds();
        Main.SONG_PLAYER.setSongElapsedSeconds(value * total);
    }

    public void update() {
        Song song = activeSong();
        if (song == null) return;
        double elapsed = elapsedSeconds();
        double total = song.getLengthInSeconds();
        if (total <= 0) total = 1;
        double v = elapsed / total;
        if (v < 0) v = 0;
        if (v > 1) v = 1;
        // DJ_HOLD_VALUE: 父类拖动只改 value、松手才调 applyValue; 偏离真实进度即视为拖动中
        if (Math.abs(value - v) > 0.002D) {
            if (djPendingValue < 0D) djLastUserMs = System.currentTimeMillis();
            djPendingValue = value;
            djUserDragging(); // 到 220ms 自然提交一次; t0 已重设, 不降速
            updateMessage();
            return;
        }
        if (djUserDragging()) { updateMessage(); return; }
        value = v;
        updateMessage();
    }

    @Override
    public void updateWidgetNarration(NarrationElementOutput output) {
        Song song = activeSong();
        if (song != null) {
            int cur = (int) elapsedSeconds();
            int len = (int) song.getLengthInSeconds();
            output.add(NarratedElementType.TITLE,
                    Component.translatable(previewActive() ? "disc_jockey.lit.3cafbc25a8" : "disc_jockey.lit.64cdac5839"));
            output.add(NarratedElementType.HINT,
                    Component.literal(formatTimestamp(cur) + " / " + formatTimestamp(len)));
        } else {
            output.add(NarratedElementType.TITLE,
                    Component.translatable("disc_jockey.lit.f2e0676bc9"));
        }
    }
}
