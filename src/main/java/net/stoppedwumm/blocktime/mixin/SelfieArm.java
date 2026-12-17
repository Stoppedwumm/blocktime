package net.stoppedwumm.blocktime.mixin;

import net.stoppedwumm.blocktime.Phone;
import net.stoppedwumm.blocktime.Activity;
import net.stoppedwumm.blocktime.SelfiePose;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.entity.state.PlayerEntityRenderState;
import net.minecraft.util.Arm;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import net.minecraft.client.render.entity.model.BipedEntityModel;
import net.minecraft.client.render.entity.state.BipedEntityRenderState;

@Mixin(BipedEntityModel.class)
abstract class SelfieArm {
    @Inject(method="setAngles(Lnet/minecraft/client/render/entity/state/BipedEntityRenderState;)V", at=@At("TAIL"))
    private void blocktime$reach(BipedEntityRenderState state, CallbackInfo ci) {
        if (!(state instanceof PlayerEntityRenderState avatar)) return;
        var player = MinecraftClient.getInstance().player;
        if (player==null) return;
        boolean local=avatar.id==player.getId();
        Activity remote=local ? Activity.HIDDEN : Phone.remote(avatar.id);
        if (local ? !(Phone.camera && Phone.selfie) : remote==Activity.HIDDEN) return;
        var model = (BipedEntityModel<?>)(Object)this;
        var hand = avatar.mainArm == Arm.RIGHT ? model.leftArm : model.rightArm;
        hand.pitch = !local && remote!=Activity.SELFIE ? -1.05f : SelfiePose.armAngle(avatar.pitch);
        hand.yaw = 0;
        hand.roll = 0;
    }
}
