package me.Thelnfamous1.bettermobcombat.mixin.compat.spellengine;

import me.Thelnfamous1.bettermobcombat.BetterMobCombat;
import me.Thelnfamous1.bettermobcombat.logic.MobTargetHelper;
import net.bettercombat.logic.TargetHelper;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.spell_engine.entity.SummonedEntity;
import net.spell_engine.internals.target.EntityRelation;
import net.spell_engine.internals.target.EntityRelations;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = EntityRelations.class, remap = false)
public abstract class EntityRelationsMixin {

    @Inject(method = "getRelation", at = @At("HEAD"), cancellable = true, remap = false)
    private static void pre_getRelation_mobCaster(LivingEntity attacker, Entity target, CallbackInfoReturnable<EntityRelation> cir) {
        if (!(attacker instanceof Mob mob) || attacker instanceof SummonedEntity) {
            return;
        }
        if (!BetterMobCombat.getServerConfig().mob_weapon_spells || BetterMobCombat.getServerConfigHelper().isBlacklistedForSpells(mob)) {
            return;
        }
        if (attacker == target) {
            cir.setReturnValue(EntityRelation.ALLY);
            return;
        }
        TargetHelper.Relation relation = MobTargetHelper.getRelation(attacker, target);
        EntityRelation result;
        switch (relation) {
            case FRIENDLY -> result = EntityRelation.ALLY;
            case NEUTRAL -> result = EntityRelation.FRIENDLY;
            default -> result = EntityRelation.HOSTILE;
        }
        cir.setReturnValue(result);
    }
}
