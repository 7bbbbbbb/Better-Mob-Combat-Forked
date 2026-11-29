package me.Thelnfamous1.bettermobcombat.network;

import me.Thelnfamous1.bettermobcombat.Constants;
import net.bettercombat.logic.AnimatedHand;
import net.bettercombat.network.Packets;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record S2CAttackAnimation(int mobId, AnimatedHand animatedHand, String animationName, float length, float upswing, float weaponRange, int upswingTicks)implements S2CModPacket<RegistryFriendlyByteBuf> {
    public static Type<S2CAttackAnimation> ID = new Type<>(Constants.id("attack_animation"));

    // StreamCodec#composite only supports a limited number of fields, so this packet is encoded manually
    public static final StreamCodec<RegistryFriendlyByteBuf,S2CAttackAnimation> STREAM_CODEC =
            StreamCodec.ofMember(S2CAttackAnimation::write, S2CAttackAnimation::read);

    public static S2CAttackAnimation read(FriendlyByteBuf buffer) {
        int mobId = buffer.readInt();
        AnimatedHand animatedHand = buffer.readEnum(AnimatedHand.class);
        String animationName = buffer.readUtf();
        float length = buffer.readFloat();
        float upswing = buffer.readFloat();
        float weaponRange = buffer.readFloat();
        int upswingTicks = buffer.readVarInt();
        return new S2CAttackAnimation(mobId, animatedHand, animationName, length, upswing, weaponRange, upswingTicks);
    }

    public void write(FriendlyByteBuf buffer) {
        buffer.writeInt(this.mobId);
        buffer.writeEnum(this.animatedHand);
        buffer.writeUtf(this.animationName);
        buffer.writeFloat(this.length);
        buffer.writeFloat(this.upswing);
        buffer.writeFloat(this.weaponRange);
        buffer.writeVarInt(this.upswingTicks);
    }

    public static S2CAttackAnimation stop(int mobId, int length) {
        return new S2CAttackAnimation(mobId, AnimatedHand.MAIN_HAND, Packets.AttackAnimation.StopSymbol, (float)length, 0.0F, 0.0F, 0);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return ID;
    }

    @Override
    public void handleClient() {
        BMCClientNetworkHandler.handleAttackAnimation(this.mobId(), this.animationName(), this.length(), this.animatedHand(), this.upswing(), this.weaponRange(), this.upswingTicks());
    }
}