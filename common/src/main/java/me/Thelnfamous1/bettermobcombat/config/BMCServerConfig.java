package me.Thelnfamous1.bettermobcombat.config;

import com.google.gson.Gson;
import com.mojang.serialization.JsonOps;
import me.shedaniel.autoconfig.ConfigData;
import me.shedaniel.autoconfig.annotation.Config;
import me.shedaniel.autoconfig.annotation.ConfigEntry;
import me.shedaniel.cloth.clothconfig.shadowed.blue.endless.jankson.Comment;
import net.bettercombat.logic.TargetHelper;
import net.minecraft.Util;

import java.util.LinkedHashMap;

@Config(
    name = "server"
)
public class BMCServerConfig implements ConfigData {
    private static final Gson GSON = new Gson();
    @Comment("The additional attack cooldown applied to a mob, in ticks, after it launches a Better Combat attack. \nIn vanilla, there is usually a delay of 20 ticks between a mob's attacks.")
    @ConfigEntry.BoundedDiscrete(
            max = 100L
    )
    public int mob_additional_attack_cooldown = 17;
    @Comment("The amount of ticks before a Better Combat attack animation of a mob does damage.")
    @ConfigEntry.BoundedDiscrete(
            max = 20L
    )
    public int mob_attack_damage_delay = 2;
    @Comment("The amount to add to the \"upswing_multiplier\" config value when calculating a mob's Better Combat attack upswing.  \nA value of 0.0 means the upswing will be at normal speed. \nA value of 0.5 means the upswing will be 50% longer. \nNOTE: The total upswing multiplier will be clamped between 0.2 and 1.0.")
    public float mob_additional_upswing_multiplier = 0.0F;
    @Comment("The amount to scale a mob's attack range by when determining when they should launch a Better Combat attack. \nA value of 0.5 means attack swings are triggered when the target is up to 50% of the attack range away from the mob. \nA value of 1 means attack swings are triggered when the target is up to the full attack range away from the mob. \nNOTE: This does not affect the range of the mob's attack during the point of damage application.")
    public float mob_begin_attack_range_multiplier = 1.0F;
    @Comment("Makes mobs stay in place while they attack using the Better Combat system. \nThe lock starts when a mob begins an attack and ends once the attack's damage has been applied. \nKnockback and other external forces still move the mob. Mobs riding another entity are never locked. \nIf disabled, mobs are free to keep moving while they wind up and swing (subject to Better Combat's own \"movement_speed_while_attacking\" setting).")
    public boolean lock_movement_while_attacking = true;
    @Comment("Only used if \"lock_movement_while_attacking\" is enabled. \nExtends the movement lock through the rest of the swing animation (the recovery after the damage has been applied), rather than ending it as soon as the damage is applied.")
    public boolean lock_movement_during_recovery = false;
    @Comment("Spawns Better Combat's weapon trail particles for mob weapon swings, the same way they are shown for players. \nThe trail is only shown to clients that have \"isShowingWeaponTrails\" enabled in their Better Combat client config. \nThe trail is timed to the hit frame of the swing animation, not to the (optionally delayed) damage application.")
    public boolean mob_weapon_trails = true;
    @Comment("Spell Engine compatibility: lets mobs cast the spells of the weapon they are holding (e.g. the default spells of a Wizards staff) at their attack target. \nMobs only cast harmful spells at their target, or helpful self spells (heals are only cast while hurt). \nHas no effect if Spell Engine is not installed.")
    public boolean mob_weapon_spells = true;
    @Comment("Only used if \"mob_weapon_spells\" is enabled. \nAutomatically blacklists all GeckoLib animated mobs from casting the spells of their weapons, since the spell animations cannot be played on them.")
    public boolean blacklist_geckolib_mobs_from_spellcasting = true;
    @Comment("Only used if \"mob_weapon_spells\" is enabled. \nControls which mobs are blacklisted from casting the spells of their weapons. \nHelpful if certain modded mobs can already cast spells on their own, which would make them cast twice.")
    public String[] mob_spell_cast_blacklist = new String[]{};
    @Comment("Only used if \"mob_weapon_spells\" is enabled. \nAllows the spell blacklist to instead be used as a whitelist.")
    public boolean mob_spell_blacklist_as_whitelist = false;
    @Comment("Only used if \"mob_weapon_spells\" is enabled. \nHow often, in ticks, a mob that is fighting considers casting a spell of its weapon.")
    @ConfigEntry.BoundedDiscrete(
            min = 1L,
            max = 200L
    )
    public int mob_spell_check_interval = 20;
    @Comment("Only used if \"mob_weapon_spells\" is enabled. \nThe chance, from 0.0 to 1.0, that a mob casts a spell each time it considers it (see \"mob_spell_check_interval\") and one is available.")
    public float mob_spell_cast_chance = 0.5F;
    @Comment("Only used if \"mob_weapon_spells\" is enabled. \nScales the cooldown that mobs get after casting a spell. 1.0 is the spell's own cooldown, 2.0 doubles it, 0.5 halves it.")
    public float mob_spell_cooldown_multiplier = 1.0F;
    @Comment("Only used if \"mob_weapon_spells\" is enabled. \nThe amount of ticks a mob waits before an \"Instant Cast\" spell of its weapon goes off (20 ticks = 1 second). \nMeanwhile it plays a casting animation, so that players have time to react.")
    @ConfigEntry.BoundedDiscrete(
            max = 100L
    )
    public int mob_instant_cast_delay = 15;
    @Comment("Only used if \"mob_weapon_spells\" is enabled. \nPlays a cue sound when a mob prepares an instant spell (see \"mob_instant_cast_delay\"), or starts casting a spell that has no casting sound of its own.")
    public boolean mob_spell_cue_sound = true;
    @Comment("Controls which mobs are blacklisted from using the Better Combat system. \nHelpful if certain mobs aren't able to properly animate Better Combat attacks.")
    public String[] mob_blacklist = new String[]{"minecraft:fox"};

