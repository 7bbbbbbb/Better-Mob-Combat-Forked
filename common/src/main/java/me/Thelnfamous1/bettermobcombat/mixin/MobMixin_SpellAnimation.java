package me.Thelnfamous1.bettermobcombat.mixin;

import dev.kosmx.playerAnim.api.layered.AnimationStack;
import dev.kosmx.playerAnim.api.layered.KeyframeAnimationPlayer;
import dev.kosmx.playerAnim.api.layered.modifier.AbstractFadeModifier;
import dev.kosmx.playerAnim.api.layered.modifier.AdjustmentModifier;
import dev.kosmx.playerAnim.core.data.KeyframeAnimation;
import dev.kosmx.playerAnim.core.util.Ease;
import dev.kosmx.playerAnim.core.util.Vec3f;
import dev.kosmx.playerAnim.impl.IAnimatedPlayer;
import dev.kosmx.playerAnim.minecraftApi.PlayerAnimationRegistry;
import me.Thelnfamous1.bettermobcombat.Constants;
import me.Thelnfamous1.bettermobcombat.api.MobSpellAnimation;
import me.Thelnfamous1.bettermobcombat.client.animation.MobSpellAnimationSubStack;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Optional;

@Mixin(value = Mob.class)
public abstract class MobMixin_SpellAnimation extends LivingEntity implements IAnimatedPlayer, MobSpellAnimation {

    @Unique
    private final MobSpellAnimationSubStack bettermobcombat$castingAnimation = new MobSpellAnimationSubStack(this.bettermobcombat$createPitchAdjustment());
    @Unique
    private final MobSpellAnimationSubStack bettermobcombat$releaseAnimation = new MobSpellAnimationSubStack(this.bettermobcombat$createPitchAdjustment());
    @Unique
    private final MobSpellAnimationSubStack bettermobcombat$miscAnimation = new MobSpellAnimationSubStack(this.bettermobcombat$createPitchAdjustment());

    protected MobMixin_SpellAnimation(EntityType<? extends Mob> $$0, Level $$1) {
        super($$0, $$1);
    }

    @Inject(method = {"<init>"}, at = {@At("TAIL")})
    private void post_init_spellAnimation(EntityType<?> $$0, Level $$1, CallbackInfo ci) {
        AnimationStack stack = this.getAnimationStack();
        // Same layer priorities Spell Engine uses for players, all below Better Mob Combat's attack animation
        stack.addAnimLayer(950, this.bettermobcombat$releaseAnimation.base);
        stack.addAnimLayer(900, this.bettermobcombat$castingAnimation.base);
        stack.addAnimLayer(200, this.bettermobcombat$miscAnimation.base);
    }

    @Unique
    private AdjustmentModifier bettermobcombat$createPitchAdjustment() {
        return new AdjustmentModifier((partName) -> {
            float pitch = (float) Math.toRadians(this.getXRot() / 2.0F);
            float rotationX;
            switch (partName) {
                case "body", "rightLeg", "leftLeg" -> rotationX = -pitch;
                case "rightArm", "leftArm" -> rotationX = pitch;
                default -> {
                    return Optional.empty();
                }
            }
            return Optional.of(new AdjustmentModifier.PartModifier(new Vec3f(rotationX, 0.0F, 0.0F), new Vec3f(0.0F, 0.0F, 0.0F)));
        });
    }

    @Override
    public void bettermobcombat$playSpellAnimation(int type, String name, float speed) {
        if (!this.level().isClientSide) {
            return;
        }
        try {
            MobSpellAnimationSubStack stack = switch (type) {
                case MobSpellAnimation.CASTING -> this.bettermobcombat$castingAnimation;
                case MobSpellAnimation.RELEASE -> this.bettermobcombat$releaseAnimation;
                default -> this.bettermobcombat$miscAnimation;
            };
            if (name != null && !name.isEmpty()) {
                KeyframeAnimation animation = (KeyframeAnimation) PlayerAnimationRegistry.getAnimation(ResourceLocation.parse(name));
                if (animation == null) {
                    Constants.LOG.warn("No player animation registered for spell animation `{}`", name);
                    return;
                }
                KeyframeAnimation.AnimationBuilder copy = animation.mutableCopy();
                if (this.getVehicle() != null) {
                    // A riding mob keeps its legs in the riding pose
                    copy.rightLeg.pitch.setEnabled(false);
                    copy.rightLeg.roll.setEnabled(false);
                    copy.rightLeg.yaw.setEnabled(false);
                    copy.leftLeg.pitch.setEnabled(false);
                    copy.leftLeg.roll.setEnabled(false);
                    copy.leftLeg.yaw.setEnabled(false);
                }
                copy.torso.fullyEnablePart(true);
                copy.head.pitch.setEnabled(false);
                copy.head.yaw.setEnabled(true);
                boolean mirror = ((Mob) (Object) this).isLeftHanded();
                if (type == MobSpellAnimation.MISC) {
                    mirror = this.random.nextBoolean();
                }
                int fadeIn = copy.beginTick;
                stack.mirror.setEnabled(mirror);
                stack.base.replaceAnimationWithFade(
                        AbstractFadeModifier.standardFadeIn(fadeIn, Ease.INOUTSINE),
                        new KeyframeAnimationPlayer(copy.build(), 0));
                stack.speed.speed = speed;
            } else {
                int fadeOutLength = 5;
                stack.base.replaceAnimationWithFade(AbstractFadeModifier.standardFadeIn(fadeOutLength, Ease.INOUTSINE), null);
                if (stack.adjustment != null) {
                    stack.adjustment.fadeOut(fadeOutLength);
                }
                stack.speed.speed = 1.0F;
            }
        } catch (Exception e) {
            Constants.LOG.error("Could not play spell animation {} on {}", name, this, e);
        }
    }
}
