package me.Thelnfamous1.bettermobcombat.api;

public interface MobSpellAnimation {
    int CASTING = 0;
    int RELEASE = 1;
    int MISC = 2;

    void bettermobcombat$playSpellAnimation(int type, String name, float speed);
}
