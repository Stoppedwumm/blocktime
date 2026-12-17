package net.stoppedwumm.blocktime;

import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;

/** Both directions use exactly an entity number and an activity code. */
public record PhoneSignal(int entity,int activity) implements CustomPayload {
    static final Id<PhoneSignal> ID=new Id<>(Identifier.of("blocktime","presence_v1"));
    static final PacketCodec<RegistryByteBuf,PhoneSignal> CODEC=new PacketCodec<>() {
        public PhoneSignal decode(RegistryByteBuf b) { return new PhoneSignal(b.readInt(),b.readUnsignedByte()); }
        public void encode(RegistryByteBuf b,PhoneSignal p) { b.writeInt(p.entity); b.writeByte(p.activity); }
    };
    @Override public Id<PhoneSignal> getId() { return ID; }
}
