package me.Thelnfamous1.bettermobcombat.api;

/**
 * Client side spell animations for mobs. These are played on the same Player Animator stack that Better Mob Combat's attack
 * animations use, so Mob Player Animator renders them without any extra support.
 */
public interface MobSpellAnimation {
    int CASTING = 0;
    int RELEASE = 1;
    int MISC = 2;

    /**
     * @param type  {@link #CASTING}, {@link #RELEASE} or {@link #MISC}
     * @param name  the id of the animation, an empty name stops the animation of that type
     * @param speed the playback speed
     */
    void bettermobcombat$playSpellAnimation(int type, String name, float speed);
}
