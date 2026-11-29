package me.Thelnfamous1.bettermobcombat.client;

import me.Thelnfamous1.bettermobcombat.BetterMobCombat;
import me.Thelnfamous1.bettermobcombat.BetterMobCombatClient;
import net.bettercombat.BetterCombatMod;
import net.bettercombat.api.WeaponAttributes;
import net.bettercombat.api.fx.ConditionalTrailAppearance;
import net.bettercombat.api.fx.ParticlePlacement;
import net.bettercombat.api.fx.TrailAppearance;
import net.bettercombat.client.animation.PlayerAttackAnimatable;
import net.bettercombat.client.particle.TrailParticles;
import net.bettercombat.config.TrailConfig;
import net.bettercombat.logic.AnimatedHand;
import net.bettercombat.logic.WeaponRegistry;
import net.bettercombat.particle.SlashParticleEffect;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;

public class MobTrailParticles {

    public static List<ParticlePlacement> resolvePlacements(@Nullable WeaponAttributes attributes, String animationName) {
        if (attributes != null && attributes.attacks() != null) {
            for (WeaponAttributes.Attack attack : attributes.attacks()) {
                if (attack != null && animationName.equals(attack.animation()) && attack.trailParticles() != null && !attack.trailParticles().isEmpty()) {
                    return attack.trailParticles();
                }
            }
        }
        TrailConfig trailConfig = (TrailConfig) BetterCombatMod.trailConfig.value;
        if (trailConfig.animation_based != null) {
            Object fallback = trailConfig.animation_based.get(animationName);
            if (fallback instanceof List<?> list) {
                return list.stream().filter(ParticlePlacement.class::isInstance).map(ParticlePlacement.class::cast).toList();
            }
        }
        return List.of();
    }

    public static TrailAppearance resolveAppearance(@Nullable WeaponAttributes attributes, ItemStack stack) {
        TrailConfig trailConfig = (TrailConfig) BetterCombatMod.trailConfig.value;
        ConditionalTrailAppearance appearance = trailConfig.trail_appearance;
        if (attributes != null && attributes.trailAppearance() != null) {
            return appearance.merge(attributes.trailAppearance()).resolve(stack);
        }
        return appearance.resolve(stack);
    }

    public static void onAttackAnimation(LivingEntity mob, AnimatedHand hand, String animationName, float weaponRange, int upswingTicks) {
        if (!BetterMobCombat.getServerConfig().mob_weapon_trails
                || !BetterMobCombatClient.getBetterCombatClientConfig().isShowingWeaponTrails
                || !(mob instanceof PlayerAttackAnimatable animatable)) {
            return;
        }
        boolean isOffHand = hand == AnimatedHand.OFF_HAND;
        ItemStack stack = isOffHand ? mob.getOffhandItem() : mob.getMainHandItem();
        WeaponAttributes attributes = WeaponRegistry.getAttributes(stack);
        List<ParticlePlacement> placements = resolvePlacements(attributes, animationName);
        if (placements.isEmpty()) {
            return;
        }
        TrailAppearance appearance = resolveAppearance(attributes, stack);
        animatable.playAttackParticles(isOffHand, weaponRange, upswingTicks, placements, appearance);
    }

    public static void spawn(LivingEntity mob, boolean isOffHand, float weaponRange, List<ParticlePlacement> placements, TrailAppearance appearance) {
        if (!BetterMobCombatClient.getBetterCombatClientConfig().isShowingWeaponTrails || placements.isEmpty() || appearance == null) {
            return;
        }
        boolean leftHanded = mob.getMainArm() == HumanoidArm.LEFT;
        boolean mirrored = isOffHand;
        if (leftHanded) {
            mirrored = !mirrored;
        }
        weaponRange -= 0.25F;

        for (ParticlePlacement placement : placements) {
            List<TrailParticles.Entry> entries = TrailParticles.ENTRIES.get(placement.particle_type());
            if (entries == null) {
                continue;
            }
            float xAddition = placement.x_addition();
            float yAddition = placement.y_addition();
            float zAddition = placement.z_addition();
            float mirrorYawOffset = mirrored ? 180.0F : 0.0F;
            float mirrorSign = mirrored ? -1.0F : 1.0F;
            float yaw = mob.getYRot();
            float pitch = mob.getXRot();
            Vec3 right = Vec3.directionFromRotation(0.0F, yaw + 90.0F).normalize();
            Vec3 forward = Vec3.directionFromRotation(pitch, yaw).normalize();
            double originX = mob.getX();
            double originY = mob.getEyeY() - 0.25D + (double) yAddition;
            double originZ = mob.getZ();
            Vec3 start = new Vec3(originX, originY, originZ)
                    .add(forward.scale(zAddition))
                    .add(right.scale(xAddition * mirrorSign));
            Vec3 stab = start.add(forward.scale(weaponRange - 1.5D));

            for (TrailParticles.Entry entry : entries) {
                Vec3 pos = entry.stabPosition() ? stab : start;
                for (TrailParticles.LayeredParticle particle : entry.particles()) {
                    if (appearance.primary != null) {
                        mob.level().addParticle(new SlashParticleEffect(
                                        particle.bottom(),
                                        weaponRange,
                                        pitch + placement.pitch_addition(),
                                        yaw,
                                        placement.local_yaw() * mirrorSign,
                                        (placement.roll_set() + entry.rollOffset() + mirrorYawOffset) * mirrorSign,
                                        appearance.primary.glows(),
                                        appearance.primary.color_rgba()),
                                pos.x, pos.y, pos.z, 0.0D, 0.0D, 0.0D);
                    }
                    if (appearance.secondary != null) {
                        mob.level().addParticle(new SlashParticleEffect(
                                        particle.top(),
                                        weaponRange,
                                        pitch + placement.pitch_addition(),
                                        yaw,
                                        placement.local_yaw() * mirrorSign,
                                        (placement.roll_set() + entry.rollOffset() + mirrorYawOffset) * mirrorSign,
                                        appearance.secondary.glows(),
                                        appearance.secondary.color_rgba()),
                                pos.x, pos.y, pos.z, 0.0D, 0.0D, 0.0D);
                    }
                }
            }
        }
    }
}
