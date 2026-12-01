package com.example.mahoragaswheels.client;

import com.example.mahoragaswheels.boss.MahoragaBossEntity;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.render.entity.MobEntityRenderer;
import net.minecraft.client.render.entity.model.BipedEntityModel;
import net.minecraft.client.render.entity.model.EntityModelLayers;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;

/** Placeholder humanoid model for the first combat test. */
final class MahoragaBossRenderer extends MobEntityRenderer<MahoragaBossEntity, BipedEntityModel<MahoragaBossEntity>> {
    private static final Identifier TEXTURE = new Identifier("minecraft", "textures/entity/zombie/husk.png");

    MahoragaBossRenderer(EntityRendererFactory.Context context) {
        super(context, new BipedEntityModel<>(context.getPart(EntityModelLayers.ZOMBIE)), 0.65f);
    }

    @Override
    protected void scale(MahoragaBossEntity entity, MatrixStack matrices, float tickDelta) {
        matrices.scale(1.75f, 1.75f, 1.75f);
    }

    @Override
    public Identifier getTexture(MahoragaBossEntity entity) {
        return TEXTURE;
    }
}
