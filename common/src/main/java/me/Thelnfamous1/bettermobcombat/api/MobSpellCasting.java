package me.Thelnfamous1.bettermobcombat.api;

/**
 * Implemented on every {@link net.minecraft.world.entity.Mob} when Spell Engine is installed, see the Spell Engine
 * compatibility. Deliberately free of Spell Engine types so that Better Mob Combat's own code can use it safely.
 */
public interface MobSpellCasting {

    /**
     * @return true while the mob is casting a spell: on the server while a cast is in progress,
     * on the client while the server has told it that the mob is casting.
     */
    boolean bettermobcombat$isCastingSpell();

    /**
     * @return true while the mob is casting a spell that needs it to stand still, which is almost every spell.
     * Spells that are cast while moving, like a whirlwind, make this false while {@link #bettermobcombat$isCastingSpell()} is true.
     */
    boolean bettermobcombat$isHoldingForSpell();

    /**
     * Client only: updates the spell the mob is shown to be casting.
     *
     * @param spellId the id of the spell, or an empty string if the mob is no longer casting
     */
    void bettermobcombat$setClientSpellProcess(String spellId, float speed, int length);
}
