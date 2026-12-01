package com.example.mahoragaswheels.boss;

import com.example.mahoragaswheels.MahoragasWheels;
import java.util.List;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.block.Blocks;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.SpawnGroup;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Identifier;
import net.minecraft.util.Rarity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.Difficulty;
import net.minecraft.world.World;

public final class MahoragaRitual implements ModInitializer {
    private static final double PARTICIPANT_RADIUS = 32.0;
    public static final Item BROKEN_CROSSBAR = Registry.register(
            Registries.ITEM, new Identifier(MahoragasWheels.MOD_ID, "broken_dharma_crossbar"),
            new Item(new Item.Settings().rarity(Rarity.RARE).fireproof()));

    public static final EntityType<MahoragaBossEntity> BOSS = Registry.register(
            Registries.ENTITY_TYPE, new Identifier(MahoragasWheels.MOD_ID, "mahoraga_boss"),
            EntityType.Builder.<MahoragaBossEntity>create(MahoragaBossEntity::new, SpawnGroup.MONSTER)
                    .setDimensions(1.3f, 3.5f).maxTrackingRange(10)
                    .build(MahoragasWheels.MOD_ID + ":mahoraga_boss"));
    public static final EntityType<MahoragaThrownBlock> THROWN_BLOCK = Registry.register(
            Registries.ENTITY_TYPE, new Identifier(MahoragasWheels.MOD_ID, "mahoraga_thrown_block"),
            EntityType.Builder.<MahoragaThrownBlock>create(MahoragaThrownBlock::new, SpawnGroup.MISC)
                    .setDimensions(0.65f, 0.65f).maxTrackingRange(8).trackingTickInterval(1).disableSaving()
                    .build(MahoragasWheels.MOD_ID + ":mahoraga_thrown_block"));
    public static final EntityType<MahoragaCompanion> COMPANION = Registry.register(
            Registries.ENTITY_TYPE, new Identifier(MahoragasWheels.MOD_ID, "mahoraga_companion"),
            EntityType.Builder.<MahoragaCompanion>create(MahoragaCompanion::new, SpawnGroup.CREATURE)
                    .setDimensions(1.05f, 2.65f).maxTrackingRange(8).disableSaving()
                    .build(MahoragasWheels.MOD_ID + ":mahoraga_companion"));

    @Override
    public void onInitialize() {
        FabricDefaultAttributeRegistry.register(BOSS, MahoragaBossEntity.createAttributes());
        FabricDefaultAttributeRegistry.register(COMPANION, MahoragaCompanion.createAttributes());
        CompanionShadows.register();
        ServerTickEvents.END_WORLD_TICK.register(world -> RitualBattles.get(world).tick(world));
        ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
            if (entity instanceof ServerPlayerEntity player) {
                ServerWorld world = player.getServerWorld();
                RitualBattles.get(world).onPlayerDeath(world, player, source);
                CompanionShadows.get(world).forgetAttacker(player.getUuid());
            }
        });
        UseBlockCallback.EVENT.register((player, world, hand, hit) -> {
            ItemStack stack = player.getStackInHand(hand);
            BlockPos center = hit.getBlockPos();
            if (player.isSpectator() || !player.isSneaking() || !stack.isOf(Items.AMETHYST_SHARD)
                    || !world.getBlockState(center).isOf(Blocks.CHISELED_DEEPSLATE)) {
                return ActionResult.PASS;
            }
            if (world instanceof ServerWorld serverWorld && player instanceof ServerPlayerEntity serverPlayer) {
                summon(serverWorld, serverPlayer, center, stack);
            }
            return ActionResult.SUCCESS;
        });
    }

    private static void summon(ServerWorld world, ServerPlayerEntity player, BlockPos center, ItemStack catalyst) {
        if (!world.canPlayerModifyAt(player, center)) {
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
        Vec3d altarCenter = Vec3d.ofCenter(center);
        List<ServerPlayerEntity> participants = world.getPlayers(candidate -> candidate.isAlive()
                && !candidate.isCreative() && !candidate.isSpectator()
                && candidate.squaredDistanceTo(altarCenter) <= PARTICIPANT_RADIUS * PARTICIPANT_RADIUS);
        if (participants.isEmpty()) {
            tell(player, "no_participants");
            return;
        }
        MahoragaBossEntity boss = BOSS.create(world);
        if (boss == null) {
            tell(player, "blocked");
            return;
        }
        Vec3d spawn = positionBoss(world, boss, center, player.getHorizontalFacing());
        if (spawn == null) {
            tell(player, "blocked");
            return;
        }
        boss.beginBattle(center, participants);
        if (!world.spawnEntity(boss)) {
            tell(player, "blocked");
            return;
        }
        battles.start(center, boss.getUuid(), boss.getChunkPos(), boss.remainingParticipants());
        if (!player.getAbilities().creativeMode) {
            catalyst.decrement(1);
        }
        world.spawnParticles(ParticleTypes.SOUL, spawn.x, spawn.y + 0.7, spawn.z, 42, 0.65, 0.7, 0.65, 0.06);
        world.playSound(null, center, SoundEvents.BLOCK_AMETHYST_BLOCK_RESONATE, SoundCategory.HOSTILE, 1.5f, 0.7f);
        tell(player, "success");
    }

    private static Vec3d positionBoss(ServerWorld world, MahoragaBossEntity boss, BlockPos center, Direction facing) {
        Direction side = facing;
        for (int i = 0; i < 4; i++, side = side.rotateYClockwise()) {
            BlockPos floor = center.offset(side, 3);
            Vec3d spawn = trySpawnPosition(world, boss, floor, side);
            if (spawn == null) {
                spawn = trySpawnPosition(world, boss, floor.down(), side);
            }
            if (spawn != null) {
                return spawn;
            }
        }
        return null;
    }

    private static Vec3d trySpawnPosition(ServerWorld world, MahoragaBossEntity boss, BlockPos floor, Direction side) {
        if (!world.isInBuildLimit(floor.up(4)) || !world.getWorldBorder().contains(floor)
                || !world.getBlockState(floor).isSideSolidFullSquare(world, floor, Direction.UP)) {
            return null;
        }
        Vec3d spawn = Vec3d.ofBottomCenter(floor.up());
        boss.refreshPositionAndAngles(spawn.x, spawn.y, spawn.z, side.getOpposite().asRotation(), 0.0f);
        return world.isSpaceEmpty(boss) && world.getOtherEntities(boss, boss.getBoundingBox(),
                entity -> entity.isAlive() && entity.isCollidable()).isEmpty() ? spawn : null;
    }

    private static boolean matchesAltar(World world, BlockPos center) {
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dz == 0) {
                    continue;
                }
                BlockPos base = center.add(dx, 0, dz);
                if (!world.getBlockState(base).isOf(Blocks.DEEPSLATE_BRICKS)) {
                    return false;
                }
                if (dx != 0 && dz != 0 && (!world.getBlockState(base.up()).isOf(Blocks.POLISHED_DEEPSLATE_WALL)
                        || !world.getBlockState(base.up(2)).isOf(Blocks.POLISHED_DEEPSLATE_WALL))) {
                    return false;
                }
            }
        }
        return true;
    }

    private static void tell(PlayerEntity player, String key) {
        player.sendMessage(Text.translatable("ritual.mahoragas_wheels." + key), true);
    }
}
