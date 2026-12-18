package me.Thelnfamous1.bettermobcombat.mixin.compat.spellengine;

import me.Thelnfamous1.bettermobcombat.BetterMobCombat;
import me.Thelnfamous1.bettermobcombat.api.MobSpellCasting;
import me.Thelnfamous1.bettermobcombat.compatibility.spellengine.MobSpellCaster;
import me.Thelnfamous1.bettermobcombat.compatibility.spellengine.MobSpellEvents;
import me.Thelnfamous1.bettermobcombat.compatibility.spellengine.client.MobSpellPresentation;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.Level;
import net.spell_engine.api.spell.Spell;
import net.spell_engine.api.spell.registry.SpellRegistry;
import net.spell_engine.internals.casting.SpellCast;
import net.spell_engine.internals.casting.SpellCaster;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Mob.class)
public abstract class MobMixin_SpellCaster extends LivingEntity implements SpellCaster.Entity, MobSpellCasting, MobSpellEvents {

    // Server
    @Unique
    @Nullable
    private MobSpellCaster bettermobcombat$spellCaster;
    // Client
    @Unique
    @Nullable
    private SpellCast.Process bettermobcombat$clientProcess;
    @Unique
    @Nullable
    private MobSpellPresentation bettermobcombat$presentation;

    protected MobMixin_SpellCaster(EntityType<? extends Mob> $$0, Level $$1) {
        super($$0, $$1);
    }

    @Inject(method = "tick", at = @At("HEAD"))
    private void pre_tick_spellCaster(CallbackInfo ci) {
        // Before the AI of the tick, which is when the mob starts its weapon attack: melee skills take the place of weapon attacks
        MobSpellCaster caster = this.bettermobcombat$spellCaster;
        if (caster != null && !this.level().isClientSide && BetterMobCombat.getServerConfig().mob_weapon_spells) {
            caster.tickBeforeAi();
        }
    }

    @Inject(method = "serverAiStep", at = @At("TAIL"))
    private void post_serverAiStep_spellDirectionLock(CallbackInfo ci) {
        MobSpellCaster caster = this.bettermobcombat$spellCaster;
        if (caster != null) {
            caster.enforceRotationLock();
        }
    }

    @Inject(method = "tick", at = @At("TAIL"))
    private void post_tick_spellCaster(CallbackInfo ci) {
        if (this.level().isClientSide) {
            this.bettermobcombat$tickClient();
        } else {
            this.bettermobcombat$tickServer();
        }
    }

    @Inject(method = "doHurtTarget", at = @At("RETURN"))
    private void post_doHurtTarget_spellTriggers(Entity target, CallbackInfoReturnable<Boolean> cir) {
        if (cir.getReturnValueZ() && !this.level().isClientSide) {
            MobSpellCaster caster = this.bettermobcombat$casterForEvents();
            if (caster != null) {
                caster.onMeleeImpact(target);
            }
        }
    }

    @Unique
    @Nullable
    private MobSpellCaster bettermobcombat$casterForEvents() {
        Mob self = (Mob) (Object) this;
        if (this.bettermobcombat$spellCaster == null) {
            if (!BetterMobCombat.getServerConfig().mob_weapon_spells
                    || BetterMobCombat.getServerConfigHelper().isBlacklistedForSpells(self)
                    || !MobSpellCaster.hasSpellWeapon(self)) {
                return null;
            }
            this.bettermobcombat$spellCaster = new MobSpellCaster(self);
        }
        return this.bettermobcombat$spellCaster;
    }

    @Unique
    private void bettermobcombat$tickServer() {
        Mob self = (Mob) (Object) this;
        MobSpellCaster caster = this.bettermobcombat$spellCaster;
        if (!BetterMobCombat.getServerConfig().mob_weapon_spells) {
            if (caster != null) {
                caster.cancelCast();
            }
            return;
        }
        if (caster == null) {
            int interval = Math.max(BetterMobCombat.getServerConfig().mob_spell_check_interval, 1);
            if ((this.tickCount + this.getId()) % interval != 0
                    || BetterMobCombat.getServerConfigHelper().isBlacklistedForSpells(self)
                    || !MobSpellCaster.hasSpellWeapon(self)) {
                return;
            }
            caster = new MobSpellCaster(self);
            this.bettermobcombat$spellCaster = caster;
        }
        caster.tick();
        caster.enforceRotationLock();
    }

    @Unique
    private void bettermobcombat$tickClient() {
        if (this.bettermobcombat$clientProcess == null && this.bettermobcombat$presentation == null) {
            return;
        }
        MobSpellPresentation presentation = this.bettermobcombat$presentation;
        if (presentation == null) {
            presentation = new MobSpellPresentation();
            this.bettermobcombat$presentation = presentation;
        }
        presentation.tick((Mob) (Object) this, this.bettermobcombat$clientProcess);
        if (this.bettermobcombat$clientProcess == null && presentation.isIdle()) {
            this.bettermobcombat$presentation = null;
        }
    }

    // MobSpellCasting

    @Override
    public boolean bettermobcombat$isCastingSpell() {
        if (this.level().isClientSide) {
            return this.bettermobcombat$clientProcess != null;
        }
        return this.bettermobcombat$spellCaster != null && this.bettermobcombat$spellCaster.isBusy();
    }

    @Override
    public boolean bettermobcombat$isHoldingForSpell() {
        return !this.level().isClientSide && this.bettermobcombat$spellCaster != null && this.bettermobcombat$spellCaster.isHolding();
    }

    @Override
    public void bettermobcombat$setClientSpellProcess(String spellId, float speed, int length) {
        if (spellId == null || spellId.isEmpty()) {
            this.bettermobcombat$clientProcess = null;
            return;
        }
        var entry = SpellRegistry.from(this.level()).getHolder(ResourceLocation.parse(spellId)).orElse(null);
        if (entry == null) {
            this.bettermobcombat$clientProcess = null;
            return;
        }
        this.bettermobcombat$clientProcess = new SpellCast.Process((LivingEntity) this, entry, null, speed, length, this.level().getGameTime());
    }

    // MobSpellEvents

    @Override
    public void bettermobcombat$onSpellImpact(Holder<Spell> spell, Spell.Impact impact, Entity target) {
        MobSpellCaster caster = this.bettermobcombat$casterForEvents();
        if (caster != null) {
            caster.onSpellImpact(spell, impact, target);
        }
    }

    @Override
    public void bettermobcombat$onDamageTaken(DamageSource source, float amount) {
        MobSpellCaster caster = this.bettermobcombat$casterForEvents();
        if (caster != null) {
            caster.onDamageTaken(source, amount);
        }
    }

    // SpellCaster.Entity

    @Override
    public SpellCast.Process getSpellCastProcess() {
        if (this.level().isClientSide) {
            return this.bettermobcombat$clientProcess;
        }
        return this.bettermobcombat$spellCaster != null ? this.bettermobcombat$spellCaster.getProcess() : null;
    }
}
