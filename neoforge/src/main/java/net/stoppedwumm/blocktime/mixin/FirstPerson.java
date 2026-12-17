package net.stoppedwumm.blocktime.mixin;

import net.stoppedwumm.blocktime.Display;
import net.stoppedwumm.blocktime.Phone;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.InteractionHand;
import org.joml.Quaternionf;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemInHandRenderer.class)
abstract class FirstPerson {
    @Shadow private void renderPlayerArm(PoseStack pose, SubmitNodeCollector queue,
            int light, float equip, float swing, HumanoidArm arm) { throw new AssertionError(); }

    // Only substitute the render pass. Never write to the real inventory.
    @Inject(method="renderArmWithItem", at=@At("HEAD"), cancellable=true)
    private void blocktime$replace(AbstractClientPlayer player, float delta, float pitch,
            InteractionHand hand, float swing, ItemStack stack, float equip, PoseStack pose,
            SubmitNodeCollector queue, int light, CallbackInfo ci) {
        if (Phone.held() && (hand == InteractionHand.OFF_HAND || Phone.camera)) ci.cancel();
    }

    // After vanilla applies view inertia, before it dispatches the hand render queue.
    @Inject(method="renderHandsWithItems(FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/player/LocalPlayer;I)V",
        at=@At(value="INVOKE",target="Lnet/minecraft/client/renderer/GameRenderer;getFeatureRenderDispatcher()Lnet/minecraft/client/renderer/feature/FeatureRenderDispatcher;"))
    private void blocktime$draw(float delta, PoseStack pose, SubmitNodeCollector queue,
            LocalPlayer player, int light, CallbackInfo ci) {
        if (!Phone.held() || Phone.capture || (Phone.camera && Phone.selfie)) return;
        HumanoidArm arm = player.getMainArm() == HumanoidArm.RIGHT ? HumanoidArm.LEFT : HumanoidArm.RIGHT;
        float side = arm == HumanoidArm.LEFT ? -1 : 1;
        pose.pushPose();
        if (!player.isInvisible()) {
            pose.pushPose();
            pose.translate(-side*.08f,.105f,.04f);
            renderPlayerArm(pose,queue,light,0,0,arm);
            pose.popPose();
        }
        pose.translate(side*.475f,-.118f,-.76f);
        pose.mulPose(new Quaternionf().rotationYXZ(-side*.29f,-.13f,-side*.055f));
        pose.scale(.00252f,-.00252f,.00252f);
        Display.submit(pose,queue,light);
        pose.popPose();
    }
}
