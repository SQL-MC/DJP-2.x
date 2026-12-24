package semmiedev.disc_jockey.gui.screen;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import net.minecraft.client.gui.components.Button;

/** DJ_263_ORIGCHAIN: 把 CDScreen 选择接回加入 CDScreen 之前的 WaxImportScreen 原生刻录链. */
public final class WaxBurnBridge {
    private WaxBurnBridge() {}
    private static final String[] LABELS = new String[]{"Confirm","Burn","Import","确定","确认"};

    public static void burn(Object owner, String track) {
        if (owner == null || track == null) { System.out.println("[wax] burn: no owner"); return; }
        try {
            Class<?> c = owner.getClass();
            Field tf = field(c, "tracks");
            Field vf = field(c, "vanillaPick");
            int idx = -1;
            if (tf != null && vf != null) {
                tf.setAccessible(true); vf.setAccessible(true);
                Object arr = tf.get(owner);
                if (arr instanceof String[] a) { for (int i = 0; i < a.length; i++) if (track.equals(a[i])) { idx = i; break; } }
                if (arr instanceof java.util.List<?> l) { for (int i = 0; i < l.size(); i++) if (track.equals(String.valueOf(l.get(i)))) { idx = i; break; } }
                if (idx >= 0) vf.setInt(owner, idx);
            }
            System.out.println("[wax] burn: vanillaPick=" + idx + " track=" + track);
            java.lang.Iterable<?> kids = children(owner);
            Button fallback = null;
            if (kids != null) {
                for (Object x : kids) {
                    if (!(x instanceof Button btn)) continue;
                    String lab = label(btn);
                    if (lab.isEmpty() || lab.equalsIgnoreCase("Close") || lab.startsWith("Vanilla") || lab.equals("<") || lab.equals(">")) continue;
                    if (fallback == null) fallback = btn;
                    for (String want : LABELS) {
                        if (lab.contains(want) || want.contains(lab)) {
                            press(btn);
                            System.out.println("[wax] burn: pressed native confirm [" + lab + "] -> 原链刻录");
                            return;
                        }
                    }
                }
            }
            if (fallback != null) { press(fallback); System.out.println("[wax] burn: pressed fallback [" + label(fallback) + "]"); return; }
            for (Method m : c.getDeclaredMethods()) {
                if (m.getParameterCount() != 0) continue;
                String n = m.getName().toLowerCase(java.util.Locale.ROOT);
                if (n.contains("confirm") || n.contains("burn") || n.contains("import")) {
                    m.setAccessible(true); m.invoke(owner);
                    System.out.println("[wax] burn: invoked " + m.getName());
                    return;
                }
            }
            System.out.println("[wax] burn: no native confirm found");
        } catch (Throwable t) { System.out.println("[wax] burn bridge: " + t); }
    }

    private static Field field(Class<?> c, String name) {
        for (Class<?> k = c; k != null; k = k.getSuperclass()) { try { return k.getDeclaredField(name); } catch (NoSuchFieldException ignored) {} }
        return null;
    }
    private static java.lang.Iterable<?> children(Object s) {
        for (Class<?> k = s.getClass(); k != null; k = k.getSuperclass()) {
            for (String n : new String[]{"children", "getEventListeners", "getRenderables"}) {
                try { Method m = k.getDeclaredMethod(n); m.setAccessible(true); Object o = m.invoke(s); if (o instanceof java.lang.Iterable<?> it) return it; }
                catch (Throwable ignored) {}
            }
        }
        return null;
    }
    private static String label(Button b) {
        try {
            Object msg = b.getClass().getMethod("getMessage").invoke(b);
            try { return String.valueOf(msg.getClass().getMethod("getString").invoke(msg)); } catch (Throwable ignored) { return String.valueOf(msg); }
        } catch (Throwable ignored) { return ""; }
    }
    private static void press(Button b) {
        try {
            Method m = null;
            for (Class<?> k = b.getClass(); k != null && m == null; k = k.getSuperclass()) {
                for (Method x : k.getDeclaredMethods()) if (x.getName().equals("onPress")) { m = x; if (x.getParameterCount() == 0) break; }
            }
            if (m == null) { System.out.println("[wax] burn press: no onPress"); return; }
            m.setAccessible(true);
            if (m.getParameterCount() == 0) { m.invoke(b); return; }
            try { m.invoke(b, new Object[]{null}); return; } catch (Throwable ignored) {}
            Class<?> pt = m.getParameterTypes()[0];
            try { java.lang.reflect.Constructor<?> ct = pt.getDeclaredConstructor(); ct.setAccessible(true); m.invoke(b, ct.newInstance()); }
            catch (Throwable t) { System.out.println("[wax] burn press: " + t); }
        } catch (Throwable t) { System.out.println("[wax] burn press: " + t); }
    }
}