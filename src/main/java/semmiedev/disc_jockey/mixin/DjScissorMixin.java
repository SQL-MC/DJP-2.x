package semmiedev.disc_jockey.mixin;

import net.minecraft.client.gui.render.GuiRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;


@Mixin(GuiRenderer.class)
public class DjScissorMixin {
    private static volatile boolean djLogged = false;

    @Inject(method = "tryEnableScissor", at = @At("HEAD"), cancellable = true)
    private void djSkipEnableScissor(CallbackInfoReturnable<Boolean> cir) {
        if (!djLogged) {
            djLogged = true;
            System.out.println("[DJ_SCISSOR_MIXIN] active - scissor skipped (unconditional)");
        }
        cir.setReturnValue(false);
    }

    @Inject(method = "disableScissor", at = @At("HEAD"), cancellable = true, require = 0)
    private void djSkipDisableScissor(CallbackInfo ci) {
        ci.cancel();
    }
}