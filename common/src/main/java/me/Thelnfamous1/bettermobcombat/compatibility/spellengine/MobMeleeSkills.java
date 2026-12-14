package me.Thelnfamous1.bettermobcombat.compatibility.spellengine;

import me.Thelnfamous1.bettermobcombat.Constants;
import me.Thelnfamous1.bettermobcombat.api.MobSpellAnimation;
import me.Thelnfamous1.bettermobcombat.logic.MobAttackHelper;
import me.Thelnfamous1.bettermobcombat.logic.MobTargetFinder;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;
import net.spell_engine.api.spell.Spell;
import net.spell_engine.internals.SpellExecution;
import net.spell_engine.internals.SpellParameters;
import net.spell_engine.internals.delivery.melee.OrientedBoundingBox;
import net.spell_engine.internals.impact.SpellImpacts;
import net.spell_engine.internals.target.EntityRelations;
import net.spell_engine.internals.target.SpellIntents;
import net.spell_engine.internals.target.SpellTarget;
import net.spell_engine.utils.AnimationHelper;
import net.spell_engine.utils.SoundHelper;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;

/**
 * Melee skills of weapons (smash, thrust, swipe, flurry...), the spells with a MELEE delivery.
 * <p>
 * Spell Engine runs these on the client of the player: the client finds the targets and the server lands the hits with the
 * player's own attack. A mob has no such client, so the same attacks are run here on the server instead, timed from the
 * attack data like Spell Engine does, with the targets found by Better Mob Combat's own hitbox logic and the hits landed with the
 * mob's own attack. Targets are filtered by Better Mob Combat's target relations (see EntityRelationsMixin).
 */
public class MobMeleeSkills {
    private static final ResourceLocation DAMAGE_MODIFIER_ID = Constants.id("spell_melee_damage");

    private record Scheduled(int[] ticks, Runnable action) {
    }

    private final Mob mob;
    private final List<Scheduled> scheduled = new ArrayList<>();
    /** The melee skill that is hitting right now, so that what its hits trigger knows about it */
    @Nullable
    private Holder<Spell> activeSkill;

    public MobMeleeSkills(Mob mob) {
        this.mob = mob;
    }

    @Nullable
    public Holder<Spell> activeSkill() {
        return this.activeSkill;
    }

    public boolean isBusy() {
        return !this.scheduled.isEmpty();
    }

    public void clear() {
        this.scheduled.clear();
    }

    public void tick() {
        if (this.scheduled.isEmpty()) {
            return;
        }
        if (!this.mob.isAlive()) {
            this.clear();
            return;
        }
        List<Runnable> due = new ArrayList<>();
        for (Iterator<Scheduled> iterator = this.scheduled.iterator(); iterator.hasNext(); ) {
            Scheduled entry = iterator.next();
            if (--entry.ticks()[0] <= 0) {
                due.add(entry.action());
                iterator.remove();
            }
        }
        due.forEach(Runnable::run);
    }

    private void schedule(int ticks, Runnable action) {
        this.scheduled.add(new Scheduled(new int[]{Math.max(ticks, 1)}, action));
    }

    /**
     * Schedules the given attacks of a melee skill one after the other, the way the player's attacks of the skill play out.
     */
    public void start(Holder<Spell> entry, List<Spell.Delivery.Melee.Attack> attacks, @Nullable LivingEntity intended) {
        float cooldownTicks = MobAttackHelper.getAttackCooldownTicksCapped(this.mob);
        int offset = 0;
        for (Spell.Delivery.Melee.Attack attack : attacks) {
            float speed = Math.max(attack.attack_speed_multiplier, 0.1F);
            float duration = attack.duration > 0 ? attack.duration : Math.max(cooldownTicks * (1.0F / speed), 1.0F);
            int hitDelay = Math.round(duration * attack.delay);
            int strikeGap = Math.max(Math.round(duration * attack.additional_strike_delay), 1);
            Set<Entity> alreadyHit = new HashSet<>();
            this.schedule(offset, () -> this.begin(attack, speed));
            for (int i = 0; i <= attack.additional_strikes; i++) {
                this.schedule(offset + hitDelay + i * strikeGap, () -> this.strike(entry, attack, alreadyHit, intended));
            }
            offset += Math.max(Math.round(duration), 1);
        }
    }

