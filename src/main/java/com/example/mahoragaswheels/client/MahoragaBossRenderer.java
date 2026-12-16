package com.example.mahoragaswheels.client;

import com.example.mahoragaswheels.MahoragasWheels;
import com.example.mahoragaswheels.boss.MahoragaCompanion;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.PoseStack.Pose;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.item.ItemModelResolver;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import com.example.mahoragaswheels.boss.MahoragaBossEntity;

final class MahoragaBossRenderer<T extends Mob> extends MobRenderer<T, MahoragaRenderState, MahoragaModel> {
    static final Identifier TEXTURE = Identifier.fromNamespaceAndPath(MahoragasWheels.MOD_ID, "textures/entity/mahoraga.png");
    private static final Identifier GROUND = Identifier.fromNamespaceAndPath("minecraft", "textures/block/white_concrete.png");
    private final ItemModelResolver items;
    private final float scale;

    MahoragaBossRenderer(EntityRendererProvider.Context context, float scale) {
        super(context, new MahoragaModel(context.bakeLayer(MahoragaModel.LAYER)), 0.53f * scale);
        this.scale = scale;
        items = context.getItemModelResolver();
        addLayer(new RenderLayer<MahoragaRenderState, MahoragaModel>(this) {
            @Override
            public void submit(PoseStack matrices, SubmitNodeCollector nodes, int light, MahoragaRenderState state, float yaw, float pitch) {
                if (state.isInvisible) return;
                var model = getParentModel();
                model.setupAnim(state);
                int overlay = getOverlayCoords(state, 0);
                model.submitBody(matrices, nodes, light, overlay, state.gold);
                if (state.defeatAge < 28) {
                    matrices.pushPose();
                    model.positionWheel(matrices);
                    matrices.rotateDegrees(Axis.XP, 90);
                    matrices.scale(1.05f, 1.05f, 1.05f);
                    state.wheel.submit(matrices, nodes, 0xF000F0, OverlayTexture.NO_OVERLAY, state.outlineColor);
                    matrices.popPose();
                }
                if (!state.held.isEmpty()) {
                    matrices.pushPose();
                    model.positionThrowItem(matrices);
                    matrices.scale(0.65f, 0.65f, 0.65f);
                    state.held.submit(matrices, nodes, light, overlay, state.outlineColor);
                    matrices.popPose();
                }
            }
        });
    }

    @Override
    public MahoragaRenderState createRenderState() { return new MahoragaRenderState(); }

    @Override
    public void extractRenderState(T entity, MahoragaRenderState state, float delta) {
        super.extractRenderState(entity, state, delta);
        model.extractPose(entity, state, delta);
        // Item components are bound after the title screen's renderer reload.
        items.updateForLiving(state.wheel, MahoragasWheels.WHEEL.getDefaultInstance(), ItemDisplayContext.NONE, entity);
        ItemStack held = ItemStack.EMPTY;
        state.defeatAge = -1;
        state.bodyScale = scale;
        state.shadow = java.util.List.of();
        if (entity instanceof MahoragaCompanion pet) {
            held = pet.inspectedItem();
            state.gold = pet.hasGoldNecklace();
            state.bodyScale *= pet.bodyScale();
        } else if (entity instanceof MahoragaBossEntity boss) {
            state.gold = boss.hasGoldNecklace();
            if (boss.motionElapsed(boss.motion(), delta) >= 2) held = boss.throwItem();
            if (boss.deathTime > 0) {
                state.defeatAge = boss.defeatAge(delta);
                state.shadow = shadowTiles(boss, state.defeatAge);
            }
        }
        items.updateForLiving(state.held, held, ItemDisplayContext.NONE, entity);
    }

