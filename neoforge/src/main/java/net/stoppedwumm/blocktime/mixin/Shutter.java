package net.stoppedwumm.blocktime.mixin;

import net.stoppedwumm.blocktime.Phone;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.Screenshot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
abstract class Shutter {
    @Inject(method = "renderItemInHand", at = @At("HEAD"), cancellable = true)
    private void blocktime$hideHands(CallbackInfo ci) {
        if (Phone.camera) ci.cancel();
    }

    @Inject(method = "renderLevel", at = @At("RETURN"))
    private void blocktime$capture(CallbackInfo ci) {
        if (!Phone.camera || !Phone.capture) return;
        Phone.capture = false;
        var mc = Minecraft.getInstance();
        Screenshot.grab(mc.gameDirectory, mc.getMainRenderTarget(),
            msg -> mc.execute(() -> mc.gui.getChat().addMessage(msg)));
    }
}
