package me.Thelnfamous1.bettermobcombat.mixin.compat.spellengine;

import me.Thelnfamous1.bettermobcombat.compatibility.spellengine.MobSpellEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LivingEntity.class)
public abstract class LivingEntityMixin_SpellTriggers {

    @Inject(method = "actuallyHurt", at = @At("TAIL"))
    private void post_actuallyHurt_spellTriggers(DamageSource source, float amount, CallbackInfo ci) {
        LivingEntity self = (LivingEntity) (Object) this;
        if (!self.level().isClientSide && ((Object) self) instanceof MobSpellEvents events) {
            events.bettermobcombat$onDamageTaken(source, amount);
        }
    }
}
