package me.Thelnfamous1.bettermobcombat.client.animation;

import dev.kosmx.playerAnim.api.layered.ModifierLayer;
import dev.kosmx.playerAnim.api.layered.modifier.AdjustmentModifier;
import dev.kosmx.playerAnim.api.layered.modifier.MirrorModifier;
import dev.kosmx.playerAnim.api.layered.modifier.SpeedModifier;
import org.jetbrains.annotations.Nullable;

public class MobSpellAnimationSubStack {
    public final SpeedModifier speed = new SpeedModifier();
    public final MirrorModifier mirror = new MirrorModifier();
    @SuppressWarnings({"rawtypes"})
    public final ModifierLayer base = new ModifierLayer(null);
    @Nullable
    public AdjustmentModifier adjustment = null;

    @SuppressWarnings({"unchecked"})
    public MobSpellAnimationSubStack(@Nullable AdjustmentModifier adjustmentModifier) {
        this.mirror.setEnabled(false);
        if (adjustmentModifier != null) {
            this.adjustment = adjustmentModifier;
            this.base.addModifier(adjustmentModifier, 0);
        }
        this.base.addModifier(this.speed, 0);
        this.base.addModifier(this.mirror, 0);
    }
}
