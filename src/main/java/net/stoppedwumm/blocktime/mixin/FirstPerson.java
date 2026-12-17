package net.stoppedwumm.blocktime.mixin;

import net.stoppedwumm.blocktime.Display;
import net.stoppedwumm.blocktime.Phone;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.item.HeldItemRenderer;
import net.minecraft.client.render.command.OrderedRenderCommandQueue;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.item.ItemStack;
import net.minecraft.util.Arm;
import net.minecraft.util.Hand;
import org.joml.Quaternionf;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(HeldItemRenderer.class)
abstract class FirstPerson {
    @Shadow private void renderArmHoldingItem(MatrixStack pose, OrderedRenderCommandQueue queue,
            int light, float equip, float swing, Arm arm) { throw new AssertionError(); }

    // Only substitute the render pass. Never write to the real inventory.
    @Inject(method="renderFirstPersonItem", at=@At("HEAD"), cancellable=true)
    private void blocktime$replace(AbstractClientPlayerEntity player, float delta, float pitch,
            Hand hand, float swing, ItemStack stack, float equip, MatrixStack pose,
            OrderedRenderCommandQueue queue, int light, CallbackInfo ci) {
        if (Phone.held() && (hand == Hand.OFF_HAND || Phone.camera)) ci.cancel();
    }

    // After vanilla applies view inertia, before it dispatches the hand render queue.
    @Inject(method="renderItem(FLnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/command/OrderedRenderCommandQueue;Lnet/minecraft/client/network/ClientPlayerEntity;I)V",
        at=@At(value="INVOKE",target="Lnet/minecraft/client/render/GameRenderer;getEntityRenderDispatcher()Lnet/minecraft/client/render/command/RenderDispatcher;"))
    private void blocktime$draw(float delta, MatrixStack pose, OrderedRenderCommandQueue queue,
            ClientPlayerEntity player, int light, CallbackInfo ci) {
        if (!Phone.held() || Phone.capture || (Phone.camera && Phone.selfie)) return;
        Arm arm = player.getMainArm() == Arm.RIGHT ? Arm.LEFT : Arm.RIGHT;
        float side = arm == Arm.LEFT ? -1 : 1;
        pose.push();
        if (!player.isInvisible()) {
            pose.push();
            pose.translate(-side*.08f,.105f,.04f);
            renderArmHoldingItem(pose,queue,light,0,0,arm);
            pose.pop();
        }
        pose.translate(side*.475f,-.118f,-.76f);
        pose.multiply(new Quaternionf().rotationYXZ(-side*.29f,-.13f,-side*.055f));
        pose.scale(.00252f,-.00252f,.00252f);
        Display.submit(pose,queue,light);
        pose.pop();
    }
}
