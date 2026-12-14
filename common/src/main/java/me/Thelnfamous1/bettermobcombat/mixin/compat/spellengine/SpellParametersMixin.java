package me.Thelnfamous1.bettermobcombat.mixin.compat.spellengine;

import me.Thelnfamous1.bettermobcombat.BetterMobCombat;
import me.Thelnfamous1.bettermobcombat.logic.MobCombatHelper;
import net.minecraft.core.Holder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.spell_engine.api.spell.Spell;
import net.spell_engine.entity.SummonedEntity;
import net.spell_engine.internals.SpellParameters;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = SpellParameters.class, remap = false)
public abstract class SpellParametersMixin {

    @Inject(method = "getRangeCurved", at = @At("RETURN"), cancellable = true, remap = false)
    private static void post_getRangeCurved_mobCaster(LivingEntity caster, Holder<Spell> spellEntry, float curvedRatio, CallbackInfoReturnable<Float> cir) {
        if (!(caster instanceof Mob mob) || caster instanceof SummonedEntity) {
            return;
        }
        if (!BetterMobCombat.getServerConfig().mob_weapon_spells || BetterMobCombat.getServerConfigHelper().isBlacklistedForSpells(mob)) {
            return;
        }
        Spell spell = spellEntry.value();
        float range = cir.getReturnValue();
        float weaponRange = (float) MobCombatHelper.getStaticRangeForItem(mob, mob.getMainHandItem());
        if (spell.range_mechanic == Spell.RangeMechanic.MELEE) {
            range = Math.max(range, weaponRange + spell.range);
        } else if (range <= 0.5F) {
            range = weaponRange;
        }
        cir.setReturnValue(range);
    }
}