    /**
     * The attack starts: animation, swing sound and the lunge some skills have
     */
    private void begin(Spell.Delivery.Melee.Attack attack, float speed) {
        if (!this.mob.isAlive()) {
            return;
        }
        if (attack.animation != null) {
            MobSpellCaster.sendAnimation(this.mob, MobSpellAnimation.RELEASE, AnimationHelper.getAnimationId(this.mob, attack.animation), attack.animation.speed * speed);
        }
        if (attack.swing_sound != null) {
            SoundHelper.playSound(this.mob.level(), this.mob, attack.swing_sound);
        }
        if (attack.forward_momentum != 0.0F && (this.mob.onGround() || attack.allow_momentum_airborne)) {
            // Spell Engine's momentum is made for players, this approximates the same lunge for a mob
            Vec3 look = Vec3.directionFromRotation(0.0F, this.mob.getYRot());
            double push = attack.forward_momentum * 0.75;
            this.mob.setDeltaMovement(this.mob.getDeltaMovement().add(look.x * push, 0.0, look.z * push));
        }
    }

    private void strike(Holder<Spell> entry, Spell.Delivery.Melee.Attack attack, Set<Entity> alreadyHit, @Nullable LivingEntity intended) {
        if (!this.mob.isAlive()) {
            return;
        }
        Spell spell = entry.value();
        float range = SpellParameters.getRange(this.mob, entry) + Math.max(attack.forward_momentum, 0.0F);
        var focusMode = SpellIntents.focusMode(spell);
        List<Entity> found = this.findTargets(attack.hitbox, range, intended);
        List<Entity> hit = new ArrayList<>();
        AttributeInstance damage = this.mob.getAttribute(Attributes.ATTACK_DAMAGE);
        AttributeModifier modifier = null;
        if (damage != null && attack.damage_bonus != 0.0F) {
            modifier = new AttributeModifier(DAMAGE_MODIFIER_ID, attack.damage_bonus, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
            damage.addTransientModifier(modifier);
        }
        int impactSounds = attack.impact_sound_cap > 0 ? attack.impact_sound_cap : 999;
        try {
            for (Entity target : found) {
                if (!target.isAttackable() || (!attack.additional_hits_on_same_target && alreadyHit.contains(target))) {
                    continue;
                }
                if (!EntityRelations.actionAllowed(focusMode, SpellTarget.Intent.HARMFUL, this.mob, target)) {
                    continue;
                }
                double reach = (range + Math.max(target.getBbWidth(), target.getBbHeight())) * 1.2;
                if (this.mob.distanceToSqr(target) > reach * reach) {
                    continue;
                }
                if (damage != null) {
                    int invulnerableTime = target.invulnerableTime;
                    target.invulnerableTime = 0;
                    this.activeSkill = entry;
                    try {
                        this.mob.doHurtTarget(target);
                    } finally {
                        this.activeSkill = null;
                    }
                    target.invulnerableTime = invulnerableTime;
                }
                if (attack.impact_sound != null && impactSounds > 0) {
                    SoundHelper.playSound(target.level(), target, attack.impact_sound);
                    impactSounds--;
                }
                alreadyHit.add(target);
                hit.add(target);
            }
        } finally {
            if (modifier != null) {
                damage.removeModifier(DAMAGE_MODIFIER_ID);
            }
        }
        if (!hit.isEmpty() && spell.impacts != null && !spell.impacts.isEmpty()) {
            var context = new SpellExecution.ImpactContext().position(this.mob.position()).charge(1.0F);
            SpellImpacts.meleeImpact(this.mob, hit, entry, context);
        }
    }

    private List<Entity> findTargets(Spell.Delivery.Melee.HitBox hitbox, float range, @Nullable LivingEntity intended) {
        Vec3 origin = MobTargetFinder.getInitialTracingPoint(this.mob);
        List<Entity> entities = MobTargetFinder.getInitialTargets(this.mob, intended, range);
        Vec3 size = new Vec3(hitbox.width * range, hitbox.height * range, hitbox.length * range);
        float[] rotation = me.Thelnfamous1.bettermobcombat.logic.MobCombatHelper.getAttackRotation(this.mob, intended);
        OrientedBoundingBox box = new OrientedBoundingBox(origin, size, rotation[0], rotation[1], hitbox.roll);
        if (hitbox.arc <= 180.0) {
            box = box.offsetAlongAxisZ(size.z / 2.0);
        }
        box.updateVertex();
        List<Entity> inBox = new ArrayList<>();
        for (Entity entity : entities) {
            if (box.intersects(entity.getBoundingBox().inflate(entity.getPickRadius())) || box.contains(entity.getBoundingBox().getCenter())) {
                inBox.add(entity);
            }
        }
        if (hitbox.arc > 0.0) {
            inBox = new MobTargetFinder.RadialFilter(origin, box.axisZ, range, hitbox.arc).filter(inBox, this.mob);
        }
        return inBox;
    }
}
