package semmiedev.disc_jockey.wax.core;

import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.loader.api.FabricLoader;

/** Wax 总开关: Config.enableWaxDiscs 为权威, properties 仅作 config 不可用时的兜底. */
public final class WaxToggle {
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("wax_discs.properties");
    private static volatile boolean enabled = true;
    private static boolean loaded;

    private WaxToggle() {}

    public static void load() {
        if (loaded) return;
        loaded = true;
        try {
            if (!Files.exists(FILE)) Files.writeString(FILE, "# Wax discs master switch (fallback)\nenable=true\n");
            for (String line : Files.readAllLines(FILE)) {
                String s = line.trim();
                if (s.startsWith("enable=")) enabled = !s.substring(7).trim().equalsIgnoreCase("false");
            }
        } catch (Exception ignored) { enabled = true; }
    }

    /** 运行时调用点(config 必然已加载): 每次以 Config 为准, 不再依赖启动时定型的字段. */
    public static boolean isEnabled() {
        Object cfg = resolveConfig();
        if (cfg != null) {
            try { return cfg.getClass().getField("enableWaxDiscs").getBoolean(cfg); }
            catch (Throwable ignored) {}
        }
        return enabled;
    }

    public static void setEnabled(boolean value) {
        enabled = value;
        try { Files.writeString(FILE, "# Wax discs master switch (fallback)\nenable=" + value + "\n"); }
        catch (Exception ignored) {}
        Object cfg = resolveConfig();
        if (cfg != null) {
            try { cfg.getClass().getField("enableWaxDiscs").setBoolean(cfg, value); }
            catch (Throwable ignored) {}
        }
        try {
            Class<?> ac = Class.forName("me.shedaniel.autoconfig.AutoConfig");
            Class<?> cc = Class.forName("semmiedev.disc_jockey.Config");
            Object holder = ac.getMethod("getConfigHolder", Class.class).invoke(null, cc);
            holder.getClass().getMethod("save").invoke(holder);
        } catch (Throwable ignored) {}
    }

    /** Main.config 优先; 拿不到再走 AutoConfig 的权威 holder 实例. */
    private static Object resolveConfig() {
        try {
            Object cfg = semmiedev.disc_jockey.Main.config;
            if (cfg != null) return cfg;
        } catch (Throwable ignored) {}
        try {
            Class<?> ac = Class.forName("me.shedaniel.autoconfig.AutoConfig");
            Class<?> cc = Class.forName("semmiedev.disc_jockey.Config");
            Object holder = ac.getMethod("getConfigHolder", Class.class).invoke(null, cc);
            return holder.getClass().getMethod("getConfig").invoke(holder);
        } catch (Throwable ignored) {}
        return null;
    }
}