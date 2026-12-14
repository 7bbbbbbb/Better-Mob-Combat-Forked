package me.Thelnfamous1.bettermobcombat.mixin;

import com.google.common.collect.HashMultimap;
import com.google.common.collect.Multimap;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import me.Thelnfamous1.bettermobcombat.BetterMobCombat;
import me.Thelnfamous1.bettermobcombat.Constants;
import me.Thelnfamous1.bettermobcombat.api.MobAttackStrength;
import me.Thelnfamous1.bettermobcombat.api.MobAttackWindup;
import me.Thelnfamous1.bettermobcombat.api.MobSpellCasting;
import me.Thelnfamous1.bettermobcombat.client.BetterMobCombatEvents;
import me.Thelnfamous1.bettermobcombat.logic.MobAttackHelper;
import me.Thelnfamous1.bettermobcombat.logic.MobCombatHelper;
import me.Thelnfamous1.bettermobcombat.logic.MobTargetFinder;
import me.Thelnfamous1.bettermobcombat.network.PacketHandler;
import me.Thelnfamous1.bettermobcombat.network.S2CAttackAnimation;
import me.Thelnfamous1.bettermobcombat.network.S2CComboCountSync;
import net.bettercombat.BetterCombatMod;
import net.bettercombat.api.AttackHand;
import net.bettercombat.api.EntityPlayer_BetterCombat;
import net.bettercombat.api.WeaponAttributes;
import net.bettercombat.client.animation.PlayerAttackAnimatable;
import net.bettercombat.logic.AnimatedHand;
import net.bettercombat.logic.PlayerAttackProperties;
import net.bettercombat.logic.WeaponRegistry;
import net.bettercombat.utils.MathHelper;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.function.BiConsumer;

@Mixin(value = Mob.class)
public abstract class MobMixin_AttackLogic extends LivingEntity implements EntityPlayer_BetterCombat, MobAttackStrength, MobAttackWindup, PlayerAttackProperties {

    @Shadow public abstract void equip(EquipmentTable equipmentTable);

