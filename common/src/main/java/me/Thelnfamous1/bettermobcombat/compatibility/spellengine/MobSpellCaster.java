package me.Thelnfamous1.bettermobcombat.compatibility.spellengine;

import me.Thelnfamous1.bettermobcombat.BetterMobCombat;
import me.Thelnfamous1.bettermobcombat.Constants;
import me.Thelnfamous1.bettermobcombat.api.MobAttackWindup;
import me.Thelnfamous1.bettermobcombat.api.MobSpellAnimation;
import me.Thelnfamous1.bettermobcombat.logic.MobAttackHelper;
import me.Thelnfamous1.bettermobcombat.logic.MobCombatHelper;
import me.Thelnfamous1.bettermobcombat.logic.MobTargetHelper;
import me.Thelnfamous1.bettermobcombat.network.PacketHandler;
import me.Thelnfamous1.bettermobcombat.network.S2CSpellAnimation;
import me.Thelnfamous1.bettermobcombat.network.S2CSpellProcess;
import net.bettercombat.logic.PlayerAttackProperties;
import net.bettercombat.logic.TargetHelper;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.spell_engine.api.effect.EntityActionsAllowed;
import net.spell_engine.api.spell.Spell;
import net.spell_engine.api.spell.SpellDataComponents;
import net.spell_engine.api.spell.container.SpellChoice;
import net.spell_engine.api.spell.container.SpellContainerHelper;
import net.spell_engine.api.spell.fx.Sound;
import net.spell_engine.api.spell.registry.SpellRegistry;
import net.spell_engine.fx.ReleaseFx;
import net.spell_engine.internals.SpellExecution;
import net.spell_engine.internals.SpellModifiers;
import net.spell_engine.internals.SpellParameters;
import net.spell_engine.internals.casting.SpellCast;
import net.spell_engine.internals.cost.SpellCooldownManager;
import net.spell_engine.internals.delivery.SpellDelivery;
import net.spell_engine.internals.target.SpellIntents;
import net.spell_engine.internals.target.SpellTarget;
import net.spell_engine.spellbinding.spellchoice.SpellChoices;
import net.spell_engine.utils.AnimationHelper;
import net.spell_engine.utils.SoundHelper;
import net.spell_engine.utils.WorldScheduler;
import net.spell_power.api.SpellPower;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public class MobSpellCaster {
    private final Mob mob;
    public final SpellCooldownManager cooldowns;
    private final MobMeleeSkills meleeSkills;
    private final MobSpellTriggers triggers;

    private int ticksSinceCheck = 0;
    private boolean disabled = false;
    private boolean meleeWasBusy = false;

    // cast in progress
    @Nullable
    private Holder<Spell> castSpell;
    @Nullable
    private SpellCast.Process process;
    @Nullable
    private LivingEntity castTarget;
    @Nullable
    private LivingEntity beneficiary;
    private int castTicks;
    private int castDuration;
    private boolean channeled;
    private boolean charged;
    private boolean mobile;
    private int channelTickIndex;
    // an instant cast spell that is waiting to go off
    private boolean windingUp;

    // hand items are swapped while a spell of the offhand weapon is cast
    private boolean handsSwapped = false;
    private int handsSwapGrace = 0;
    private static final int HANDS_SWAP_GRACE_TICKS = 10;
    private static final int HANDS_SWAP_SETTLE_TICKS = 2;
    @Nullable
    private Plan pendingPlan;
    private int pendingTicks;

    private boolean rotationLocked = false;
    private int rotationLockGrace = 0;
    private float lockedYaw;
    private float lockedPitch;

    private static final double MOBILE_MELEE_REACH = 2.5;
    private static final float STRAIGHT_LUNGE_MOMENTUM = 1.0F;
    private static final int ROTATION_LOCK_GRACE_TICKS = 10;
    private static final double MELEE_SKILL_REACH = 1.5;
    private static final ResourceLocation CUE_SOUND = ResourceLocation.fromNamespaceAndPath("spell_engine", "signal_instant_cast");
    private static final float CUE_SOUND_VOLUME = 0.4F;

    private record Plan(Holder<Spell> entry, @Nullable LivingEntity castTarget, @Nullable LivingEntity beneficiary) {
    }

    public MobSpellCaster(Mob mob) {
        this.mob = mob;
        this.cooldowns = new SpellCooldownManager(mob);
        this.meleeSkills = new MobMeleeSkills(mob);
        this.triggers = new MobSpellTriggers(this, mob);
    }

    public static boolean hasSpellWeapon(Mob mob) {
        return hasSpells(mob.getMainHandItem()) || hasSpells(mob.getOffhandItem());
    }

    private static boolean hasSpells(ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        }
        if (SpellChoices.from(stack) != null) {
            return true;
        }
        var container = SpellContainerHelper.containerFromItemStack(stack);
        return container != null && container.isValid() && !container.spell_ids().isEmpty();
    }

    public boolean isCasting() {
        return this.castSpell != null;
    }

    public boolean isBusy() {
        return this.castSpell != null || this.pendingPlan != null || this.meleeSkills.isBusy();
    }

    public boolean isHolding() {
        return this.castSpell != null && !this.mobile;
    }

    @Nullable
    public SpellCast.Process getProcess() {
        return this.process;
    }

    public void tick() {
        if (this.disabled) {
            return;
        }
        try {
            this.cooldowns.tickUpdate();
            this.meleeSkills.tick();
            boolean meleeBusy = this.meleeSkills.isBusy();
            if (this.meleeWasBusy && !meleeBusy) {
                this.applyAttackCooldown();
            }
            this.meleeWasBusy = meleeBusy;
            this.tickRotationLock();
            this.tickHandsSwap();
            if (this.isCasting()) {
                this.tickCast();
            } else if (this.pendingPlan != null) {
                this.tickPending();
            } else {
                this.tickConsider();
            }
        } catch (Throwable t) {
            // Spell Engine / Spell Power internals can differ between versions, never let a mob take the server down
            this.disabled = true;
            this.cancelCast();
            this.meleeSkills.clear();
            Constants.LOG.error("Spell casting failed for {} and has been disabled for it", this.mob, t);
        }
    }

    // hand swap
    private boolean needsHandsSwap(Holder<Spell> entry) {
        if (this.spellsOf(MobCombatHelper.getDirectMainhand(this.mob), false).contains(entry)) {
            return false;
        }
        return this.spellsOf(MobCombatHelper.getDirectOffhand(this.mob), true).contains(entry);
    }

    private void startCast(Plan plan) {
        if (this.needsHandsSwap(plan.entry())) {
            this.swapHands();
            this.handsSwapped = true;
            this.handsSwapGrace = HANDS_SWAP_GRACE_TICKS;
            this.pendingPlan = plan;
            this.pendingTicks = HANDS_SWAP_SETTLE_TICKS;
        } else {
            this.beginCast(plan);
        }
    }

    private void tickPending() {
        Plan plan = this.pendingPlan;
        LivingEntity target = plan.castTarget();
        if (!this.mob.isAlive() || !this.canAct() || (target != null && !target.isAlive())) {
            // The items are swapped back by tickHandsSwap
            this.pendingPlan = null;
            return;
        }
        if (--this.pendingTicks <= 0) {
            this.pendingPlan = null;
            this.beginCast(plan);
        }
    }

    private void tickHandsSwap() {
        if (!this.handsSwapped) {
            return;
        }
        if (!this.mob.isAlive()) {
            this.handsSwapped = false;
        } else if (this.isBusy()) {
            this.handsSwapGrace = HANDS_SWAP_GRACE_TICKS;
        } else if (--this.handsSwapGrace <= 0) {
            this.swapHands();
            this.handsSwapped = false;
        }
    }

    private void swapHands() {
        ItemStack main = MobCombatHelper.getDirectMainhand(this.mob);
        ItemStack off = MobCombatHelper.getDirectOffhand(this.mob);
        this.mob.setItemSlot(EquipmentSlot.MAINHAND, off);
        this.mob.setItemSlot(EquipmentSlot.OFFHAND, main);
    }

    // direction lock
    private void tickRotationLock() {
        if (!this.rotationLocked) {
            return;
        }
        if (this.isBusy()) {
            this.rotationLockGrace = ROTATION_LOCK_GRACE_TICKS;
        } else if (--this.rotationLockGrace <= 0 || !this.mob.isAlive()) {
            this.rotationLocked = false;
        }
    }

    public void enforceRotationLock() {
        if (!this.rotationLocked || !this.mob.isAlive()) {
            return;
        }
        this.mob.setYRot(this.lockedYaw);
        this.mob.setYHeadRot(this.lockedYaw);
        this.mob.setYBodyRot(this.lockedYaw);
        this.mob.setXRot(this.lockedPitch);
    }

    // cast task
    public void tickBeforeAi() {
        if (this.disabled || this.isBusy()) {
            return;
        }
        MobAttackWindup attack = (MobAttackWindup) this.mob;
        if (attack.bettermobcombat$getAttackCooldown() > 0 || attack.bettermobcombat$isAttackCommitted() || attack.isWeaponSwingInProgress()) {
            return;
        }
        LivingEntity target = this.mob.getTarget();
        if (target == null || !target.isAlive() || !this.canCastNow()) {
            return;
        }
        try {
            var config = BetterMobCombat.getServerConfig();
            if (config.mob_spell_cast_chance < 1.0F && this.mob.getRandom().nextFloat() >= config.mob_spell_cast_chance) {
                return;
            }
            this.chooseSpellsRandomly();
            List<Plan> skills = new ArrayList<>();
            double range;
            for (var entry : this.allSpells()) {
                Spell spell = entry.value();
                if (!isMelee(spell) || !this.isCastable(entry)) {
                    continue;
                }
                range = SpellParameters.getRange(this.mob, entry) * this.mob.getScale();
                this.planOffense(skills, entry, spell, target, range);
            }
            if (!skills.isEmpty()) {
                this.startCast(skills.get(this.mob.getRandom().nextInt(skills.size())));
            }
        } catch (Throwable t) {
            this.disabled = true;
            this.cancelCast();
            Constants.LOG.error("Spell casting failed for {} and has been disabled for it", this.mob, t);
        }
    }

    private void tickConsider() {
        var config = BetterMobCombat.getServerConfig();
        if (++this.ticksSinceCheck < Math.max(config.mob_spell_check_interval, 1)) {
            return;
        }
        this.ticksSinceCheck = 0;
        if (config.mob_spell_cast_chance < 1.0F && this.mob.getRandom().nextFloat() >= config.mob_spell_cast_chance) {
            return;
        }
        if (!this.canCastNow()) {
            return;
        }
        this.chooseSpellsRandomly();
        Plan plan = this.plan();
        if (plan != null) {
            this.startCast(plan);
        }
    }

    private boolean canCastNow() {
        if (!this.mob.isAlive() || this.mob.isUsingItem() || this.mob.isNoAi()) {
            return false;
        }
        if (BetterMobCombat.getServerConfigHelper().isBlacklistedForSpells(this.mob)) {
            return false;
        }
        // Not while the items of the hands are still swapped from the last cast: they are swapped back first
        if (this.handsSwapped) {
            return false;
        }
        // Do not cast in the middle of a weapon attack or of a melee skill
        MobAttackWindup attack = (MobAttackWindup) this.mob;
        if (attack.bettermobcombat$isAttackCommitted() || attack.isWeaponSwingInProgress() || this.meleeSkills.isBusy()) {
            return false;
        }
        return this.canAct();
    }

    private boolean canAct() {
        return !(((Object) this.mob) instanceof EntityActionsAllowed.ControlledEntity controlled)
                || controlled.actionImpairing().mobs().canUseAI();
    }

    private void chooseSpellsRandomly() {
        this.chooseRandomly(this.mob.getMainHandItem());
        this.chooseRandomly(this.mob.getOffhandItem());
    }

    private void chooseRandomly(ItemStack stack) {
        if (stack.isEmpty()) {
            return;
        }
        SpellChoice choice = SpellChoices.from(stack);
        if (choice == null) {
            return;
        }
        var pool = SpellRegistry.entries(this.mob.level(), choice.pool());
        if (pool == null || pool.isEmpty()) {
            return;
        }
        var chosen = pool.get(this.mob.getRandom().nextInt(pool.size()));
        var keyOptional = chosen.unwrapKey();
        if (keyOptional.isEmpty()) {
            return;
        }
        ResourceLocation spellId = keyOptional.get().location();
        // same thing that happens to the item when a player picks the spell
        SpellContainerHelper.addSpell(this.mob.level(), spellId, stack);
        var changes = choice.applyOnChoiceFor(spellId);
        if (!changes.isEmpty()) {
            stack.applyComponents(changes);
        }
        stack.set(SpellDataComponents.SPELL_CHOICE, SpellChoice.EMPTY);
    }

    private List<Holder<Spell>> spellsOf(ItemStack stack, boolean offHand) {
        var spells = new ArrayList<Holder<Spell>>();
        if (stack.isEmpty()) {
            return spells;
        }
        var container = SpellContainerHelper.containerFromItemStack(stack);
        if (container == null || !container.isValid()) {
            return spells;
        }
        String slot = container.slot();
        if (slot != null && !slot.isEmpty() && slot.equals("off_hand") != offHand) {
            return spells;
        }
        var registry = SpellRegistry.from(this.mob.level());
        for (String id : container.spell_ids()) {
            var entry = registry.getHolder(ResourceLocation.parse(id)).orElse(null);
            if (entry != null && entry.value().active != null) {
                spells.add(entry);
            }
        }
        return spells;
    }

    private List<Holder<Spell>> allSpells() {
        var all = new ArrayList<Holder<Spell>>();
        for (var entry : this.spellsOf(this.mob.getMainHandItem(), false)) {
            if (!all.contains(entry)) {
                all.add(entry);
            }
        }
        for (var entry : this.spellsOf(this.mob.getOffhandItem(), true)) {
            if (!all.contains(entry)) {
                all.add(entry);
            }
        }
        return all;
    }

    private boolean isCastable(Holder<Spell> entry) {
        Spell spell = entry.value();
        if (spell.active == null || spell.target == null) {
            return false;
        }
        // Melee skills like thrust or flurry are attacks without impacts of their own, any other spell needs impacts to do something
        if (!isMelee(spell) && (spell.impacts == null || spell.impacts.isEmpty())) {
            return false;
        }
        if (spell.deliver != null) {
            switch (spell.deliver.type) {
                case SHOOT_ARROW, AFFECT_ARROW, STASH_EFFECT, CUSTOM -> {
                    return false;
                }
                default -> {
                }
            }
        }
        return !this.cooldowns.isCoolingDown(entry);
    }

    private static boolean isMelee(Spell spell) {
        return spell.deliver != null && spell.deliver.type == Spell.Delivery.Type.MELEE
                && spell.deliver.melee != null && spell.deliver.melee.attacks != null && !spell.deliver.melee.attacks.isEmpty();
    }

    private static boolean isMobile(Spell spell, boolean harmful) {
        if (!harmful) {
            return false;
        }
        if (spell.active.cast.type == Spell.Active.Cast.Type.CHANNEL && spell.target.type == Spell.Target.Type.AREA) {
            return true;
        }
        return isMelee(spell) && spell.deliver.melee.attacks.stream().anyMatch(attack -> attack.forward_momentum > 0.0F);
    }

    private static boolean isHarmful(Spell spell) {
        if (isMelee(spell)) {
            return true;
        }
        return spell.impacts != null && !spell.impacts.isEmpty() && SpellIntents.impactIntents(spell).contains(SpellTarget.Intent.HARMFUL);
    }

    private static boolean locksDirection(Spell spell) {
        return isMelee(spell) && spell.deliver.melee.attacks.stream().anyMatch(attack -> attack.forward_momentum >= STRAIGHT_LUNGE_MOMENTUM);
    }

    private static boolean heals(Spell spell) {
        if (spell.impacts == null) {
            return false;
        }
        return spell.impacts.stream().anyMatch(impact -> impact.action != null && impact.action.type == Spell.Impact.Action.Type.HEAL);
    }

    private static boolean isHurt(LivingEntity entity) {
        return entity.getHealth() < entity.getMaxHealth() - 1.0F;
    }

    @Nullable
    private LivingEntity findHurtAlly(double range) {
        range = Math.min(range, 32.0);
        LivingEntity best = null;
        float bestRatio = 1.0F;
        for (LivingEntity other : this.mob.level().getEntitiesOfClass(LivingEntity.class, this.mob.getBoundingBox().inflate(range))) {
            if (other == this.mob || !other.isAlive() || !isHurt(other)) {
                continue;
            }
            if (MobTargetHelper.getRelation(this.mob, other) != TargetHelper.Relation.FRIENDLY) {
                continue;
            }
            if (this.mob.distanceToSqr(other) > range * range || !this.mob.getSensing().hasLineOfSight(other)) {
                continue;
            }
            float ratio = other.getHealth() / other.getMaxHealth();
            if (ratio < bestRatio) {
                bestRatio = ratio;
                best = other;
            }
        }
        return best;
    }

    @Nullable
    private Plan plan() {
        List<Holder<Spell>> spells = this.allSpells();
        if (spells.isEmpty()) {
            return null;
        }
        LivingEntity target = this.mob.getTarget();
        if (target != null && !target.isAlive()) {
            target = null;
        }
        boolean selfHurt = isHurt(this.mob);
        List<Plan> support = new ArrayList<>();
        List<Plan> offense = new ArrayList<>();
        for (var entry : spells) {
            if (!this.isCastable(entry)) {
                continue;
            }
            Spell spell = entry.value();
            boolean harmful = isHarmful(spell);
            double range = SpellParameters.getRange(this.mob, entry) * this.mob.getScale();
            if (harmful) {
                if (target != null) {
                    this.planOffense(offense, entry, spell, target, range);
                }
            } else {
                this.planSupport(support, entry, spell, target, selfHurt, range);
            }
        }
        List<Plan> chosen = !support.isEmpty() ? support : offense;
        return chosen.isEmpty() ? null : chosen.get(this.mob.getRandom().nextInt(chosen.size()));
    }

    private void planOffense(List<Plan> plans, Holder<Spell> entry, Spell spell, LivingEntity target, double range) {
        double distanceSqr = this.mob.distanceToSqr(target);
        boolean inRange = distanceSqr <= range * range;
        boolean canSee = this.mob.getSensing().hasLineOfSight(target);
        boolean eligible;
        switch (spell.target.type) {
            case AIM, BEAM -> eligible = inRange && canSee;
            case AREA -> {
                // A mob casting on the move can start further away, it closes in while casting
                double reach = isMobile(spell, true) ? range * 3.0 : range;
                eligible = distanceSqr <= reach * reach;
            }
            case NONE -> {
                double reach = isMobile(spell, true) ? range * MOBILE_MELEE_REACH : range * MELEE_SKILL_REACH;
                eligible = isMelee(spell) && distanceSqr <= reach * reach && canSee;
            }
            default -> eligible = false;
        }
        if (eligible) {
            plans.add(new Plan(entry, target, null));
        }
    }

    private void planSupport(List<Plan> plans, Holder<Spell> entry, Spell spell, @Nullable LivingEntity target, boolean selfHurt, double range) {
        boolean heals = heals(spell);
        switch (spell.target.type) {
            case CASTER -> {
                if (heals ? selfHurt : target != null) {
                    plans.add(new Plan(entry, target, this.mob));
                }
            }
            case AIM -> {
                if (!heals) {
                    if (target != null) {
                        plans.add(new Plan(entry, target, this.mob));
                    }
                } else if (selfHurt) {
                    plans.add(new Plan(entry, target, this.mob));
                } else {
                    LivingEntity ally = this.findHurtAlly(range);
                    if (ally != null) {
                        plans.add(new Plan(entry, ally, ally));
                    }
                }
            }
            case BEAM -> {
                if (heals) {
                    LivingEntity ally = this.findHurtAlly(range);
                    if (ally != null) {
                        plans.add(new Plan(entry, ally, null));
                    }
                }
            }
            case AREA -> {
                if (!heals ? target != null : (selfHurt || this.findHurtAlly(range) != null)) {
                    plans.add(new Plan(entry, target, null));
                }
            }
            default -> {
            }
        }
    }

    // casting
    private void beginCast(Plan plan) {
        Holder<Spell> entry = plan.entry();
        Spell spell = entry.value();
        boolean harmful = isHarmful(spell);
        this.castSpell = entry;
        this.castTarget = plan.castTarget();
        this.beneficiary = plan.beneficiary();
        this.mobile = isMobile(spell, harmful);
        this.charged = spell.active.cast.type == Spell.Active.Cast.Type.CHARGE;
        this.channelTickIndex = 0;
        if (locksDirection(spell)) {
            // Aim at the target one last time, then keep this direction
            if (this.castTarget != null) {
                this.faceTarget(this.castTarget);
            }
            this.lockedYaw = this.mob.getYRot();
            this.lockedPitch = this.mob.getXRot();
            this.rotationLocked = true;
            this.rotationLockGrace = ROTATION_LOCK_GRACE_TICKS;
        } else if (!this.mobile && this.castTarget != null) {
            this.faceTarget(this.castTarget);
        }
        if (SpellParameters.isInstant(spell)) {
            int delay = BetterMobCombat.getServerConfig().mob_instant_cast_delay;
            if (delay > 0) {
                this.beginWindup(entry, delay);
            } else {
                this.release(entry);
                this.finishCast();
            }
            return;
        }
        var details = SpellParameters.getCastTimeDetails(this.mob, spell);
        this.castTicks = 0;
        this.castDuration = Math.max(1, details.length());
        this.channeled = SpellParameters.isChanneled(spell);
        long time = this.mob.level().getGameTime();
        this.process = new SpellCast.Process(this.mob, entry, null, details.speed(), details.length(), time);

        PacketHandler.sendToTracking(new S2CSpellProcess(this.mob.getId(), this.process.id().toString(), details.speed(), details.length()), this.mob);
        var animation = spell.active.cast.animation;
        if (animation != null) {
            sendAnimation(this.mob, MobSpellAnimation.CASTING, AnimationHelper.getAnimationId(this.mob, animation), details.speed() * animation.speed);
        }
        if (spell.active.cast.start_sound != null) {
            SoundHelper.playSound(this.mob.level(), this.mob, spell.active.cast.start_sound);
        }
        // Spells that are silent while being cast get the cue, so that players can hear them coming
        if (!hasSound(spell.active.cast.start_sound) && !hasSound(spell.active.cast.sound)) {
            this.playCueSound();
        }
    }

    private void beginWindup(Holder<Spell> entry, int delay) {
        Spell spell = entry.value();
        this.windingUp = true;
        this.channeled = false;
        this.castTicks = 0;
        this.castDuration = delay;

        // Tells the clients that the mob is casting, so that its weapon poses do not override the wind-up animation
        entry.unwrapKey().ifPresent(key -> PacketHandler.sendToTracking(
                new S2CSpellProcess(this.mob.getId(), key.location().toString(), 1.0F, delay), this.mob));
        var animation = spell.active.cast.animation;
        if (animation != null) {
            sendAnimation(this.mob, MobSpellAnimation.CASTING, AnimationHelper.getAnimationId(this.mob, animation), animation.speed);
        } else {
            sendAnimation(this.mob, MobSpellAnimation.CASTING, this.windupAnimation(spell), 1.0F);
        }
        this.playCueSound();
    }

    private static boolean hasSound(@Nullable Sound sound) {
        return sound != null && sound.id() != null && !sound.id().isBlank();
    }

    private void playCueSound() {
        if (!BetterMobCombat.getServerConfig().mob_spell_cue_sound) {
            return;
        }
        BuiltInRegistries.SOUND_EVENT.getOptional(CUE_SOUND).ifPresent(sound ->
                this.mob.level().playSound(null, this.mob.getX(), this.mob.getY(), this.mob.getZ(), sound,
                        this.mob.getSoundSource(), CUE_SOUND_VOLUME, 1.0F));
    }

    // Instant cast spells have no casting animation of their own, so one of Spell Engine's looping ones is borrowed
    private String windupAnimation(Spell spell) {
        boolean twoHanded = MobAttackHelper.isTwoHandedWielding(this.mob);
        String name;
        if (isMelee(spell)) {
            name = twoHanded ? "two_handed_slash_vertical_windup" : "weapon_thrust_charge";
        } else if (heals(spell)) {
            name = "one_handed_healing_charge";
        } else if (spell.target.type == Spell.Target.Type.AREA) {
            name = "one_handed_area_charge";
        } else {
            name = twoHanded ? "two_handed_channeling" : "one_handed_projectile_charge";
        }
        return "spell_engine:" + name;
    }

    private void tickCast() {
        LivingEntity target = this.castTarget;
        // Using an item (shield, bow, crossbow, food...) does not interrupt a cast, the mob puts it down instead
        if (this.mob.isUsingItem()) {
            this.mob.stopUsingItem();
        }
        if (!this.mob.isAlive() || !this.canAct() || this.castSpell == null
                || (target != null && !target.isAlive())) {
            this.cancelCast();
            return;
        }
        if (!this.mobile) {
            // A casting mob holds still and keeps facing its target
            this.mob.getNavigation().stop();
            if (target != null) {
                this.faceTarget(target);
            }
        }
        var entry = this.castSpell;
        if (this.windingUp) {
            if (++this.castTicks >= this.castDuration) {
                this.release(entry);
                this.finishCast();
            }
            return;
        }
        if (this.channeled && this.process != null) {
            long time = this.mob.level().getGameTime();
            if (this.process.isDue(time)) {
                this.process.markDue();
                this.perform(entry, true);
            }
            if (this.process.progress(time).ratio() >= 1.0F) {
                this.finishChannel(entry);
                this.finishCast();
            }
            return;
        }
        if (++this.castTicks >= this.castDuration) {
            this.release(entry);
            this.finishCast();
        }
    }

    private void release(Holder<Spell> entry) {
        this.perform(entry, false);
        this.playReleaseAnimation(entry.value());
        this.applyCooldown(entry, true);
        this.triggers.onSpellCast(entry, this.castTargets());
    }

    private List<Entity> castTargets() {
        if (this.beneficiary != null) {
            return List.of(this.beneficiary);
        }
        return this.castTarget != null ? List.of(this.castTarget) : List.of();
    }

    private void finishChannel(Holder<Spell> entry) {
        Spell spell = entry.value();
        if (isMelee(spell) || !spell.active.cast.channelReleaseFx()) {
            ReleaseFx.send(this.mob.level(), this.mob, entry, 1.0F);
        }
        this.playReleaseAnimation(spell);
        this.applyCooldown(entry, true);
        this.triggers.onSpellCast(entry, this.castTargets());
    }

    private void playReleaseAnimation(Spell spell) {
        if (isMelee(spell)) {
            return;
        }
        var animation = spell.release != null ? spell.release.animation : null;
        if (animation != null) {
            sendAnimation(this.mob, MobSpellAnimation.RELEASE, AnimationHelper.getAnimationId(this.mob, animation), animation.speed);
        }
    }

    private void perform(Holder<Spell> entry, boolean channelTick) {
        Spell spell = entry.value();
        if (isMelee(spell)) {
            this.performMelee(entry, spell, channelTick);
            return;
        }
        if (!this.mobile && this.castTarget != null) {
            this.faceTarget(this.castTarget);
        }
        SpellTarget.SearchResult targetResult;
        if (this.beneficiary != null) {
            targetResult = new SpellTarget.SearchResult(List.of(this.beneficiary), this.beneficiary.position());
        } else {
            targetResult = SpellTarget.findTargets(this.mob, entry, SpellTarget.SearchResult.empty(), true);
            var targets = targetResult.entities();
            if (spell.target.cap > 0) {
                targets = targets.stream()
                        .sorted(Comparator.comparingDouble((Entity t) -> t.distanceToSqr(this.mob.position())))
                        .limit(spell.target.cap)
                        .toList();
                targetResult = new SpellTarget.SearchResult(targets, targetResult.location());
            }
        }
        var context = new SpellExecution.ImpactContext()
                .power(this.powerOf(spell))
                .target(SpellIntents.focusMode(spell));
        if (this.charged) {
            // Charged spells are held and released at full charge
            var charge = spell.active.cast.charge;
            context = context.charge(1.0F);
            if (charge != null) {
                context = context.chargeModifier(SpellModifiers.scaledBy(charge.bonus, 1.0F));
            }
        }
        if (channelTick && this.process != null) {
            float multiplier = SpellParameters.channelValueMultiplier(spell);
            float interval = this.process.channelInterval(this.mob);
            if (interval < 1.0F) {
                multiplier *= (1.0F / interval);
            }
            context = context.channeled(multiplier);
        }
        SpellDelivery.resolveAndDeliver(this.mob.level(), this.mob, entry, targetResult, context, completion -> {
            if (completion.success() && (!channelTick || spell.active.cast.channelReleaseFx())) {
                ReleaseFx.send(this.mob.level(), this.mob, entry, 1.0F);
            }
        });
    }

    private void performMelee(Holder<Spell> entry, Spell spell, boolean channelTick) {
        if (!this.mob.onGround() && !spell.deliver.melee.allow_airborne) {
            return;
        }
        var attacks = spell.deliver.melee.attacks;
        if (!channelTick) {
            ReleaseFx.send(this.mob.level(), this.mob, entry, 1.0F);
        }
        if (channelTick) {
            // Every tick of a channeled melee skill is one attack of it, one after the other
            attacks = List.of(attacks.get(this.channelTickIndex++ % attacks.size()));
        }
        this.meleeSkills.start(entry, attacks, this.castTarget != null ? this.castTarget : this.mob.getTarget());
    }

    private SpellPower.Result powerOf(Spell spell) {
        try {
            return SpellPower.getSpellPower(spell.school, this.mob);
        } catch (RuntimeException e) {
            double value = this.mob.getAttributes().hasAttribute(Attributes.ATTACK_DAMAGE) ? this.mob.getAttributeValue(Attributes.ATTACK_DAMAGE) : 0.0;
            return new SpellPower.Result(spell.school, value, 0.0, 1.0);
        }
    }

    private void applyCooldown(Holder<Spell> entry, boolean defaultCooldown) {
        Spell spell = entry.value();
        int ticks;
        if (spell.cost != null && spell.cost.cooldown != null && spell.cost.cooldown.duration > 0) {
            ticks = Math.round(SpellParameters.getCooldownDuration(this.mob, entry) * 20.0F);
        } else if (defaultCooldown) {
            ticks = 20;
        } else {
            return;
        }
        ticks = Math.round(ticks * Math.max(BetterMobCombat.getServerConfig().mob_spell_cooldown_multiplier, 0.0F));
        if (ticks > 0) {
            this.cooldowns.set(entry, ticks);
        }
    }

    boolean isOnCooldown(Holder<Spell> entry) {
        return this.cooldowns.isCoolingDown(entry);
    }

    // passives
    private boolean triggersEnabled() {
        return !this.disabled && this.mob.isAlive()
                && BetterMobCombat.getServerConfig().mob_weapon_spells
                && !BetterMobCombat.getServerConfigHelper().isBlacklistedForSpells(this.mob);
    }

    public void onMeleeImpact(Entity target) {
        if (this.triggersEnabled()) {
            boolean combo = ((PlayerAttackProperties) this.mob).getComboCount() > 0;
            this.guarded(() -> this.triggers.onMeleeImpact(target, this.meleeSkills.activeSkill(), combo));
        }
    }

    public void onSpellImpact(Holder<Spell> spell, Spell.Impact impact, Entity target) {
        if (this.triggersEnabled()) {
            this.guarded(() -> this.triggers.onSpellImpact(spell, impact, target));
        }
    }

    public void onDamageTaken(DamageSource source, float amount) {
        if (this.triggersEnabled()) {
            this.guarded(() -> this.triggers.onDamageTaken(source, amount));
        }
    }

    private void guarded(Runnable action) {
        try {
            action.run();
        } catch (Throwable t) {
            this.disabled = true;
            Constants.LOG.error("Passive spells failed for {} and have been disabled for it", this.mob, t);
        }
    }

    void fireTriggeredSpell(Holder<Spell> entry, Spell.Trigger trigger, MobSpellTriggers.Event event) {
        // The cooldown comes first so that what the spell does cannot trigger it again
        this.applyCooldown(entry, false);
        var targetResult = MobSpellTriggers.triggerTargets(this.mob, entry, trigger, event);
        Runnable cast = () -> {
            if (!this.mob.isAlive()) {
                return;
            }
            Spell spell = entry.value();
            var context = new SpellExecution.ImpactContext()
                    .power(this.powerOf(spell))
                    .target(SpellIntents.focusMode(spell));
            SpellDelivery.resolveAndDeliver(this.mob.level(), this.mob, entry, targetResult, context, completion -> {
                if (completion.success()) {
                    ReleaseFx.send(this.mob.level(), this.mob, entry, 1.0F);
                }
            });
        };
        if (trigger.fire_delay > 0 && this.mob.level() instanceof WorldScheduler scheduler) {
            scheduler.schedule(trigger.fire_delay - 1, cast);
        } else {
            cast.run();
        }
    }

    private void finishCast() {
        this.clearCast();
        this.applyAttackCooldown();
    }

    public void cancelCast() {
        if (this.castSpell != null) {
            this.clearCast();
        }
    }

    private void applyAttackCooldown() {
        MobAttackWindup attack = (MobAttackWindup) this.mob;
        int cooldown = BetterMobCombat.getServerConfig().mob_additional_attack_cooldown;
        if (cooldown > attack.bettermobcombat$getAttackCooldown()) {
            attack.bettermobcombat$setAttackCooldown(cooldown);
        }
    }

    private void clearCast() {
        boolean hadProcess = this.process != null || this.windingUp;
        this.windingUp = false;
        this.castSpell = null;
        this.process = null;
        this.castTarget = null;
        this.beneficiary = null;
        this.castTicks = 0;
        this.mobile = false;
        if (hadProcess) {
            PacketHandler.sendToTracking(new S2CSpellProcess(this.mob.getId(), "", 1.0F, 0), this.mob);
            sendAnimation(this.mob, MobSpellAnimation.CASTING, "", 1.0F);
        }
    }

    static void sendAnimation(Mob mob, int type, @Nullable String name, float speed) {
        PacketHandler.sendToTracking(new S2CSpellAnimation(mob.getId(), type, name == null ? "" : name, speed), mob);
    }

    private void faceTarget(LivingEntity target) {
        Vec3 toTarget = target.getEyePosition().subtract(this.mob.getEyePosition()).normalize();
        float yaw = (float) Math.toDegrees(Math.atan2(-toTarget.x, toTarget.z));
        float pitch = (float) -Math.toDegrees(Math.asin(Mth.clamp(toTarget.y, -1.0, 1.0)));
        this.mob.setYRot(yaw);
        this.mob.setYHeadRot(yaw);
        this.mob.setYBodyRot(yaw);
        this.mob.setXRot(pitch);
    }
}
