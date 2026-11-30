package com.example.mahoragaswheels;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import net.minecraft.entity.Entity;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.damage.DamageTypes;
import net.minecraft.entity.mob.EvokerFangsEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.projectile.FireballEntity;
import net.minecraft.registry.tag.DamageTypeTags;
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
        if (attacker instanceof PlayerEntity p) {
            return new Result(playerCat, p.getUuid(), p.getName().getString());
        }
        return plain(mobCat);
    }

    /** Определяет шкалу по источнику урона. null = урон не адаптируется. */
    @Nullable
    public static Result classify(DamageSource source) {
        // Пустота и /kill не адаптируются
        if (source.isOf(DamageTypes.OUT_OF_WORLD) || source.isOf(DamageTypes.GENERIC_KILL)) {
            return null;
        }

        Entity attacker = source.getAttacker();
        Entity direct = source.getSource();

        // Большие огненные шары (гаст) считаем взрывами, малые (ифрит) снарядами
        if (source.isOf(DamageTypes.FIREBALL) || source.isOf(DamageTypes.UNATTRIBUTED_FIREBALL)) {
            if (direct instanceof FireballEntity) {
                return plain(EXPLOSIONS);
            }
            return byAttacker(MOB_PROJECTILES, PLAYER_PROJECTILES, attacker);
        }
        if (source.isIn(DamageTypeTags.IS_PROJECTILE)) {
            return byAttacker(MOB_PROJECTILES, PLAYER_PROJECTILES, attacker);
        }
        if (source.isIn(DamageTypeTags.IS_EXPLOSION)) {
            return plain(EXPLOSIONS);
        }
        if (source.isOf(DamageTypes.FALLING_BLOCK) || source.isOf(DamageTypes.FALLING_ANVIL)
                || source.isOf(DamageTypes.FALLING_STALACTITE)) {
            return plain(FALLING_BLOCKS);
        }
        if (source.isIn(DamageTypeTags.IS_FALL) || source.isOf(DamageTypes.STALAGMITE)
                || source.isOf(DamageTypes.FLY_INTO_WALL)) {
            return plain(FALL);
        }
        if (source.isIn(DamageTypeTags.IS_FIRE)) {
            return plain(FIRE);
        }
        if (source.isIn(DamageTypeTags.IS_DROWNING)) {
            return plain(DROWNING);
        }
        if (source.isOf(DamageTypes.STARVE)) {
            return plain(HUNGER);
        }
        if (source.isOf(DamageTypes.CACTUS) || source.isOf(DamageTypes.SWEET_BERRY_BUSH)
                || source.isOf(DamageTypes.IN_WALL)) {
            return plain(BLOCKS);
        }
        if (source.isOf(DamageTypes.FREEZE) || source.isOf(DamageTypes.LIGHTNING_BOLT)) {
            return plain(NATURE);
        }
        if (source.isOf(DamageTypes.WITHER) || source.isOf(DamageTypes.DRAGON_BREATH)
                || source.isOf(DamageTypes.SONIC_BOOM)) {
            return plain(MAGIC);
        }
        if (source.isOf(DamageTypes.MAGIC)) {
            return plain(POTIONS);
        }
        if (source.isOf(DamageTypes.INDIRECT_MAGIC)) {
            // клыки эвокера считаем ударами мобов, остальное (зелья) ядами и зельями
            if (direct instanceof EvokerFangsEntity) {
                return plain(MOBS);
            }
            return plain(POTIONS);
        }
        if (source.isOf(DamageTypes.THORNS) || source.isOf(DamageTypes.PLAYER_ATTACK)) {
            return byAttacker(MOBS, PLAYERS, attacker);
        }
        if (source.isOf(DamageTypes.MOB_ATTACK) || source.isOf(DamageTypes.MOB_ATTACK_NO_AGGRO)
                || source.isOf(DamageTypes.STING)) {
            return plain(MOBS);
        }
        return null;
    }
}
