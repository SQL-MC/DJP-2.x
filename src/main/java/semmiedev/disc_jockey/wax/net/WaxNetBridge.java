package semmiedev.disc_jockey.wax.net;

import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

/** DJ_264_NEO: compile-safe packet send; resolves NeoForge distributor shapes at runtime. */
public final class WaxNetBridge {
    private WaxNetBridge() {}

    private static Method pick(Class<?> c, String name, int argc) {
        for (Method m : c.getMethods())
            if (m.getName().equals(name) && m.getParameterCount() == argc) return m;
        return null;
    }
    private static Object field(Class<?> c, String name) {
        try { for (Field f : c.getFields()) if (f.getName().equals(name)) return f.get(null); }
        catch (Throwable ignored) {}
        return null;
    }
    private static boolean via(Object d, String build, Object target, Object payload) {
        if (d == null) return false;
        try {
            Object sender;
            if (build.equals("noArg")) {
                Method b = pick(d.getClass(), "noArg", 0);
                if (b == null) return false;
                sender = b.invoke(d);
            } else {
                Method b = pick(d.getClass(), "with", 1);
                if (b == null) return false;
                sender = b.invoke(d, target);
            }
            if (sender == null) return false;
            Method send = pick(sender.getClass(), "send", 1);
            if (send == null) return false;
            send.invoke(sender, payload);
            return true;
        } catch (Throwable ignored) { return false; }
    }

    /** 26.4: PacketDistributor has no sendToServer; client-side class is ClientPacketDistributor. */
    private static boolean sendVia(Class<?> c, Object payload, Object... pre) {
        try {
            for (Method m : c.getMethods()) {
                if (!Modifier.isStatic(m.getModifiers())) continue;
                Class<?>[] ps = m.getParameterTypes();
                int need = pre.length + 1;
                if (ps.length < need || ps.length > need + 1) continue;
                if (!ps[pre.length].isInstance(payload)) continue;
                boolean ok = true;
                for (int i = 0; i < pre.length; i++)
                    if (pre[i] != null && !ps[i].isInstance(pre[i])) ok = false;
                if (!ok) continue;
                Object[] args = new Object[ps.length];
                for (int i = 0; i < pre.length; i++) args[i] = pre[i];
                args[pre.length] = payload;
                for (int i = need; i < ps.length; i++) {
                    if (ps[i].isArray()) args[i] = Array.newInstance(ps[i].getComponentType(), 0);
                    else args[i] = null;
                }
                try { m.invoke(null, args); return true; } catch (Throwable ignored) {}
            }
        } catch (Throwable ignored) {}
        return false;
    }

    public static void toServer(Object payload) {
        try {
            Class<?> pd = Class.forName("net.neoforged.neoforge.network.PacketDistributor");
            if (via(field(pd, "SERVER"), "noArg", null, payload)) return;
            Method s = pick(pd, "sendToServer", 1);
            if (s != null) { s.invoke(null, payload); return; }
        } catch (Throwable ignored) {}
        try {
            if (sendVia(Class.forName("net.neoforged.neoforge.client.network.ClientPacketDistributor"), payload)) return;
        } catch (Throwable ignored) {}
        throw new IllegalStateException("[wax] no C2S PacketDistributor API");
    }

    public static void toPlayer(Object player, Object payload) {
        try {
            Class<?> pd = Class.forName("net.neoforged.neoforge.network.PacketDistributor");
            if (via(field(pd, "PLAYER"), "with", player, payload)) return;
            Method s = pick(pd, "sendToPlayer", 2);
            if (s != null) { s.invoke(null, player, payload); return; }
            if (sendVia(pd, payload, player)) return;
        } catch (Throwable ignored) {}
        throw new IllegalStateException("[wax] no S2P PacketDistributor API");
    }
}