    @Comment("Allows the mob blacklist to instead be used as a whitelist. \nThis makes it so that only mobs in the whitelist can use the Better Combat system.")
    public boolean mob_blacklist_as_whitelist = false;
    @Comment("Automatically blacklists mobs detected to be using a GeckoLib model from using the Better Combat system. \nGeckoLib models are not supported by Mob Player Animator, and therefore won't animate Better Combat attacks.")
    public boolean geckolib_mobs_blacklisted = true;
    @Comment("Determines if mobs that are assigned to scoreboard teams will only respect scoreboard team ally checks and ignore any other checks.")
    public boolean team_mobs_only_respect_teams = false;
    @Comment("Allows mobs to perform the vanilla check for allies. This allows for certain mobs, such as Illagers, to recognize each other as natural allies. \nIf this check fails or is disabled, the system will move on to entity type checks.")
    public boolean mobs_check_for_vanilla_allies = true;
    @Comment("Allows mobs to check if they are the same entity type as the target. This allows for mobs with identical entity types (such as two Zombified Piglins) to recognize each other as natural allies. \nIf this check fails or is disabled, the system will move on to mob type checks.")
    public boolean mobs_check_for_same_entity_type = true;
    @Comment("Allows mobs to check if they are the same mob type as the target. This allows for mobs with identical mob types (such as two Undead) to recognize each other as natural allies. \nIf this check fails or is disabled, the system will move on to Better Mob Combat target relation checks.")
    public boolean mobs_check_for_same_mob_type = true;
    @Comment("""
            Relations determine when mobs' undirected weapon swings (cleaves) will hurt another entity (target).\

            - `FRIENDLY` - The target can never be damaged by the mob.\

            - `NEUTRAL` - The target can be damaged only if the mob is directly targeting it.\

            - `HOSTILE` - The target can be damaged if located within the weapon swing area.\

            (NOTE: Vanilla sweeping can still hit targets, if not disabled via `allow_sweeping`)\


            The various relation related configs are being checked in the following order:\

            - `mob_relations`
            - `mob_relations_to_passives`\

            - `mob_relations_to_hostiles`\

            - `mob_relations_to_other`\

            (The first relation to be found for the target will be applied. If no relation is found, it will default to HOSTILE.)\
            
            Use a JSON validator such as https://jsonlint.com/ to ensure your JSON strings are correct.
            """)
    public LinkedHashMap<String, String> mob_relations = new LinkedHashMap<String, String>() {
        {
            this.put("guardvillagers:guard", encodeMobRelationMap(Util.make(new LinkedHashMap<>(), BMCServerConfig::addDefaultVillagerAllyRelations)));
            this.put("recruits:recruit", encodeMobRelationMap(Util.make(new LinkedHashMap<>(), BMCServerConfig::addDefaultVillagerAllyRelations)));
            this.put("recruits:bowman", encodeMobRelationMap(Util.make(new LinkedHashMap<>(), BMCServerConfig::addDefaultVillagerAllyRelations)));
            this.put("recruits:recruit_shieldman", encodeMobRelationMap(Util.make(new LinkedHashMap<>(), BMCServerConfig::addDefaultVillagerAllyRelations)));
            this.put("recruits:nomad", encodeMobRelationMap(Util.make(new LinkedHashMap<>(), BMCServerConfig::addDefaultVillagerAllyRelations)));
            this.put("recruits:horseman", encodeMobRelationMap(Util.make(new LinkedHashMap<>(), BMCServerConfig::addDefaultVillagerAllyRelations)));
            this.put("minecraft:piglin", encodeMobRelationMap(Util.make(new LinkedHashMap<>(), BMCServerConfig::addDefaultPiglinRelations)));
            this.put("minecraft:piglin_brute", encodeMobRelationMap(Util.make(new LinkedHashMap<>(), BMCServerConfig::addDefaultPiglinRelations)));
        }
    };

