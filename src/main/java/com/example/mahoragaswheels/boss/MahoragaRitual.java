package com.example.mahoragaswheels.boss;

import com.example.mahoragaswheels.MahoragasWheels;
import java.util.List;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

public final class MahoragaRitual implements ModInitializer {
    private static final double PARTICIPANT_RADIUS = 32.0;
    public static final Item BROKEN_CROSSBAR = MahoragasWheels.registerItem(
            "broken_dharma_crossbar", Item::new, new Item.Properties().rarity(Rarity.RARE).fireResistant());

    static final net.minecraft.server.level.TicketType PURSUIT_TICKET = ticket("pursuit");
    static final net.minecraft.server.level.TicketType FOLLOW_TICKET = ticket("companion_flight");

    private static net.minecraft.server.level.TicketType ticket(String name) {
        return Registry.register(BuiltInRegistries.TICKET_TYPE, Identifier.fromNamespaceAndPath(MahoragasWheels.MOD_ID, name),
                new net.minecraft.server.level.TicketType(40, net.minecraft.server.level.TicketType.FLAG_LOADING
                        | net.minecraft.server.level.TicketType.FLAG_SIMULATION));
    }

    public static final EntityType<MahoragaBossEntity> BOSS = Registry.register(
            BuiltInRegistries.ENTITY_TYPE, Identifier.fromNamespaceAndPath(MahoragasWheels.MOD_ID, "mahoraga_boss"),
            EntityType.Builder.<MahoragaBossEntity>of(MahoragaBossEntity::new, MobCategory.MONSTER)
                    .sized(1.3f, 3.5f).clientTrackingRange(10)
                    .build(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ENTITY_TYPE, Identifier.fromNamespaceAndPath(MahoragasWheels.MOD_ID, "mahoraga_boss"))));
    public static final EntityType<MahoragaThrownBlock> THROWN_BLOCK = Registry.register(
            BuiltInRegistries.ENTITY_TYPE, Identifier.fromNamespaceAndPath(MahoragasWheels.MOD_ID, "mahoraga_thrown_block"),
            EntityType.Builder.<MahoragaThrownBlock>of(MahoragaThrownBlock::new, MobCategory.MISC)
                    .sized(0.65f, 0.65f).clientTrackingRange(8).updateInterval(1).noSave()
                    .build(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ENTITY_TYPE, Identifier.fromNamespaceAndPath(MahoragasWheels.MOD_ID, "mahoraga_thrown_block"))));
    public static final EntityType<MahoragaCompanion> COMPANION = Registry.register(
            BuiltInRegistries.ENTITY_TYPE, Identifier.fromNamespaceAndPath(MahoragasWheels.MOD_ID, "mahoraga_companion"),
            EntityType.Builder.<MahoragaCompanion>of(MahoragaCompanion::new, MobCategory.CREATURE)
                    .sized(1.05f, 2.5f).clientTrackingRange(8).noSave()
                    .build(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ENTITY_TYPE, Identifier.fromNamespaceAndPath(MahoragasWheels.MOD_ID, "mahoraga_companion"))));

    @Override
    public void onInitialize() {
        FabricDefaultAttributeRegistry.register(BOSS, MahoragaBossEntity.createAttributes());
        FabricDefaultAttributeRegistry.register(COMPANION, MahoragaCompanion.createAttributes());
        CompanionShadows.register();
        ServerTickEvents.END_LEVEL_TICK.register(world -> RitualBattles.get(world).tick(world));
        ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
            if (entity instanceof ServerPlayer player) {
                ServerLevel world = player.level();
                RitualBattles.get(world).onPlayerDeath(world, player, source);
                CompanionShadows.get(world).forgetAttacker(player.getUUID());
            }
        });
        UseBlockCallback.EVENT.register((player, world, hand, hit) -> {
            ItemStack stack = player.getItemInHand(hand);
            BlockPos center = hit.getBlockPos();
            if (player.isSpectator() || !player.isShiftKeyDown() || !stack.is(Items.AMETHYST_SHARD)
                    || !world.getBlockState(center).is(Blocks.CHISELED_DEEPSLATE)) {
                return InteractionResult.PASS;
            }
            if (world instanceof ServerLevel serverWorld && player instanceof ServerPlayer serverPlayer) {
                summon(serverWorld, serverPlayer, center, stack);
            }
            return InteractionResult.SUCCESS;
        });
    }

    private static void summon(ServerLevel world, ServerPlayer player, BlockPos center, ItemStack catalyst) {
        if (!world.mayInteract(player, center)) {
            tell(player, "protected");
            return;
        }
        if (!matchesAltar(world, center)) {
            tell(player, "incomplete");
            return;
        }
        if (world.getDifficulty() == Difficulty.PEACEFUL) {
            tell(player, "peaceful");
            return;
        }

        RitualBattles battles = RitualBattles.get(world);
        if (battles.isOccupied(center)) {
            tell(player, "active");
            return;
        }
        long remaining = battles.remaining(center, world.getGameTime());
        if (remaining > 0) {
            long seconds = (remaining + 19) / 20;
            player.sendOverlayMessage(Component.translatable("ritual.mahoragas_wheels.cooldown", seconds / 60, seconds % 60));
            return;
        }
        Vec3 altarCenter = Vec3.atCenterOf(center);
        List<ServerPlayer> participants = world.getPlayers(candidate -> candidate.isAlive()
                && !candidate.isCreative() && !candidate.isSpectator()
                && candidate.distanceToSqr(altarCenter) <= PARTICIPANT_RADIUS * PARTICIPANT_RADIUS);
        if (participants.isEmpty()) {
            tell(player, "no_participants");
            return;
        }
        MahoragaBossEntity boss = BOSS.create(world, net.minecraft.world.entity.EntitySpawnReason.TRIGGERED);
        if (boss == null) {
            tell(player, "blocked");
            return;
        }
        Vec3 spawn = positionBoss(world, boss, center, player.getDirection());
        if (spawn == null) {
            tell(player, "blocked");
            return;
        }
        boss.beginBattle(center, participants);
        if (!world.addFreshEntity(boss)) {
            tell(player, "blocked");
            return;
        }
        battles.recordSummon(center, world.getGameTime());
        battles.start(center, boss.getUUID(), boss.chunkPosition(), boss.remainingParticipants());
        if (!player.getAbilities().instabuild) {
            catalyst.shrink(1);
        }
        world.sendParticles(ParticleTypes.SOUL, spawn.x, spawn.y + 0.7, spawn.z, 42, 0.65, 0.7, 0.65, 0.06);
        world.playSound(null, center, SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.HOSTILE, 1.5f, 0.7f);
        tell(player, "success");
    }

    private static Vec3 positionBoss(ServerLevel world, MahoragaBossEntity boss, BlockPos center, Direction facing) {
        Direction side = facing;
        for (int i = 0; i < 4; i++, side = side.getClockWise()) {
            BlockPos floor = center.relative(side, 3);
            Vec3 spawn = trySpawnPosition(world, boss, floor, side);
            if (spawn == null) {
                spawn = trySpawnPosition(world, boss, floor.below(), side);
            }
            if (spawn != null) {
                return spawn;
            }
        }
        return null;
    }

    private static Vec3 trySpawnPosition(ServerLevel world, MahoragaBossEntity boss, BlockPos floor, Direction side) {
        if (!world.isInWorldBounds(floor.above(4)) || !world.getWorldBorder().isWithinBounds(floor)
                || !world.getBlockState(floor).isFaceSturdy(world, floor, Direction.UP)) {
            return null;
        }
        Vec3 spawn = Vec3.atBottomCenterOf(floor.above());
        boss.snapTo(spawn.x, spawn.y, spawn.z, side.getOpposite().toYRot(), 0.0f);
        return world.noCollision(boss) && world.getEntities(boss, boss.getBoundingBox(),
                entity -> entity.isAlive() && entity.canBeCollidedWith(boss)).isEmpty() ? spawn : null;
    }

    private static boolean matchesAltar(Level world, BlockPos center) {
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dz == 0) {
                    continue;
                }
                BlockPos base = center.offset(dx, 0, dz);
                if (!world.getBlockState(base).is(Blocks.DEEPSLATE_BRICKS)) {
                    return false;
                }
                if (dx != 0 && dz != 0 && (!world.getBlockState(base.above()).is(Blocks.POLISHED_DEEPSLATE_WALL)
                        || !world.getBlockState(base.above(2)).is(Blocks.POLISHED_DEEPSLATE_WALL))) {
                    return false;
                }
            }
        }
        return true;
    }

    private static void tell(Player player, String key) {
        player.sendOverlayMessage(Component.translatable("ritual.mahoragas_wheels." + key));
    }
}