    @Override
    public void submit(MahoragaRenderState state, PoseStack matrices, SubmitNodeCollector nodes, CameraRenderState camera) {
        float time = state.defeatAge;
        if (time < 0) {
            super.submit(state, matrices, nodes, camera);
            return;
        }
        if (!state.shadow.isEmpty()) {
            var tiles = state.shadow;
            nodes.submitCustomGeometry(matrices, RenderTypes.entityCutout(GROUND), (m, out) -> {
                for (var box : tiles) {
                    float y = (float)box.maxY;
                    shadowVertex(out, m, (float)box.minX, y, (float)box.minZ);
                    shadowVertex(out, m, (float)box.minX, y, (float)box.maxZ);
                    shadowVertex(out, m, (float)box.maxX, y, (float)box.maxZ);
                    shadowVertex(out, m, (float)box.maxX, y, (float)box.minZ);
                }
            });
        }
        float t = Math.clamp((time - 28) / 30, 0, 1);
        float sink = 4.4f * t * t * (3 - 2 * t);
        if (time < MahoragaBossEntity.SUBMERGED) {
            matrices.pushPose();
            matrices.translate(0, -sink, 0);
            super.submit(state, matrices, nodes, camera);
            matrices.popPose();
        }
        if (time >= 28 && time < MahoragaBossEntity.TROPHY_DROP_TICK) {
            matrices.pushPose();
            float bodyYaw = state.bodyRot;
            var groundRotation = new org.joml.Quaternionf().rotateY((float)Math.toRadians(-bodyYaw)).rotateX((float)Math.PI / 2);
            if (time < MahoragaBossEntity.SUBMERGED) {
                PoseStack attachment = new PoseStack();
                setupRotations(state, attachment, bodyYaw, state.scale);
                model.setupAnim(state);
                attachment.scale(-scale, -scale, scale);
                attachment.translate(0, -1.501, 0);
                getModel().positionWheel(attachment);
                attachment.rotate(Axis.XP.rotationDegrees(90));
                var transform = attachment.last().pose();
                var position = transform.getTranslation(new org.joml.Vector3f());
                float y = Math.max(0.10f, position.y - sink);
                float settle = Math.clamp((0.55f - y) / 0.45f, 0, 1);
                matrices.translate(position.x * (1 - settle), y, position.z * (1 - settle));
                matrices.rotate(transform.getUnnormalizedRotation(new org.joml.Quaternionf()).normalize().slerp(groundRotation, settle));
            } else {
                matrices.translate(0, 0.10f, 0);
                matrices.rotate(groundRotation);
            }
            matrices.scale(scale * 1.05f, scale * 1.05f, scale * 1.05f);
            state.wheel.submit(matrices, nodes, 0xF000F0, OverlayTexture.NO_OVERLAY, state.outlineColor);
            matrices.popPose();
        }
    }

    private java.util.List<AABB> shadowTiles(MahoragaBossEntity boss, float time) {
        float radius = Math.min(2.65f, Math.max(0, (time - 12) * 0.15f));
        if (radius == 0) return java.util.List.of();
        var center = boss.blockPosition();
        var tiles = new java.util.ArrayList<AABB>();
        for (int x = -3; x <= 3; x++) for (int z = -3; z <= 3; z++) {
            var pos = center.offset(x, 1, z);
            if (Math.hypot(pos.getX() + 0.5 - boss.getX(), pos.getZ() + 0.5 - boss.getZ()) > radius) continue;
            for (int y = 0; y < 5; y++, pos = pos.below()) {
                var shape = boss.level().getBlockState(pos).getCollisionShape(boss.level(), pos);
                if (shape.isEmpty() || pos.getY() + shape.max(net.minecraft.core.Direction.Axis.Y) > boss.getY() + 0.7) continue;
                for (var box : shape.toAabbs()) {
                    float top = (float)(pos.getY() - boss.getY() + box.maxY + 0.006);
                    float west = (float)(pos.getX() - boss.getX() + box.minX), east = (float)(pos.getX() - boss.getX() + box.maxX);
                    float north = (float)(pos.getZ() - boss.getZ() + box.minZ), south = (float)(pos.getZ() - boss.getZ() + box.maxZ);
                    tiles.add(new AABB(west, top, north, east, top, south));
                }
                break;
            }
        }
        return tiles;
    }

    private static void shadowVertex(com.mojang.blaze3d.vertex.VertexConsumer out, PoseStack.Pose m, float x, float y, float z) {
        out.addVertex(m, x, y, z).setColor(0xFF000000).setUv(0.5f, 0.5f)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(0xF000F0).setNormal(m, 0, 1, 0);
    }

    @Override
    protected float getFlipDegrees() { return 0; }

    @Override
    protected void scale(MahoragaRenderState state, PoseStack matrices) {
        matrices.scale(state.bodyScale, state.bodyScale, state.bodyScale);
    }

    @Override
    public Identifier getTextureLocation(MahoragaRenderState state) { return TEXTURE; }
}
