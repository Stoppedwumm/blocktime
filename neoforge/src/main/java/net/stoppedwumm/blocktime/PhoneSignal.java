package net.stoppedwumm.blocktime;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** Both directions use exactly an entity number and an activity code. */
public record PhoneSignal(int entity,int activity) implements CustomPacketPayload {
    static final Type<PhoneSignal> ID=new Type<>(Identifier.fromNamespaceAndPath("blocktime","presence_v1"));
    static final StreamCodec<RegistryFriendlyByteBuf,PhoneSignal> CODEC=new StreamCodec<>() {
        public PhoneSignal decode(RegistryFriendlyByteBuf b) { return new PhoneSignal(b.readInt(),b.readUnsignedByte()); }
        public void encode(RegistryFriendlyByteBuf b,PhoneSignal p) { b.writeInt(p.entity); b.writeByte(p.activity); }
    };
    @Override public Type<PhoneSignal> type() { return ID; }
}
