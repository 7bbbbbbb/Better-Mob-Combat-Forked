package me.Thelnfamous1.bettermobcombat.compatibility.spellengine;

import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.spell_engine.api.spell.Spell;
import net.spell_engine.api.spell.container.SpellContainerHelper;
import net.spell_engine.api.spell.registry.SpellRegistry;
import net.spell_engine.internals.target.SpellTarget;
import net.spell_engine.utils.PatternMatching;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public class MobSpellTriggers {
    public static class Event {
        public final Spell.Trigger.Type type;
        public final Mob mob;
        @Nullable
        public final Entity aoeSource;
        @Nullable
        public final Entity target;
        @Nullable
        public Holder<Spell> spell;
        @Nullable
        public Spell.Impact impact;
        @Nullable
        public DamageSource damageSource;
        public float damageAmount = 0;
        public boolean damageFatal = false;
        public boolean offHandMelee = false;
        public boolean comboMelee = false;

        public Event(Spell.Trigger.Type type, Mob mob, @Nullable Entity aoeSource, @Nullable Entity target) {
            this.type = type;
            this.mob = mob;
            this.aoeSource = aoeSource;
            this.target = target;
        }

        private Entity entityFromSelector(Spell.Trigger.TargetSelector selector) {
            return switch (selector) {
                case CASTER -> this.mob;
                case AOE_SOURCE -> this.aoeSource;
                case TARGET -> this.target;
            };
        }

        public Entity target(Spell.Trigger trigger) {
            if (trigger.target_override != null) {
                return this.entityFromSelector(trigger.target_override);
            }
            return firstNonNull(this.target, this.aoeSource, this.mob);
        }

        private static Entity firstNonNull(Entity... entities) {
            for (Entity entity : entities) {
                if (entity != null) {
                    return entity;
                }
            }
            return null;
        }
    }

    private final MobSpellCaster caster;
    private final Mob mob;
    private long countTick = -1;
    private final Map<ResourceLocation, Integer> perTickCounts = new HashMap<>();
    private long onceTick = -1;
    private final Set<String> onceThisTick = new HashSet<>();

    public MobSpellTriggers(MobSpellCaster caster, Mob mob) {
        this.caster = caster;
        this.mob = mob;
    }

    public void onMeleeImpact(Entity target, @Nullable Holder<Spell> activeMeleeSkill, boolean combo) {
        var event = new Event(Spell.Trigger.Type.MELEE_IMPACT, this.mob, target, target);
        event.spell = activeMeleeSkill;
        event.comboMelee = combo;
        event.damageSource = this.mob.damageSources().mobAttack(this.mob);
        event.damageAmount = this.mob.getAttributes().hasAttribute(Attributes.ATTACK_DAMAGE) ? (float) this.mob.getAttributeValue(Attributes.ATTACK_DAMAGE) : 0.0F;
        this.fire(event);
    }

    public void onSpellCast(Holder<Spell> spell, List<Entity> targets) {
        Entity first = targets.isEmpty() ? null : targets.get(0);
        var event = new Event(Spell.Trigger.Type.SPELL_CAST, this.mob, this.mob, first != null ? first : this.mob);
        event.spell = spell;
        this.fire(event);
    }

    public void onSpellImpact(Holder<Spell> spell, Spell.Impact impact, Entity target) {
        if (this.onceOnly("any:" + spell.getRegisteredName() + ":" + target.getId())) {
            var any = new Event(Spell.Trigger.Type.SPELL_IMPACT_ANY, this.mob, target, target);
            any.spell = spell;
            this.fire(any);
        }
        var specific = new Event(Spell.Trigger.Type.SPELL_IMPACT_SPECIFIC, this.mob, target, target);
        specific.spell = spell;
        specific.impact = impact;
        this.fire(specific);
    }

    public void onDamageTaken(DamageSource source, float amount) {
        Entity attacker = source.getEntity();
        if (attacker == null) {
            return; // No event without an attacker (environmental damage)
        }
        var event = new Event(Spell.Trigger.Type.DAMAGE_TAKEN, this.mob, attacker, attacker);
        event.damageSource = source;
        event.damageAmount = amount;
        event.damageFatal = amount >= this.mob.getHealth();
        this.fire(event);
    }

    private boolean onceOnly(String key) {
        long time = this.mob.level().getGameTime();
        if (time != this.onceTick) {
            this.onceTick = time;
            this.onceThisTick.clear();
        }
        return this.onceThisTick.add(key);
    }

    private void fire(Event event) {
        if (event.mob.level().isClientSide) {
            return;
        }
        for (Holder<Spell> entry : this.passiveSpells()) {
            Spell spell = entry.value();
            if (spell.passive == null || this.caster.isOnCooldown(entry)) {
                continue;
            }
            for (Spell.Trigger trigger : spell.passive.triggers) {
                if (this.evaluate(entry, trigger, event)) {
                    this.caster.fireTriggeredSpell(entry, trigger, event);
                    break;
                }
            }
        }
    }

    private List<Holder<Spell>> passiveSpells() {
        var passives = new java.util.ArrayList<Holder<Spell>>();
        var registry = SpellRegistry.from(this.mob.level());
        for (ItemStack stack : new ItemStack[]{this.mob.getMainHandItem(), this.mob.getOffhandItem()}) {
            if (stack.isEmpty()) {
                continue;
            }
            var container = SpellContainerHelper.containerFromItemStack(stack);
            if (container == null || !container.isValid()) {
                continue;
            }
            for (String id : container.spell_ids()) {
                var entry = registry.getHolder(ResourceLocation.parse(id)).orElse(null);
                if (entry != null && entry.value().passive != null && !passives.contains(entry)) {
                    passives.add(entry);
                }
            }
        }
        return passives;
    }

    private boolean evaluate(Holder<Spell> spellEntry, Spell.Trigger trigger, Event event) {
        if (trigger.type != event.type) {
            return false;
        }
        if (trigger.stage != Spell.Trigger.Stage.POST) {
            return false;
        }
        switch (trigger.type) {
            case MELEE_IMPACT, SPELL_CAST, SPELL_IMPACT_ANY, SPELL_IMPACT_SPECIFIC, DAMAGE_TAKEN -> {
            }
            default -> {
                return false;
            }
        }
        ResourceLocation spellId = spellEntry.unwrapKey().map(key -> key.location()).orElse(null);
        if (spellId == null) {
            return false;
        }
        long time = this.mob.level().getGameTime();
        if (time != this.countTick) {
            this.countTick = time;
            this.perTickCounts.clear();
        }
        int triggerCount = 0;
        if (trigger.cap_per_tick > 0) {
            triggerCount = this.perTickCounts.getOrDefault(spellId, 0);
            if (triggerCount >= trigger.cap_per_tick) {
                return false;
            }
            triggerCount += 1;
        }
        if (trigger.chance < 1 && this.mob.getRandom().nextFloat() > trigger.chance) {
            return false;
        }
        if (trigger.caster_conditions != null) {
            for (var condition : trigger.caster_conditions) {
                if (!SpellTarget.evaluate(event.mob, event.target, condition)) {
                    return false;
                }
            }
        }
        if (event.target != null && trigger.target_conditions != null) {
            for (var condition : trigger.target_conditions) {
                if (!SpellTarget.evaluate(event.target, event.mob, condition)) {
                    return false;
                }
            }
        }
        if (trigger.equipment_condition != null) {
            var container = SpellContainerHelper.containerFromItemStack(this.mob.getItemBySlot(trigger.equipment_condition));
            if (container == null || !container.contains(spellId)) {
                return false;
            }
        }
        if (trigger.weapon_condition != null) {
            ItemStack weapon = (event.type == Spell.Trigger.Type.MELEE_IMPACT && event.offHandMelee) ? this.mob.getOffhandItem() : this.mob.getMainHandItem();
            if (weapon.isEmpty() || !PatternMatching.matches(weapon.getItem().builtInRegistryHolder(), Registries.ITEM, trigger.weapon_condition)) {
                return false;
            }
        }

        boolean result;
        switch (trigger.type) {
            case SPELL_CAST, SPELL_IMPACT_ANY -> result = evaluateSpell(event.spell, trigger.spell) && evaluateDamage(trigger.damage, event);
            case SPELL_IMPACT_SPECIFIC -> result = evaluateSpell(event.spell, trigger.spell)
                    && evaluateImpact(event.impact, trigger.impact)
                    && evaluateDamage(trigger.damage, event);
            case MELEE_IMPACT -> result = evaluateSpell(event.spell, trigger.spell)
                    && evaluateMelee(event, trigger.melee)
                    && evaluateDamage(trigger.damage, event);
            case DAMAGE_TAKEN -> result = evaluateImpact(null, trigger.impact) && evaluateDamage(trigger.damage, event);
            default -> result = false;
        }
        if (result && triggerCount > 0) {
            this.perTickCounts.put(spellId, triggerCount);
        }
        return result;
    }

    private static boolean evaluateSpell(@Nullable Holder<Spell> spellEntry, @Nullable Spell.Trigger.SpellCondition condition) {
        if (condition == null) {
            return true;
        }
        if (spellEntry == null) {
            return false;
        }
        Spell spell = spellEntry.value();
        if (condition.school != null
                && !PatternMatching.regexMatches(spell.school.id.toString(), condition.school.toLowerCase(Locale.ROOT))) {
            return false;
        }
        if (condition.id != null && !PatternMatching.matches(spellEntry, SpellRegistry.KEY, condition.id)) {
            return false;
        }
        if (condition.archetype != null && condition.archetype != spell.school.archetype) {
            return false;
        }
        if (condition.type != null && condition.type != spell.type) {
            return false;
        }
        if (condition.cooldown_min > 0) {
            if (spell.cost.cooldown == null || spell.cost.cooldown.duration < condition.cooldown_min) {
                return false;
            }
        }
        return true;
    }

    private static boolean evaluateImpact(@Nullable Spell.Impact impact, @Nullable Spell.Trigger.ImpactCondition condition) {
        if (condition == null) {
            return true;
        }
        if (impact == null) {
            return false;
        }
        if (condition.impact_type != null
                && !PatternMatching.regexMatches(condition.impact_type.toLowerCase(Locale.ROOT), impact.action.type.toString().toLowerCase(Locale.ROOT))) {
            return false;
        }
        // Critical hits are not known for mobs
        return condition.critical == null || !condition.critical;
    }

    private static boolean evaluateDamage(@Nullable Spell.Trigger.DamageCondition condition, Event event) {
        if (condition == null) {
            return true;
        }
        if (condition.damage_type != null && event.damageSource != null
                && !PatternMatching.matches(event.damageSource.typeHolder(), Registries.DAMAGE_TYPE, condition.damage_type)) {
            return false;
        }
        if (condition.amount_min != null && event.damageAmount < condition.amount_min) {
            return false;
        }
        if (condition.amount_max != null && event.damageAmount > condition.amount_max) {
            return false;
        }
        return condition.fatal == null || event.damageFatal == condition.fatal;
    }

    private static boolean evaluateMelee(Event event, @Nullable Spell.Trigger.MeleeCondition condition) {
        if (condition == null) {
            return true;
        }
        if (condition.critical != null && condition.critical) {
            return false;
        }
        if (condition.is_combo != null && event.comboMelee != condition.is_combo) {
            return false;
        }
        return condition.is_offhand == null || event.offHandMelee == condition.is_offhand;
    }

    public static SpellTarget.SearchResult triggerTargets(Mob mob, Holder<Spell> entry, Spell.Trigger trigger, Event event) {
        Spell spell = entry.value();
        if (spell.target.type == Spell.Target.Type.FROM_TRIGGER) {
            Entity target = event.target(trigger);
            return SpellTarget.SearchResult.of(List.of(target));
        }
        return SpellTarget.findTargets(mob, entry, SpellTarget.SearchResult.empty(), true);
    }
}
