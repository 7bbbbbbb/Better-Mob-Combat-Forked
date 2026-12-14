package me.Thelnfamous1.bettermobcombat.compatibility.spellengine;

import net.minecraft.core.Holder;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.spell_engine.api.spell.Spell;

public interface MobSpellEvents {

    void bettermobcombat$onSpellImpact(Holder<Spell> spell, Spell.Impact impact, Entity target);

    void bettermobcombat$onDamageTaken(DamageSource source, float amount);
}
