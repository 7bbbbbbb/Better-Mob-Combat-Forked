package me.Thelnfamous1.bettermobcombat.network;

import me.Thelnfamous1.bettermobcombat.Constants;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record S2CSpellProcess(int mobId, String spellId, float speed, int length) implements S2CModPacket<RegistryFriendlyByteBuf> {
    public static Type<S2CSpellProcess> ID = new Type<>(Constants.id("spell_process"));

    public static final StreamCodec<RegistryFriendlyByteBuf,S2CSpellProcess> STREAM_CODEC =
            StreamCodec.ofMember(S2CSpellProcess::write, S2CSpellProcess::read);

    public static S2CSpellProcess read(FriendlyByteBuf buffer) {
        int mobId = buffer.readInt();
        String spellId = buffer.readUtf();
        float speed = buffer.readFloat();
        int length = buffer.readInt();
        return new S2CSpellProcess(mobId, spellId, speed, length);
    }

    public void write(FriendlyByteBuf buffer) {
        buffer.writeInt(this.mobId);
        buffer.writeUtf(this.spellId);
        buffer.writeFloat(this.speed);
        buffer.writeInt(this.length);
    }

    @Override
    public void handleClient() {
        BMCClientNetworkHandler.handleSpellProcess(this.mobId(), this.spellId(), this.speed(), this.length());
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return ID;
    }
}