    @Unique
    private int bettermobcombat$comboCount = 0;
    @Unique
    private Multimap<Holder<Attribute>, AttributeModifier> bettermobcombat$dualWieldingAttributeMap;
    @Unique
    private static final ResourceLocation bettermobcombat$DUAL_WIELDING_SPEED_MODIFIER_ID = ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID,"dual_wielding_speed_modifier");
    @Unique
    private AttackHand bettermobcombat$lastAttack;
    @Unique
    private ItemStack bettermobcombat$lastItemInMainHand = ItemStack.EMPTY;
    @Unique
    private int bettermobcombat$attackCooldown;

    @Unique
    private ItemStack bettermobcombat$upswingStack = ItemStack.EMPTY;
    @Unique
    private ItemStack bettermobcombat$lastAttackedWithItemStack;
    @Unique
    private int bettermobcombat$upswingTicks = 0;
    @Unique
    private int bettermobcombat$lastAttacked = 1000;
    @Unique
    private float bettermobcombat$lastSwingDuration = 0.0F;
    @Unique
    private int bettermobcombat$comboReset = 0;
    @Unique
    @Nullable
    private BiConsumer<Mob, Entity> bettermobcombat$customDamageApplicator;
    // Offhand weapon swap
    @Unique
    private boolean bettermobcombat$isSwapping = false;
    @Unique
    private boolean bettermobcombat$initialCheckDone = false;

    protected MobMixin_AttackLogic(EntityType<? extends LivingEntity> $$0, Level $$1) {
        super($$0, $$1);
    }

    @Inject(
            method = {"tick"},
            at = {@At("HEAD")}
    )
    private void pre_tick(CallbackInfo ci) {
        if (!this.level().isClientSide) {
            // Offhand weapon copy to mainhand if empty before spawn
            if (!this.bettermobcombat$initialCheckDone) {
                this.bettermobcombat$initialCheckDone = true;
                this.bettermobcombat$forceMainhandWeapon();
            }

            this.bettermobcombat$abortAttackIfDying();
            if (this.bettermobcombat$attackCooldown > 0) {
                --this.bettermobcombat$attackCooldown;
            }
            ++this.bettermobcombat$lastAttacked;
            this.bettermobcombat$cancelSwingIfNeeded();
            this.bettermobcombat$attackFromUpswingIfNeeded();
            this.bettermobcombat$resetComboIfNeeded();
        }
    }

    @Unique
    private void bettermobcombat$cancelSwingIfNeeded() {
        // Only check for a weapon swap if the mob was actually winding up an attack!
        if (!this.bettermobcombat$upswingStack.isEmpty() && !ItemStack.matches(this.getMainHandItem(), this.bettermobcombat$upswingStack)) {
            this.bettermobcombat$cancelWeaponSwing();
        }
    }

    @Unique
    public void bettermobcombat$cancelWeaponSwing() {
        if(BetterMobCombat.getServerConfigHelper().isBlacklistedForBetterCombat(this)){
            return;
        }
        int downWind = (int) Math.round((double) MobAttackHelper.getAttackCooldownTicksCapped(((Mob) (Object) this)) * (1.0 - 0.5 * (double) BetterCombatMod.config.upswing_multiplier));
        PacketHandler.sendToTracking(S2CAttackAnimation.stop(this.getId(),downWind),this);
        this.bettermobcombat$upswingStack = ItemStack.EMPTY;
        this.bettermobcombat$setAttackCooldown(0);
        // Cancelling the animation has to cancel the damage too: Better Combat's player version drops its ongoing swing here,
        // which is what stops the attack from landing. Without this the swing would still hit after the animation was stopped.
        this.bettermobcombat$upswingTicks = 0;
        this.bettermobcombat$lastSwingDuration = 0.0F;
    }

    /**
     * A mob that is dying must not finish an attack: the animation is gone from the client, so a late hit would be damage
     * without any visible swing.
     */
    @Unique
    private void bettermobcombat$abortAttackIfDying() {
        if (this.isDeadOrDying() && this.bettermobcombat$upswingTicks > 0) {
            this.bettermobcombat$cancelWeaponSwing();
            this.bettermobcombat$upswingTicks = 0;
        }
    }

    @Unique
    private void bettermobcombat$attackFromUpswingIfNeeded() {
        if (this.bettermobcombat$upswingTicks > 0) {
            --this.bettermobcombat$upswingTicks;
            if (this.bettermobcombat$upswingTicks == 0) {
                this.bettermobcombat$performAttack();
                this.bettermobcombat$upswingStack = ItemStack.EMPTY;
            }
        }
    }

    @Unique
    private void bettermobcombat$performAttack() {
        if(BetterMobCombat.getServerConfigHelper().isBlacklistedForBetterCombat(this)){
            return;
        }
        AttackHand hand = this.bettermobcombat$getCurrentHand();
        if (hand != null) {
            WeaponAttributes.Attack attack = hand.attack();
            double upswingRate = MobAttackHelper.getTotalUpswingRate(hand);
            if (!(this.bettercombat$getAttackStrengthScale(0.0F) < 1.0 - upswingRate)) {
                Entity intendedTarget = MobTargetFinder.getAttackTarget((Mob)(Object)this);
                List<Entity> targets = MobTargetFinder.findAttackTargets(((Mob) (Object) this), intendedTarget, attack, hand.attributes());
                if (intendedTarget == null && targets.isEmpty()) {
                    Constants.LOG.debug("Mob {} executed an attack with no AI attack target and no targets in range", this);
                    // PlatformClient.onEmptyLeftClick(((Mob)(Object)this));
                }

                MobCombatHelper.processAttack(this.level(), ((Mob) (Object) this), this.getComboCount(), targets, this.bettermobcombat$customDamageApplicator);

                this.bettercombat$resetAttackStrengthTicker();
                BetterMobCombatEvents.ATTACK_HIT.invoke((handler) -> {
                    handler.onMobAttackHit(((Mob)(Object)this), hand, targets, intendedTarget);
                });
                this.setComboCount(this.getComboCount() + 1);
                if (!hand.isOffHand()) {
                    this.bettermobcombat$lastAttackedWithItemStack = hand.itemStack();
                }

            }
        }
    }

    @Unique
    @Nullable
    private AttackHand bettermobcombat$getCurrentHand() {
        return MobAttackHelper.getCurrentAttack(((Mob) (Object) this), this.getComboCount());
    }

    @Unique
    private void bettermobcombat$resetComboIfNeeded() {
        if (this.bettermobcombat$lastAttacked > this.bettermobcombat$comboReset && this.getComboCount() > 0) {
            this.setComboCount(0);
        }

        if (!MobAttackHelper.shouldAttackWithOffHand(((Mob) (Object) this), this.getComboCount()) && (this.getMainHandItem() == null || this.bettermobcombat$lastAttackedWithItemStack != null && !this.bettermobcombat$lastAttackedWithItemStack.getItem().equals(this.getMainHandItem().getItem()))) {
            this.setComboCount(0);
        }

    }

    @Inject(
            method = {"tick"},
            at = {@At("TAIL")}
    )
    private void post_tick(CallbackInfo ci) {
        if (this.level().isClientSide) {
            ((PlayerAttackAnimatable) this).updateAnimationsOnTick();
        }

        this.bettermobcombat$updateDualWieldingSpeedBoost();

        // Copy of attack strength logic in Player#tick
        ++this.attackStrengthTicker;
        ItemStack itemstack = this.getMainHandItem();
        if (!ItemStack.matches(this.bettermobcombat$lastItemInMainHand, itemstack)) {
            if (!ItemStack.isSameItem(this.bettermobcombat$lastItemInMainHand, itemstack)) {
                this.bettercombat$resetAttackStrengthTicker();
            }

            this.bettermobcombat$lastItemInMainHand = itemstack.copy();
        }
    }

    @Unique
    private void bettermobcombat$updateDualWieldingSpeedBoost() {
        Mob mob = (Mob) (Object) this;
        boolean newState = MobAttackHelper.isDualWielding(mob);
        boolean currentState = this.bettermobcombat$dualWieldingAttributeMap != null;
        if (newState != currentState) {
            if (newState) {
                this.bettermobcombat$dualWieldingAttributeMap = HashMultimap.create();
                double multiplier = BetterCombatMod.config.dual_wielding_attack_speed_multiplier - 1.0F;
                this.bettermobcombat$dualWieldingAttributeMap.put(Attributes.ATTACK_SPEED, new AttributeModifier(bettermobcombat$DUAL_WIELDING_SPEED_MODIFIER_ID, multiplier, AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
                mob.getAttributes().addTransientAttributeModifiers(this.bettermobcombat$dualWieldingAttributeMap);
            } else if (this.bettermobcombat$dualWieldingAttributeMap != null) {
                mob.getAttributes().removeAttributeModifiers(this.bettermobcombat$dualWieldingAttributeMap);
                this.bettermobcombat$dualWieldingAttributeMap = null;
            }
        }

    }

    @Inject(
            method = {"serverAiStep"},
            at = {@At(
                    "TAIL"
            )}
    )
    private void post_serverAiStep(CallbackInfo ci) {
        if(BetterMobCombat.getServerConfigHelper().isBlacklistedForBetterCombat(this)){
            return;
        }
        this.bettermobcombat$faceTargetWhileAttacking();
        if (this.bettermobcombat$spellHoldsMovement() || (BetterMobCombat.getServerConfig().lock_movement_while_attacking && this.bettermobcombat$shouldLockMovement())) {
            // Remove all AI movement input, this runs after the move control has set it for this tick.
            // Knockback and other external forces are not affected since they act on the delta movement, not on this input.
            this.zza = 0.0F;
            this.xxa = 0.0F;
            if (!this.isInLiquid()) {
                this.yya = 0.0F;
            }
            if (this.onGround()) {
                this.setJumping(false);
            }
            return;
        }
        double multiplier = Math.min(Math.max(BetterCombatMod.config.movement_speed_while_attacking, 0.0), 1.0);
        if (multiplier != 1.0) {
            if (!this.isPassenger() || BetterCombatMod.config.movement_speed_effected_while_mounting) {
                float swingProgress = this.bettermobcombat$getSwingProgress();
                if ((double)swingProgress < 0.98) {
                    if (BetterCombatMod.config.movement_speed_applied_smoothly) {
                        double p2;
                        if ((double)swingProgress <= 0.5) {
                            p2 = MathHelper.easeOutCubic(swingProgress * 2.0F);
                        } else {
                            p2 = MathHelper.easeOutCubic(1.0 - ((double)swingProgress - 0.5) * 2.0);
                        }

                        multiplier = (float)(1.0 - (1.0 - multiplier) * p2);
                    }

                    this.zza *= (float) multiplier;
                    this.xxa *= (float) multiplier;
                }

            }
        }
    }

    /**
     * Turns the mob's body toward its target while it is committed to an attack, so the swing animation and the hit
     * detection agree with where the target actually is. Runs after the move and look controls, which would otherwise
     * leave a mob that is standing still facing wherever it last walked.
     */
    @Unique
    private void bettermobcombat$faceTargetWhileAttacking() {
        if (this.isPassenger() || this.isDeadOrDying() || !this.bettermobcombat$isAttackCommitted()) {
            return;
        }
        LivingEntity target = MobTargetFinder.getAttackTarget((Mob) (Object) this);
        if (target == null || !target.isAlive()) {
            return;
        }
        float targetYaw = MobCombatHelper.getAttackRotation(this, target)[1];
        float difference = Mth.wrapDegrees(targetYaw - this.getYRot());
        if (Math.abs(difference) < 0.01F) {
            return;
        }
        // maximum turn per tick; the hit detection already aims at the target, this keeps the visible facing in step with it
        float maxTurn = 30.0F;
        float yaw = this.getYRot() + Mth.clamp(difference, -maxTurn, maxTurn);
        this.setYRot(yaw);
        this.yBodyRot = yaw;
    }

    /**
     * Whether the mob is casting a spell of its weapon (Spell Engine compatibility). A casting mob always stands still.
     */
    @Unique
    private boolean bettermobcombat$isSpellCasting() {
        return ((Object) this) instanceof MobSpellCasting casting && casting.bettermobcombat$isCastingSpell();
    }

    /**
     * Whether the mob is casting a spell that needs it to stand still. Spells that are cast on the move (a whirlwind)
     * let the mob move freely.
     */
    @Unique
    private boolean bettermobcombat$spellHoldsMovement() {
        return ((Object) this) instanceof MobSpellCasting casting && casting.bettermobcombat$isHoldingForSpell();
    }

    @Unique
    private boolean bettermobcombat$shouldLockMovement() {
        // Mounted mobs cannot steer their mount, and a mob that is using an item (e.g. blocking with a shield) may not
        // be able to start its attack at all, so it must not be frozen by a windup that is going nowhere.
        if (this.isPassenger() || this.isDeadOrDying() || this.isUsingItem()) {
            return false;
        }
        if (this.bettermobcombat$isAttackCommitted()) {
            return true;
        }
        return BetterMobCombat.getServerConfig().lock_movement_during_recovery && this.bettermobcombat$getSwingProgress() < 1.0F;
    }

    /*
    @ModifyVariable(
            method = {"attack"},
            at = @At("STORE"),
            ordinal = 3
    )
    private boolean disableSweeping(boolean value) {
        if (BetterCombat.config.allow_vanilla_sweeping) {
            return value;
        } else {
            Player player = (Player)this;
            AttackHand currentHand = PlayerAttackHelper.getCurrentAttack(player, this.comboCount);
            return currentHand != null ? false : value;
        }
    }
     */

    @Inject(
            method = {"getItemBySlot"},
            at = {@At("HEAD")},
            cancellable = true
    )
    private void pre_getItemBySlot(EquipmentSlot slot, CallbackInfoReturnable<ItemStack> cir) {
        if(BetterMobCombat.getServerConfigHelper().isBlacklistedForBetterCombat(this)){
            return;
        }
        boolean mainHandHasTwoHanded = false;
        ItemStack mainHandStack = MobCombatHelper.getDirectMainhand((Mob) (Object) this);
        WeaponAttributes mainHandAttributes = WeaponRegistry.getAttributes(mainHandStack);
        if (mainHandAttributes != null && mainHandAttributes.isTwoHanded()) {
            mainHandHasTwoHanded = true;
        }

        boolean offHandHasTwoHanded = false;
        ItemStack offHandStack = MobCombatHelper.getDirectOffhand((Mob) (Object) this);
        WeaponAttributes offHandAttributes = WeaponRegistry.getAttributes(offHandStack);
        if (offHandAttributes != null && offHandAttributes.isTwoHanded()) {
            offHandHasTwoHanded = true;
        }

        if (slot == EquipmentSlot.OFFHAND && (mainHandHasTwoHanded || offHandHasTwoHanded)) {
            cir.setReturnValue(ItemStack.EMPTY);
            cir.cancel();
        }
    }

    @ModifyArg(
            method = {"doHurtTarget"},
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/item/enchantment/EnchantmentHelper;modifyDamage(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/damagesource/DamageSource;F)F"
            ),
            index = 1
    )
    private ItemStack modify_getDamageBonus_doHurtTarget(ItemStack heldItem) {
        return this.bettermobcombat$getAlternateMainhandItem(heldItem);
    }

    @Unique
    protected ItemStack bettermobcombat$getAlternateMainhandItem(ItemStack heldItem) {
        Mob mob = (Mob) (Object) this;
        AttackHand currentHand = MobAttackHelper.getCurrentAttack(mob, this.bettermobcombat$comboCount);
        if (currentHand != null) {
            return currentHand.isOffHand() ? mob.getOffhandItem() : heldItem;
        } else {
            return heldItem;
        }
    }

    @WrapOperation(
            method = {"doHurtTarget"},
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/entity/Mob;getWeaponItem()Lnet/minecraft/world/item/ItemStack;"
            )
    )
    private ItemStack wrap_getMainHandItem_doHurtTarget(Mob instance, Operation<ItemStack> original) {
        return this.bettermobcombat$getAlternateMainHandItem(instance, original);
    }

    @Unique
    protected ItemStack bettermobcombat$getAlternateMainHandItem(Mob instance, Operation<ItemStack> original) {
        if(BetterMobCombat.getServerConfigHelper().isBlacklistedForBetterCombat(this)){
            return original.call(instance);
        }
        if (this.bettermobcombat$comboCount < 0) {
            return original.call(instance);
        } else {
            AttackHand hand = MobAttackHelper.getCurrentAttack(instance, this.bettermobcombat$comboCount);
            if (hand == null) {
                boolean isOffHand = MobAttackHelper.shouldAttackWithOffHand(instance, this.bettermobcombat$comboCount);
                return isOffHand ? ItemStack.EMPTY : original.call(instance);
            } else {
                this.bettermobcombat$lastAttack = hand;
                return hand.itemStack();
            }
        }
    }

    //Offhand weapon swap to mainhand if empty after spawn
    @Inject(method = "setItemSlot", at = @At("HEAD"), cancellable = true)
    private void pre_setItemSlot(EquipmentSlot slot, ItemStack stack, CallbackInfo ci) {
        if (this.level().isClientSide) {
            return;
        }
        if (this.bettermobcombat$isSwapping) {
            return;
        }

        Mob mob = (Mob) (Object) this;

        try {
            this.bettermobcombat$isSwapping = true;
            if (slot == EquipmentSlot.OFFHAND && !stack.isEmpty()) {
                if (net.bettercombat.logic.WeaponRegistry.getAttributes(stack) != null) {
                    ItemStack mainHand = MobCombatHelper.getDirectMainhand(mob);
                    if (mainHand.isEmpty()) {
                        this.setItemSlot(EquipmentSlot.MAINHAND, stack.copy());
                        ci.cancel();
                        return;
                    }
                }
            }
            if (slot == EquipmentSlot.MAINHAND && stack.isEmpty()) {
                ItemStack offHand = MobCombatHelper.getDirectOffhand(mob);
                if (!offHand.isEmpty() && net.bettercombat.logic.WeaponRegistry.getAttributes(offHand) != null) {
                    ItemStack weaponToMove = offHand.copy();
                    this.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
                    this.setItemSlot(EquipmentSlot.MAINHAND, weaponToMove);
                    ci.cancel();
                }
            }
        } finally {
            this.bettermobcombat$isSwapping = false;
        }
    }

    //Offhand weapon copy to mainhand if empty before spawn
    @Unique
    private void bettermobcombat$forceMainhandWeapon() {
        Mob mob = (Mob) (Object) this;
        ItemStack mainHand = MobCombatHelper.getDirectMainhand(mob);
        ItemStack offHand = MobCombatHelper.getDirectOffhand(mob);
        if (mainHand.isEmpty() && !offHand.isEmpty()) {
            if (net.bettercombat.logic.WeaponRegistry.getAttributes(offHand) != null) {
                this.bettermobcombat$isSwapping = true;
                this.setItemSlot(EquipmentSlot.MAINHAND, offHand.copy());
            }
        }
    }

    /*
    @Redirect(
            method = {"attack"},
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/entity/player/PlayerEntity;setStackInHand(Lnet/minecraft/util/Hand;Lnet/minecraft/item/ItemStack;)V"
            )
    )
    private void setStackInHand_Redirect(Player instance, InteractionHand handArg, ItemStack itemStack) {
        if (this.comboCount < 0) {
            instance.setItemInHand(handArg, itemStack);
        }

        AttackHand hand = this.lastAttack;
        if (hand == null) {
            hand = MobAttackHelper.getCurrentAttack(instance, this.comboCount);
        }

        if (hand == null) {
            instance.setItemInHand(handArg, itemStack);
        } else {
            InteractionHand redirectedHand = hand.isOffHand() ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
            instance.setItemInHand(redirectedHand, itemStack);
        }
    }
     */

    @Inject(method = "isWithinMeleeAttackRange", at = @At("HEAD"), cancellable = true)
    private void pre_isWithinMeleeAttackRange(LivingEntity target, CallbackInfoReturnable<Boolean> cir){
        MobCombatHelper.onHoldingBetterCombatWeapon((Mob) (Object)this, (m, wa) -> {
            AttackHand currentAttack = this.getCurrentAttack();
            if(currentAttack != null){
                cir.setReturnValue(MobCombatHelper.isWithinAttackRange(m, target, currentAttack.attack()));
            }
        });
    }

    @Override
    public void bettermobcombat$startUpswing(WeaponAttributes attributes, @Nullable BiConsumer<Mob, Entity> customDamageApplicator) {
        AttackHand hand = this.bettermobcombat$getCurrentHand();
        if (hand != null) {
            float upswingRate = (float) MobAttackHelper.getTotalUpswingRate(hand);
            if (this.bettermobcombat$upswingTicks <= 0 && this.bettermobcombat$attackCooldown <= 0 && !this.isUsingItem() && !this.bettermobcombat$isSpellCasting() && !(this.bettercombat$getAttackStrengthScale(0.0F) < 1.0 - (double) upswingRate)) {
                this.bettermobcombat$customDamageApplicator = customDamageApplicator;
                this.releaseUsingItem();
                this.bettermobcombat$lastAttacked = 0;
                this.bettermobcombat$upswingStack = this.getMainHandItem();
                float attackCooldownTicksFloat = MobAttackHelper.getAttackCooldownTicksCapped(((Mob) (Object) this));
                int attackCooldownTicks = Math.round(attackCooldownTicksFloat);
                this.bettermobcombat$comboReset = Math.round(attackCooldownTicksFloat * BetterCombatMod.config.combo_reset_rate);
                // Ticks until the swing animation reaches its hit frame
                int hitFrameTicks = Math.max(Math.round(attackCooldownTicksFloat * upswingRate), 1);
                // Delay actual damage
                this.bettermobcombat$upswingTicks = hitFrameTicks + BetterMobCombat.getServerConfig().mob_attack_damage_delay;

                this.bettermobcombat$lastSwingDuration = attackCooldownTicksFloat;
                this.bettermobcombat$setAttackCooldown(attackCooldownTicks + BetterMobCombat.getServerConfig().mob_additional_attack_cooldown);
                String animationName = hand.attack().animation();
                boolean isOffHand = hand.isOffHand();
                AnimatedHand animatedHand = AnimatedHand.from(isOffHand, attributes.isTwoHanded());
                float weaponRange = (float) MobCombatHelper.getStaticRangeForItem((Mob) (Object) this, hand.itemStack());
                // A null name can't be encoded (STRING_UTF8) and the EncoderException disconnects every tracking player.
                // Skip only the animation; the attack itself still happens.
                if (animationName != null && !animationName.isEmpty()) {
                    PacketHandler.sendToTracking( new S2CAttackAnimation(getId(), animatedHand, animationName, attackCooldownTicksFloat, upswingRate, weaponRange, hitFrameTicks),this);
                } else {
                    Constants.LOG.debug("Skipping attack animation for {}: attack has no animation", this);
                }
                BetterMobCombatEvents.ATTACK_START.invoke((handler) -> {
                    handler.onMobAttackStart(((Mob)(Object)this), hand);
                });
            }
        } else{
            Constants.LOG.error("Upswing did not start for {} due to lack of AttackHand", this);
        }
    }

    // EntityPlayer_BetterCombat

    @Override
    public @Nullable AttackHand getCurrentAttack() {
        if (this.bettermobcombat$comboCount < 0) {
            return null;
        } else {
            Mob player = (Mob) (Object) this;
            return MobAttackHelper.getCurrentAttack(player, this.bettermobcombat$comboCount);
        }
    }

    // MobAttackStrength

    @Override
    public float bettermobcombat$getCurrentItemAttackStrengthDelay() {
        double attackSpeed;
        if (this.getAttribute(Attributes.ATTACK_SPEED) != null) {
            attackSpeed = this.getAttributeValue(Attributes.ATTACK_SPEED);
        } else{
            // Mimicking logic used in LivingEntityMixin#getAttributeValue_Inject
            ItemStack activeWeapon = !this.level().isClientSide && this.getComboCount() > 0 && MobAttackHelper.shouldAttackWithOffHand(this, this.getComboCount()) ?
                    this.getOffhandItem():
                    this.getMainHandItem();
            Collection<AttributeModifier> speedMods = new ArrayList<>();
            activeWeapon.forEachModifier(EquipmentSlotGroup.MAINHAND,
                    (attributeHolder,attributeModifier) -> {
                        if (attributeHolder == Attributes.ATTACK_SPEED) {
                            speedMods.add(attributeModifier);
                        }
                    });
            attackSpeed = MobCombatHelper.calculateAttributeValue(Attributes.ATTACK_SPEED, speedMods);
        }
        return (float) (1.0D / attackSpeed * 20.0D);
    }

    @Override
    public double bettercombat$getAttackStrengthScale(float partialTick) {
        return Mth.clamp(((float) this.attackStrengthTicker + partialTick) / this.bettermobcombat$getCurrentItemAttackStrengthDelay(), 0.0F, 1.0F);
    }

    @Override
    public void bettercombat$resetAttackStrengthTicker() {
        this.attackStrengthTicker = 0;
    }

    @Override
    public int bettermobcombat$getAttackCooldown(){
        return this.bettermobcombat$attackCooldown;
    }

    @Override
    public void bettermobcombat$setAttackCooldown(int ticks) {
        this.bettermobcombat$attackCooldown = ticks;
    }

    @Override
    public float bettermobcombat$getSwingProgress() {
        return !((float) this.bettermobcombat$lastAttacked > this.bettermobcombat$lastSwingDuration) && !(this.bettermobcombat$lastSwingDuration <= 0.0F) ? (float) this.bettermobcombat$lastAttacked / this.bettermobcombat$lastSwingDuration : 1.0F;
    }

    @Override
    public int bettermobcombat$getUpswingTicks() {
        return this.bettermobcombat$upswingTicks;
    }

    @Override
    public void bettermobcombat$cancelUpswing() {
        if (this.bettermobcombat$upswingTicks > 0) {
            this.bettermobcombat$cancelWeaponSwing();
        }
    }

    @Override
    public void bettermobcombat$setDelayedUpswing(Runnable runnable) {
        runnable.run();
    }

    @Override
    public boolean bettermobcombat$hasDelayedUpswing() {
        return false;
    }

    @Override
    public boolean bettermobcombat$isAttackCommitted() {
        return this.bettermobcombat$upswingTicks > 0;
    }

    @Override
    public int getComboCount() {
        return this.bettermobcombat$comboCount;
    }

    @Override
    public void setComboCount(int comboCount) {
        if(!this.level().isClientSide && this.bettermobcombat$comboCount != comboCount){
            PacketHandler.sendToTracking(new S2CComboCountSync(this.getId(), comboCount),this);
        }
        this.bettermobcombat$comboCount = comboCount;
    }
}