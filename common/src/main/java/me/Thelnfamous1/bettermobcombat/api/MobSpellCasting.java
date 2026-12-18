package me.Thelnfamous1.bettermobcombat.api;

public interface MobSpellCasting {

    boolean bettermobcombat$isCastingSpell();

    boolean bettermobcombat$isHoldingForSpell();

    void bettermobcombat$setClientSpellProcess(String spellId, float speed, int length);
}
