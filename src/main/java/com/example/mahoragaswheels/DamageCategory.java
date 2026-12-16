package com.example.mahoragaswheels;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.EvokerFangs;
import net.minecraft.world.entity.projectile.hurtingprojectile.LargeFireball;
import org.jetbrains.annotations.Nullable;

/** 14 шкал адаптации. Две из них (игроки) ведутся отдельно для каждого UUID. */
public enum DamageCategory {
    MOBS("mobs", "ударам мобов"),
    PLAYERS("players", "ударам игрока"),
    MOB_PROJECTILES("mob_projectiles", "снарядам мобов"),
    PLAYER_PROJECTILES("player_projectiles", "снарядам игрока"),
    FIRE("fire", "огню"),
    EXPLOSIONS("explosions", "взрывам"),
    DROWNING("drowning", "утоплению"),
    FALL("fall", "падению"),
    FALLING_BLOCKS("falling_blocks", "падающим блокам"),
    POTIONS("potions", "ядам и зельям"),
    HUNGER("hunger", "голоду"),
    BLOCKS("blocks", "урону от блоков"),
    NATURE("nature", "природным явлениям"),
    MAGIC("magic", "магии");

    private static final List<DamageCategory> FIXED_CATEGORIES = Arrays.stream(values())
            .filter(category -> !category.isPlayerSpecific()).toList();

    public final String id;
    /** Фраза после слова «к»: «к огню», «к взрывам» */
    public final String phrase;

    DamageCategory(String id, String phrase) {
        this.id = id;
        this.phrase = phrase;
    }

    public boolean isPlayerSpecific() {
        return this == PLAYERS || this == PLAYER_PROJECTILES;
    }

    public static List<DamageCategory> fixedCategories() {
        return FIXED_CATEGORIES;
    }

    @Nullable
    public static DamageCategory byId(String id) {
        for (DamageCategory c : values()) {
            if (c.id.equals(id)) {
                return c;
            }
        }
        return null;
    }

    public record Result(DamageCategory category, @Nullable UUID uuid, @Nullable String name) {
        /** Ключ в NBT: «fire» или «players:&lt;uuid&gt;» */
        public String key() {
            return uuid == null ? category.id : category.id + ":" + uuid;
        }

        /** «огню» или «ударам игрока Steve» */
        public String phrase() {
            return name == null ? category.phrase : category.phrase + " " + name;
        }
    }

    private static Result plain(DamageCategory c) {
        return new Result(c, null, null);
    }

    private static Result byAttacker(DamageCategory mobCat, DamageCategory playerCat, @Nullable Entity attacker) {
        if (attacker instanceof Player p) {
            return new Result(playerCat, p.getUUID(), p.getName().getString());
        }
        return plain(mobCat);
    }

    /** Определяет шкалу по источнику урона. null = урон не адаптируется. */
    @Nullable
    public static Result classify(DamageSource source) {
        // Пустота и /kill не адаптируются
        if (source.is(DamageTypes.FELL_OUT_OF_WORLD) || source.is(DamageTypes.GENERIC_KILL)) {
            return null;
        }

        Entity attacker = source.getEntity();
        Entity direct = source.getDirectEntity();

        // Большие огненные шары (гаст) считаем взрывами, малые (ифрит) снарядами
        if (source.is(DamageTypes.FIREBALL) || source.is(DamageTypes.UNATTRIBUTED_FIREBALL)) {
            if (direct instanceof LargeFireball) {
                return plain(EXPLOSIONS);
            }
            return byAttacker(MOB_PROJECTILES, PLAYER_PROJECTILES, attacker);
        }
        if (source.is(DamageTypeTags.IS_PROJECTILE)) {
            return byAttacker(MOB_PROJECTILES, PLAYER_PROJECTILES, attacker);
        }
        if (source.is(DamageTypeTags.IS_EXPLOSION)) {
            return plain(EXPLOSIONS);
        }
        if (source.is(DamageTypes.FALLING_BLOCK) || source.is(DamageTypes.FALLING_ANVIL)
                || source.is(DamageTypes.FALLING_STALACTITE)) {
            return plain(FALLING_BLOCKS);
        }
        if (source.is(DamageTypeTags.IS_FALL) || source.is(DamageTypes.STALAGMITE)
                || source.is(DamageTypes.FLY_INTO_WALL)) {
            return plain(FALL);
        }
        if (source.is(DamageTypeTags.IS_FIRE)) {
            return plain(FIRE);
        }
        if (source.is(DamageTypeTags.IS_DROWNING)) {
            return plain(DROWNING);
        }
        if (source.is(DamageTypes.STARVE)) {
            return plain(HUNGER);
        }
        if (source.is(DamageTypes.CACTUS) || source.is(DamageTypes.SWEET_BERRY_BUSH)
                || source.is(DamageTypes.IN_WALL)) {
            return plain(BLOCKS);
        }
        if (source.is(DamageTypes.FREEZE) || source.is(DamageTypes.LIGHTNING_BOLT)) {
            return plain(NATURE);
        }
        if (source.is(DamageTypes.WITHER) || source.is(DamageTypes.DRAGON_BREATH)
                || source.is(DamageTypes.SONIC_BOOM)) {
            return plain(MAGIC);
        }
        if (source.is(DamageTypes.MAGIC)) {
            return plain(POTIONS);
        }
        if (source.is(DamageTypes.INDIRECT_MAGIC)) {
            // клыки эвокера считаем ударами мобов, остальное (зелья) ядами и зельями
            if (direct instanceof EvokerFangs) {
                return plain(MOBS);
            }
            return plain(POTIONS);
        }
        if (source.is(DamageTypes.THORNS) || source.is(DamageTypes.PLAYER_ATTACK)
                || source.is(com.example.mahoragaswheels.itadori.ItadoriCombat.FIST)) {
            return byAttacker(MOBS, PLAYERS, attacker);
        }
        if (source.is(DamageTypes.MOB_ATTACK) || source.is(DamageTypes.MOB_ATTACK_NO_AGGRO)
                || source.is(DamageTypes.STING)) {
            return plain(MOBS);
        }
        return null;
    }
}
