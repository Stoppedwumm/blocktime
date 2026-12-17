package net.stoppedwumm.blocktime;

import java.util.WeakHashMap;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import net.minecraft.server.level.ServerPlayer;

@Mod(value="blocktime_server",dist=Dist.DEDICATED_SERVER)
public final class PresenceServer {
    public PresenceServer(IEventBus bus) {
        bus.addListener(RegisterPayloadHandlersEvent.class,event ->
            event.registrar("1").optional().playBidirectional(PhoneSignal.ID,PhoneSignal.CODEC,
                (packet,ctx)->relay((ServerPlayer)ctx.player(),packet),(packet,ctx)->{}));
    }

    private final WeakHashMap<ServerPlayer,Integer> last=new WeakHashMap<>();
    private void relay(ServerPlayer sender,PhoneSignal input) {
        if (!Activity.valid(input.activity()) || input.entity()!=0) return;
        int now=sender.tickCount;
        Integer previous=last.get(sender);
        if (previous!=null && now-previous<2) return;
        last.put(sender,now);
        int action=sender.isInvisible() || sender.isSpectator() ? 0 : input.activity();
        PhoneSignal update=new PhoneSignal(sender.getId(),action);
        for (var peer:sender.level().players()) {
            if (peer==sender || sender.distanceToSqr(peer)>64*64) continue;
            if (NetworkRegistry.hasChannel(peer.connection,PhoneSignal.ID.id()))
                PacketDistributor.sendToPlayer(peer,update);
        }
    }
}
