package net.stoppedwumm.blocktime.mixin;

import net.stoppedwumm.blocktime.Phone;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.chat.MessageSignature;
import net.minecraft.client.GuiMessageTag;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ChatComponent.class)
abstract class Whispers {
    @Inject(method="addMessage(Lnet/minecraft/network/chat/Component;Lnet/minecraft/network/chat/MessageSignature;Lnet/minecraft/client/GuiMessageTag;)V",at=@At("TAIL"))
    private void blocktime$whisper(Component message,MessageSignature signature,GuiMessageTag indicator,CallbackInfo ci) {
        if (!(message.getContents() instanceof TranslatableContents translation)) return;
        String key=translation.getKey();
        boolean mine=key.equals("commands.message.display.outgoing");
        if (!mine && !key.equals("commands.message.display.incoming")) return;
        Object[] args=translation.getArgs();
        if (args.length!=2) return;
        String peer=args[0] instanceof Component name ? name.getString() : String.valueOf(args[0]);
        // A scoreboard team may add a prefix or suffix to the displayed player name.
        if (args[0] instanceof Component decorated && decorated.getStyle().getInsertion()!=null)
            peer=decorated.getStyle().getInsertion();
        String text=args[1] instanceof Component body ? body.getString() : String.valueOf(args[1]);
        Phone.whisper(peer,mine,text);
    }
}
