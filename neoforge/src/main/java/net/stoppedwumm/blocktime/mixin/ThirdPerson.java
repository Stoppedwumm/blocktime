package net.stoppedwumm.blocktime.mixin;

import net.stoppedwumm.blocktime.Display;
import net.stoppedwumm.blocktime.Activity;
import net.stoppedwumm.blocktime.Phone;
import net.stoppedwumm.blocktime.SelfiePose;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.layers.PlayerItemInHandLayer;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.SubmitNodeCollector;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.entity.HumanoidArm;
import org.joml.Quaternionf;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PlayerItemInHandLayer.class)
abstract class ThirdPerson {
    @Inject(method="submitArmWithItem(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;Lnet/minecraft/client/renderer/item/ItemStackRenderState;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/entity/HumanoidArm;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;I)V",
            at=@At("HEAD"), cancellable=true)
    private void blocktime$draw(AvatarRenderState state, ItemStackRenderState item, ItemStack stack,
            HumanoidArm arm, PoseStack pose, SubmitNodeCollector queue, int light, CallbackInfo ci) {
        var player = Minecraft.getInstance().player;
        if (player==null || arm==state.mainArm) return;
        boolean local=state.id==player.getId();
        Activity remote=local ? Activity.HIDDEN : Phone.remote(state.id);
        if (local ? !Phone.held() : remote==Activity.HIDDEN || state.isInvisible) return;
        ci.cancel();
        if (local && Phone.camera && (!Phone.selfie || Minecraft.getInstance().options.getCameraType().isFirstPerson())) return;
        var layer = (PlayerItemInHandLayer<?,?>)(Object)this;
        if (!(layer.getParentModel() instanceof PlayerModel model)) return;
        pose.pushPose();
        model.translateToHand(state,arm,pose);
        float side = arm == HumanoidArm.LEFT ? 1 : -1;
        if (local ? Phone.camera && Phone.selfie : remote==Activity.SELFIE) {
            // Follow the wrist, then undo the arm rotation so the handset stays upright.
            pose.translate(0,SelfiePose.REACH,0);
            pose.mulPose(new Quaternionf().rotationX(-SelfiePose.armAngle(state.xRot)));
            pose.translate(0,-SelfiePose.GRIP,0);
            pose.mulPose(new Quaternionf().rotationY(-side*.43f));
        } else if (!local) {
            pose.translate(side*.03f,.57f,0);
            pose.mulPose(new Quaternionf().rotationX(1.05f));
            pose.translate(0,-.14f,0);
            pose.mulPose(new Quaternionf().rotationYXZ(-side*.40f,-.35f,0));
        } else {
            pose.translate(side*.065f,.425f,-.165f);
            pose.mulPose(new Quaternionf().rotationYXZ(side*.36f,-.4f,0));
        }
        pose.scale(-.00175f,.00175f,.00175f);
        Display.submit(pose,queue,light,remote);
        pose.popPose();
    }
}
