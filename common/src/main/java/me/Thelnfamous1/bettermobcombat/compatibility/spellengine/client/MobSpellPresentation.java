package me.Thelnfamous1.bettermobcombat.compatibility.spellengine.client;

import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Mob;
import net.spell_engine.api.spell.fx.Sound;
import net.spell_engine.client.sound.SpellCastingSound;
import net.spell_engine.fx.ParticleHelper;
import net.spell_engine.internals.casting.SpellCast;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

public class MobSpellPresentation {
    @Nullable
    private String lastSoundId;
    @Nullable
    private SpellCastingSound lastSound;

    public void tick(Mob mob, @Nullable SpellCast.Process process) {
        Sound castSound = null;
        if (process != null) {
            var spell = process.spell().value();
            if (spell.active != null) {
                var cast = spell.active.cast;
                castSound = cast.sound;
                for (var batch : cast.particles) {
                    ParticleHelper.play(mob.level(), mob, mob.getYRot(), mob.getXRot(), batch);
                }
            }
        }
        this.updateSound(mob, castSound);
    }

    private void updateSound(Mob mob, @Nullable Sound castSound) {
        String soundId = castSound != null ? castSound.id() : null;
        if (!Objects.equals(soundId, this.lastSoundId)) {
            if (this.lastSound != null) {
                Minecraft.getInstance().getSoundManager().stop(this.lastSound);
                this.lastSound = null;
            }
            if (castSound != null && soundId != null && !soundId.isEmpty()) {
                var sound = new SpellCastingSound(mob, ResourceLocation.parse(soundId), castSound.volume(), castSound.randomizedPitch());
                Minecraft.getInstance().getSoundManager().play(sound);
                this.lastSound = sound;
            }
        }
        this.lastSoundId = soundId;
    }

    public boolean isIdle() {
        return this.lastSound == null && this.lastSoundId == null;
    }
}
