package semmiedev.disc_jockey.wax.audio;

import java.lang.reflect.Method;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.resources.Identifier;

/** DJ_264_SOUND_FOLLOW: listener-relative instance so pocket-jukebox sound follows the player. */
public final class WaxFollowPlayerSound {
    private WaxFollowPlayerSound() {}

    private static Object soundEvent(String raw) {
        try {
            String p = raw.contains(":") ? raw.substring(raw.indexOf(':') + 1) : raw;
            Identifier rid = Identifier.fromNamespaceAndPath("minecraft", p);
            Object reg = net.minecraft.core.registries.BuiltInRegistries.class.getField("SOUND_EVENT").get(null);
            for (Method m : reg.getClass().getMethods()) {
                if (m.getParameterCount() != 1 || !m.getParameterTypes()[0].isInstance(rid)) continue;
                if (!m.getReturnType().getName().contains("Optional")) continue;
                Object opt = m.invoke(reg, rid);
                if (opt instanceof Optional<?>) {
                    Optional<?> o = (Optional<?>) opt;
                    if (o.isEmpty()) return null;
                    Object holder = o.get();
                    for (Method v : holder.getClass().getMethods())
                        if (v.getParameterCount() == 0 && v.getName().equals("value")) return v.invoke(holder);
                }
            }
        } catch (Throwable ignored) {}
        return null;
    }

    public static boolean play(String raw) {
        if (raw == null || raw.isEmpty()) return false;
        Object se = soundEvent(raw);
        if (se == null) return false;
        try {
            SimpleSoundInstance inst = SimpleSoundInstance.forLocalAmbience(
                (net.minecraft.sounds.SoundEvent) se, 1.0f, 1.0f);
            if (inst == null) return false;
            Object mc = Minecraft.getInstance();
            Object mgr = null;
            for (Method m : mc.getClass().getMethods())
                if (m.getParameterCount() == 0 && m.getName().toLowerCase().contains("soundmanager")) { mgr = m.invoke(mc); break; }
            if (mgr == null) return false;
            for (Method m : mgr.getClass().getMethods()) {
                if (!m.getName().equals("play") || m.getParameterCount() != 1) continue;
                if (m.getParameterTypes()[0].isPrimitive() || !m.getParameterTypes()[0].isInstance(inst)) continue;
                Object r = m.invoke(mgr, inst);
                if (r != null && r.toString().contains("NOT_STARTED")) return false;
                System.out.println("[wax] follow sound: " + raw);
                return true;
            }
        } catch (Throwable ignored) {}
        return false;
    }
}