    private static String encodeMobRelationMap(LinkedHashMap<String, TargetHelper.Relation> input) {
        return BMCServerConfigHelper.MOB_RELATIONS_STRING_CODEC.encodeStart(JsonOps.INSTANCE, input).result().get().toString();
    }


    @Comment("Relation to unspecified entities that are instances of PassiveEntity(Yarn)/AgeableEntity(Mojmap)")
    public LinkedHashMap<String, TargetHelper.Relation> mob_relations_to_passives = new LinkedHashMap<String, TargetHelper.Relation>();
    @Comment("Relation to unspecified entities that are instances of HostileEntity(Yarn)/MonsterEntity(Mojmap)")
    public LinkedHashMap<String, TargetHelper.Relation> mob_relations_to_hostiles = new LinkedHashMap<String, TargetHelper.Relation>();
    @Comment("Fallback relation")
    public LinkedHashMap<String, TargetHelper.Relation> mob_relations_to_other = new LinkedHashMap<String, TargetHelper.Relation>();

    public BMCServerConfig() {
    }

    private static void addDefaultVillagerAllyRelations(LinkedHashMap<String, TargetHelper.Relation> map) {
        map.put("guardvillagers:guard", TargetHelper.Relation.NEUTRAL);
        map.put("minecraft:villager", TargetHelper.Relation.NEUTRAL);
        map.put("minecraft:iron_golem", TargetHelper.Relation.NEUTRAL);
        map.put("recruits:recruit", TargetHelper.Relation.NEUTRAL);
        map.put("recruits:bowman", TargetHelper.Relation.NEUTRAL);
        map.put("recruits:recruit_shieldman", TargetHelper.Relation.NEUTRAL);
        map.put("recruits:nomad", TargetHelper.Relation.NEUTRAL);
        map.put("recruits:horseman", TargetHelper.Relation.NEUTRAL);
    }

    private static void addDefaultPiglinRelations(LinkedHashMap<String, TargetHelper.Relation> map) {
        map.put("minecraft:piglin", TargetHelper.Relation.NEUTRAL);
        map.put("minecraft:piglin_brute", TargetHelper.Relation.NEUTRAL);
    }

    public static BMCServerConfig deserialize(String json) {
        return GSON.fromJson(json, BMCServerConfig.class);
    }

    public String serialize() {
        return GSON.toJson(this);
    }
}