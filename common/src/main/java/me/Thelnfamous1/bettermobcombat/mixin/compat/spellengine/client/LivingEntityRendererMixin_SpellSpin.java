package me.Thelnfamous1.bettermobcombat.mixin.compat.spellengine.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import me.Thelnfamous1.bettermobcombat.api.MobSpellCasting;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.LivingEntity;
import net.spell_engine.internals.casting.SpellCaster;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LivingEntityRenderer.class)
public abstract class LivingEntityRendererMixin_SpellSpin {

    @Inject(method = "render", at = @At("HEAD"))
    private void pre_render_spellSpin(LivingEntity entity, float entityYaw, float partialTicks, PoseStack poseStack,
                                      MultiBufferSource buffer, int packedLight, CallbackInfo ci) {
        if (!(((Object) entity) instanceof MobSpellCasting casting) || !casting.bettermobcombat$isCastingSpell()
                || !(((Object) entity) instanceof SpellCaster.Entity caster)) {
            return;
        }
        var process = caster.getSpellCastProcess();
        if (process == null) {
            return;
        }
        var spell = process.spell().value();
        if (spell.active == null || spell.active.cast == null || spell.active.cast.animation_spin == 0) {
            return;
        }
        float ticks = process.spellCastTicksSoFar(entity.level().getGameTime());
        float spin = spell.active.cast.animation_spin;
        float turn = spin / (process.channelInterval(entity) / 20.0F);
        float degrees = turn * ticks + partialTicks * turn;
        poseStack.mulPose(Axis.YP.rotationDegrees(degrees));
    }
}
