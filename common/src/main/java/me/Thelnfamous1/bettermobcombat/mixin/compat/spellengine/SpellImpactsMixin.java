package me.Thelnfamous1.bettermobcombat.mixin.compat.spellengine;

import me.Thelnfamous1.bettermobcombat.compatibility.spellengine.MobSpellEvents;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.spell_engine.api.spell.Spell;
import net.spell_engine.internals.SpellExecution;
import net.spell_engine.internals.impact.SpellImpacts;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Collection;

@Mixin(value = SpellImpacts.class, remap = false)
public abstract class SpellImpactsMixin {

    @Inject(method = "performImpact", at = @At("RETURN"), remap = false)
    private static void post_performImpact_mobCaster(Level world, LivingEntity givenCaster, Entity target, Holder<Spell> spellEntry,
                                                     Spell.Impact impact, SpellExecution.ImpactContext context,
                                                     Collection<ServerPlayer> trackers, CallbackInfoReturnable<Boolean> cir) {
        if (cir.getReturnValueZ() && !world.isClientSide && ((Object) givenCaster) instanceof MobSpellEvents events) {
            events.bettermobcombat$onSpellImpact(spellEntry, impact, target);
        }
    }
}
