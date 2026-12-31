package semmiedev.disc_jockey.wax.mixin;

import com.mojang.serialization.MapCodec;
import semmiedev.disc_jockey.wax.gui.WaxDiscTint;
import net.minecraft.client.color.item.ItemTintSource;
import net.minecraft.client.color.item.ItemTintSources;
import net.minecraft.core.Registry;
import net.minecraft.core.WritableRegistry;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import java.lang.reflect.Method;

@Mixin(ItemTintSources.class)
public abstract class WaxTintSourcesMixin {
    @Inject(method = "bootstrap", at = @At("TAIL"))
    private static void customDisc$registerDiscColorTint(
            WritableRegistry<MapCodec<? extends ItemTintSource>> reg, CallbackInfo ci) {
        try {
            Identifier id = Identifier.fromNamespaceAndPath("disc_jockey", "wax_disc_color");
            Object rk = null;
            for (Method m : reg.getClass().getMethods())
                if (m.getName().equals("key") && m.getParameterCount() == 0) { rk = m.invoke(reg); break; }
            if (rk == null) return;
            Class<?> rkc = null;
            try { rkc = Class.forName("net.minecraft.resources.ResourceKey"); }
            catch (Throwable t) { try { rkc = Class.forName("net.minecraft.core.ResourceKey"); } catch (Throwable t2) {} }
            if (rkc == null) return;
            Object key = null;
            for (Method m : rkc.getMethods())
                if (m.getName().equals("create") && m.getParameterCount() == 2
                    && java.lang.reflect.Modifier.isStatic(m.getModifiers())
                    && m.getParameterTypes()[1].isInstance(id)) { key = m.invoke(null, rk, id); break; }
            if (key == null) return;
            Object codec = WaxDiscTint.CODEC;
            for (Method m : Registry.class.getMethods()) {
                if (!m.getName().equals("register") || !java.lang.reflect.Modifier.isStatic(m.getModifiers())) continue;
                Class<?>[] ps = m.getParameterTypes();
                if (ps.length != 3 || !ps[1].isInstance(key)) continue;
                try { m.invoke(null, reg, key, codec); return; } catch (Throwable ignored) {}
            }
            for (Method m : reg.getClass().getMethods()) {
                if (!m.getName().equals("register")) continue;
                Class<?>[] ps = m.getParameterTypes();
                if (ps.length < 2 || !ps[0].isInstance(key)) continue;
                Object[] ar = new Object[ps.length]; ar[0] = key; ar[1] = codec;
                boolean ok = true;
                for (int i = 2; i < ps.length; i++) { ar[i] = null; if (ps[i].isPrimitive()) ok = false; }
                if (!ok) continue;
                try { m.invoke(reg, ar); return; } catch (Throwable ignored) {}
            }
        } catch (Throwable ignored) {}
    }
}
