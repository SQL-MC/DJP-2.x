package semmiedev.disc_jockey.gui.screen;

import java.lang.reflect.Method;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

/** DJ_263_SYNC: 按形状撞 Minecraft 的单参 Screen 打开方法, 兼容两套映射, 不硬编已废弃 API 名. */
public final class WaxScreenQueue {
    private WaxScreenQueue() {}
    private static Method OPEN;
    private static boolean looked;

    public static void openScreenOnNextTick(Screen screen) {
        if (screen == null) return;
        try {
            Minecraft mc = Minecraft.getInstance();
            Method m = find(mc.getClass());
            if (m == null) return;
            m.setAccessible(true);
            m.invoke(mc, screen);
        } catch (Throwable ignored) {}
    }

    private static synchronized Method find(Class<?> c) {
        if (looked) return OPEN;
        looked = true;
        String[] prefer = {"setScreen", "setScreenWithCallback", "pushScreen", "openScreenOnNextTick", "setCurrentScreen"};
        for (Class<?> k = c; k != null; k = k.getSuperclass()) {
            for (Method m : k.getDeclaredMethods()) {
                if (m.getParameterCount() != 1) continue;
                Class<?> pt = m.getParameterTypes()[0];
                if (!pt.isAssignableFrom(Screen.class) && !pt.equals(Screen.class) && !pt.getName().contains("Screen")) continue;
                if (m.getReturnType() != void.class && m.getReturnType() != boolean.class) continue;
                for (String nm : prefer) if (m.getName().equals(nm)) { OPEN = m; return OPEN; }
                if (OPEN == null) OPEN = m;
            }
        }
        return OPEN;
    }
}