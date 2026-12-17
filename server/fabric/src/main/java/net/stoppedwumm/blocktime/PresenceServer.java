package net.stoppedwumm.blocktime;

import java.util.WeakHashMap;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.networking.v1.*;
import net.minecraft.server.network.ServerPlayerEntity;

public final class PresenceServer implements DedicatedServerModInitializer {
    @Override public void onInitializeServer() {
        PayloadTypeRegistry.playC2S().register(PhoneSignal.ID,PhoneSignal.CODEC);
        PayloadTypeRegistry.playS2C().register(PhoneSignal.ID,PhoneSignal.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(PhoneSignal.ID,(packet,ctx)->relay(ctx.player(),packet));
    }

    private final WeakHashMap<ServerPlayerEntity,Integer> last=new WeakHashMap<>();
    private void relay(ServerPlayerEntity sender,PhoneSignal input) {
        if (!Activity.valid(input.activity()) || input.entity()!=0) return;
        int now=sender.age;
        Integer previous=last.get(sender);
        if (previous!=null && now-previous<2) return;
        last.put(sender,now);
        int action=sender.isInvisible() || sender.isSpectator() ? 0 : input.activity();
        PhoneSignal update=new PhoneSignal(sender.getId(),action);
        for (var peer:PlayerLookup.tracking(sender)) {
            if (peer==sender || sender.squaredDistanceTo(peer)>64*64) continue;
            if (ServerPlayNetworking.canSend(peer,PhoneSignal.ID))
                ServerPlayNetworking.send(peer,update);
        }
    }
}
