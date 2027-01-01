package semmiedev.disc_jockey.wax.mixin;

import com.mojang.serialization.MapCodec;
import semmiedev.disc_jockey.wax.gui.WaxDiscTint;
import net.minecraft.client.color.item.ItemTintSource;
import net.minecraft.client.color.item.ItemTintSources;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ExtraCodecs.LateBoundIdMapper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemTintSources.class)
public abstract class WaxTintSourcesMixin {
   @Shadow
   private static LateBoundIdMapper<Identifier, MapCodec<? extends ItemTintSource>> ID_MAPPER;

   @Inject(method = "bootstrap", at = @At("TAIL"))
   private static void customDisc$registerDiscColorTint(CallbackInfo ci) {
      ID_MAPPER.put(Identifier.fromNamespaceAndPath("disc_jockey", "wax_disc_color"), WaxDiscTint.CODEC);
   }
}
