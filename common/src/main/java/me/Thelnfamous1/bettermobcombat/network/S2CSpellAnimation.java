package me.Thelnfamous1.bettermobcombat.network;

import me.Thelnfamous1.bettermobcombat.Constants;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record S2CSpellAnimation(int mobId, int animationType, String name, float speed)
        implements S2CModPacket<RegistryFriendlyByteBuf> {

    public static final Type<S2CSpellAnimation> ID =
            new Type<>(Constants.id("spell_animation"));

    public static final StreamCodec<RegistryFriendlyByteBuf, S2CSpellAnimation> STREAM_CODEC =
            StreamCodec.ofMember(S2CSpellAnimation::write, S2CSpellAnimation::read);

    public static S2CSpellAnimation read(FriendlyByteBuf buffer) {
        int mobId = buffer.readInt();
        int animationType = buffer.readInt();
        String name = buffer.readUtf();
        float speed = buffer.readFloat();

        return new S2CSpellAnimation(mobId, animationType, name, speed);
    }

    public void write(FriendlyByteBuf buffer) {
        buffer.writeInt(this.mobId);
        buffer.writeInt(this.animationType);
        buffer.writeUtf(this.name);
        buffer.writeFloat(this.speed);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return ID;
    }

    @Override
    public void handleClient() {
        BMCClientNetworkHandler.handleSpellAnimation(
                this.mobId(),
                this.animationType(),
                this.name(),
                this.speed()
        );
    }
}