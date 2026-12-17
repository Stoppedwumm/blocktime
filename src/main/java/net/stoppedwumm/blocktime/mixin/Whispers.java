package net.stoppedwumm.blocktime.mixin;

import net.stoppedwumm.blocktime.Phone;
import net.minecraft.client.gui.hud.ChatHud;
import net.minecraft.text.Text;
import net.minecraft.text.TranslatableTextContent;
import net.minecraft.network.message.MessageSignatureData;
import net.minecraft.client.gui.hud.MessageIndicator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ChatHud.class)
abstract class Whispers {
    @Inject(method="addMessage(Lnet/minecraft/text/Text;Lnet/minecraft/network/message/MessageSignatureData;Lnet/minecraft/client/gui/hud/MessageIndicator;)V",at=@At("TAIL"))
    private void blocktime$whisper(Text message,MessageSignatureData signature,MessageIndicator indicator,CallbackInfo ci) {
        if (!(message.getContent() instanceof TranslatableTextContent translation)) return;
        String key=translation.getKey();
        boolean mine=key.equals("commands.message.display.outgoing");
        if (!mine && !key.equals("commands.message.display.incoming")) return;
        Object[] args=translation.getArgs();
        if (args.length!=2) return;
        String peer=args[0] instanceof Text name ? name.getString() : String.valueOf(args[0]);
        // A scoreboard team may add a prefix or suffix to the displayed player name.
        if (args[0] instanceof Text decorated && decorated.getStyle().getInsertion()!=null)
            peer=decorated.getStyle().getInsertion();
        String text=args[1] instanceof Text body ? body.getString() : String.valueOf(args[1]);
        Phone.whisper(peer,mine,text);
    }
}
