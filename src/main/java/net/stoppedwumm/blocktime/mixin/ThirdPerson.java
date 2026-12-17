package net.stoppedwumm.blocktime.mixin;

import net.stoppedwumm.blocktime.Display;
import net.stoppedwumm.blocktime.Activity;
import net.stoppedwumm.blocktime.Phone;
import net.stoppedwumm.blocktime.SelfiePose;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.entity.feature.PlayerHeldItemFeatureRenderer;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.render.entity.state.PlayerEntityRenderState;
import net.minecraft.client.render.item.ItemRenderState;
import net.minecraft.client.render.command.OrderedRenderCommandQueue;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.item.ItemStack;
import net.minecraft.util.Arm;
import org.joml.Quaternionf;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PlayerHeldItemFeatureRenderer.class)
abstract class ThirdPerson {
    @Inject(method="renderItem(Lnet/minecraft/client/render/entity/state/PlayerEntityRenderState;Lnet/minecraft/client/render/item/ItemRenderState;Lnet/minecraft/item/ItemStack;Lnet/minecraft/util/Arm;Lnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/command/OrderedRenderCommandQueue;I)V",
            at=@At("HEAD"), cancellable=true)
    private void blocktime$draw(PlayerEntityRenderState state, ItemRenderState item, ItemStack stack,
            Arm arm, MatrixStack pose, OrderedRenderCommandQueue queue, int light, CallbackInfo ci) {
        var player = MinecraftClient.getInstance().player;
        if (player==null || arm==state.mainArm) return;
        boolean local=state.id==player.getId();
        Activity remote=local ? Activity.HIDDEN : Phone.remote(state.id);
        if (local ? !Phone.held() : remote==Activity.HIDDEN || state.invisible) return;
        ci.cancel();
        if (local && Phone.camera && (!Phone.selfie || MinecraftClient.getInstance().options.getPerspective().isFirstPerson())) return;
        var layer = (PlayerHeldItemFeatureRenderer<?,?>)(Object)this;
        if (!(layer.getContextModel() instanceof PlayerEntityModel model)) return;
        pose.push();
        model.setArmAngle(state,arm,pose);
        float side = arm == Arm.LEFT ? 1 : -1;
        if (local ? Phone.camera && Phone.selfie : remote==Activity.SELFIE) {
            // Follow the wrist, then undo the arm rotation so the handset stays upright.
            pose.translate(0,SelfiePose.REACH,0);
            pose.multiply(new Quaternionf().rotationX(-SelfiePose.armAngle(state.pitch)));
            pose.translate(0,-SelfiePose.GRIP,0);
            pose.multiply(new Quaternionf().rotationY(-side*.43f));
        } else if (!local) {
            pose.translate(side*.03f,.57f,0);
            pose.multiply(new Quaternionf().rotationX(1.05f));
            pose.translate(0,-.14f,0);
            pose.multiply(new Quaternionf().rotationYXZ(-side*.40f,-.35f,0));
        } else {
            pose.translate(side*.065f,.425f,-.165f);
            pose.multiply(new Quaternionf().rotationYXZ(side*.36f,-.4f,0));
        }
        pose.scale(-.00175f,.00175f,.00175f);
        Display.submit(pose,queue,light,remote);
        pose.pop();
    }
}
