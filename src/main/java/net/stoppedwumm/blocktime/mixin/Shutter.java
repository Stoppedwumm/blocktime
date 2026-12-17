package net.stoppedwumm.blocktime.mixin;

import net.stoppedwumm.blocktime.Phone;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.client.util.ScreenshotRecorder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
abstract class Shutter {
    @Inject(method = "renderHand", at = @At("HEAD"), cancellable = true)
    private void blocktime$hideHands(CallbackInfo ci) {
        if (Phone.camera) ci.cancel();
    }

    @Inject(method = "renderWorld", at = @At("RETURN"))
    private void blocktime$capture(CallbackInfo ci) {
        if (!Phone.camera || !Phone.capture) return;
        Phone.capture = false;
        var mc = MinecraftClient.getInstance();
        ScreenshotRecorder.saveScreenshot(mc.runDirectory, mc.getFramebuffer(),
            msg -> mc.execute(() -> mc.inGameHud.getChatHud().addMessage(msg)));
    }
}
