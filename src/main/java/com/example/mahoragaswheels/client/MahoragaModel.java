package com.example.mahoragaswheels.client;

import com.example.mahoragaswheels.MahoragasWheels;
import com.example.mahoragaswheels.boss.MahoragaBossEntity;
import com.example.mahoragaswheels.boss.MahoragaCompanion;
import net.minecraft.client.model.ModelData;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.model.ModelPartBuilder;
import net.minecraft.client.model.ModelPartData;
import net.minecraft.client.model.ModelTransform;
import net.minecraft.client.model.TexturedModelData;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.client.render.entity.model.EntityModelLayer;
import net.minecraft.client.render.entity.model.SinglePartEntityModel;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;

final class MahoragaModel<T extends MobEntity> extends SinglePartEntityModel<T> {
    static final EntityModelLayer LAYER = new EntityModelLayer(new Identifier(MahoragasWheels.MOD_ID, "mahoraga"), "main");
    static final float WHEEL_TILT = -20.0f * MathHelper.RADIANS_PER_DEGREE;
    private static final int GOLD = 3, TEETH = 5, LIGHT_GOLD = 6;

    private final MahoragaGeometry geometry;
    private final ModelPart root;
    private final ModelPart rig;
    private final ModelPart torso;
    private final ModelPart head;
    private final ModelPart wheel;
    private final ModelPart rightArm;
    private final ModelPart leftArm;
    private final ModelPart rightLeg;
    private final ModelPart leftLeg;
    private final ModelPart rightWing;
    private final ModelPart leftWing;

    MahoragaModel(ModelPart root) {
        this.root = root;
        geometry = new MahoragaGeometry(root);
        rig = root.getChild("rig");
        torso = rig.getChild("torso");
        head = torso.getChild("head");
        wheel = head.getChild("wheel_mount").getChild("wheel");
        rightArm = torso.getChild("right_arm");
        leftArm = torso.getChild("left_arm");
        rightLeg = rig.getChild("right_leg");
        leftLeg = rig.getChild("left_leg");
        rightWing = torso.getChild("right_wing");
        leftWing = torso.getChild("left_wing");
    }

    static TexturedModelData modelData() {
        ModelData data = new ModelData();
        ModelPartData rig = joint(data.getRoot(), "rig", 0, 7, 0);
        ModelPartData torso = joint(rig, "torso", 0, 0, 0);
        ModelPartBuilder teeth = ModelPartBuilder.create();
        for (int i = 0; i < 6; i++) {
            float x = -1.53f + i * 0.53f;
            float outer = i == 0 || i == 5 ? 0.12f : 0;
            box(teeth, TEETH, x, -0.02f, -2.72f + outer, 0.44f, 0.55f + outer, 0.35f);
            box(teeth, TEETH, x + 0.035f, 0.77f, -2.65f + outer, 0.41f, 0.36f, 0.3f);
        }
        ModelPartData head = torso.addChild("head", teeth, ModelTransform.pivot(0, -17.0f, -1.52f));
        ModelPartData mount = head.addChild("wheel_mount", ModelPartBuilder.create(),
                ModelTransform.of(0, -8.7f, 0.7f, WHEEL_TILT, 0, 0));
        ModelPartBuilder boss = box(ModelPartBuilder.create(), GOLD, -1.22f, -0.84f, -1.22f, 2.44f, 1.68f, 2.44f);
        box(boss, LIGHT_GOLD, -0.76f, -1.02f, -0.76f, 1.52f, 0.25f, 1.52f);
        ModelPartData wheel = mount.addChild("wheel", boss, ModelTransform.NONE);
        for (int i = 0; i < 8; i++) {
            float angle = i * MathHelper.PI / 4;
            ModelPartBuilder spoke = box(ModelPartBuilder.create(), GOLD, -0.34f, -0.32f, -7.55f, 0.68f, 0.64f, 7.55f);
            box(spoke, LIGHT_GOLD, -0.86f, -0.8f, -8.00f, 1.72f, 1.60f, 1.60f);
            wheel.addChild("spoke_" + i, spoke, ModelTransform.rotation(0, angle, 0));
            wheel.addChild("rim_" + i, box(ModelPartBuilder.create(), GOLD, -2.63f, -0.48f, -6.68f, 5.26f, 0.96f, 0.79f),
                    ModelTransform.rotation(0, angle + MathHelper.PI / 8, 0));
        }
        for (int side : new int[]{-1, 1}) {
            String name = side < 0 ? "right" : "left";
            ModelPartData arm = joint(torso, name + "_arm", side * 7.84f, -13.6f, -0.10f);
            joint(arm, "elbow", side * 0.23f, 7.0f, 0.18f);
            ModelPartData leg = joint(rig, name + "_leg", side * 2.79f, -0.1f, 0);
            joint(leg, "knee", 0, 8.3f, -0.17f);
            ModelPartData wing = joint(torso, name + "_wing", side * 3.35f, -13.85f, 3.02f);
            joint(wing, "tip", side * 7.05f, -1.36f, 0.67f);
            joint(torso, name + "_wrap", side * 2.79f, -0.1f, 0);
            joint(torso, name + "_tie", side * 0.72f, -0.55f, -2.95f);
        }
        return TexturedModelData.of(data, 256, 256);
    }

    private static ModelPartBuilder box(ModelPartBuilder builder, int material, float x, float y, float z,
                                        float width, float height, float depth) {
        return builder.uv((material % 4) * 64, (material / 4) * 64).cuboid(x, y, z, width, height, depth);
    }

    private static ModelPartData joint(ModelPartData parent, String name, float x, float y, float z) {
        return parent.addChild(name, ModelPartBuilder.create(), ModelTransform.pivot(x, y, z));
    }

    @Override
    public ModelPart getPart() {
        return root;
    }

    @Override
    public void render(MatrixStack matrices, VertexConsumer vertices, int light, int overlay,
                       float red, float green, float blue, float alpha) {
        super.render(matrices, vertices, light, overlay, red, green, blue, alpha);
        geometry.render(matrices, vertices, light, overlay, red, green, blue, alpha);
    }

    @Override
    public void setAngles(T entity, float limbAngle, float limbDistance, float animationAge, float headYaw, float headPitch) {
        float delta = animationAge - entity.age;
        float opened = 0, angle = 0;
        if (entity instanceof MahoragaBossEntity boss) {
            opened = boss.getWingOpen(delta);
            angle = boss.getWheelAngle(animationAge);
        } else if (entity instanceof MahoragaCompanion companion) {
            opened = companion.getWingOpen(delta);
            angle = companion.getWheelAngle(animationAge);
        }
        pose(limbAngle, limbDistance, animationAge, headYaw, headPitch, angle, opened);
        if (entity instanceof MahoragaCompanion companion) {
            float windup = companion.getSlashWindup(animationAge);
            float release = companion.getSlashRelease(animationAge);
            if (release >= 0.0f) {
                if (release < 0.22f) {
                    slashPose(1 - release / 0.22f, release / 0.22f, opened);
                } else {
                    slashPose(0.0f, 1.0f - (release - 0.22f) / 0.78f, opened);
                }
                return;
            }
            if (windup > 0) {
                slashPose(windup, 0.0f, opened);
                return;
            }
        }
        float sweepYaw = entity instanceof MahoragaBossEntity boss ? boss.getWideSweepYaw(animationAge) : Float.NaN;
        if (!Float.isNaN(sweepYaw)) {
            rightArm.pitch = -1.32f;
            rightArm.yaw = sweepYaw;
            rightArm.roll = 0.30f;
            torso.yaw = sweepYaw * 0.30f;
        } else if (handSwingProgress > 0.0f) {
            float swing = MathHelper.sin(handSwingProgress * MathHelper.PI);
            rightArm.pitch -= 1.45f * swing;
            torso.yaw += 0.25f * swing;
        }
    }

    void pose(float limbAngle, float limbDistance, float age, float headYaw, float headPitch, float wheelYaw, float opened) {
        root.traverse().forEach(ModelPart::resetTransform);
        wheel.yaw = wheelYaw;
        float walk = MathHelper.clamp(limbDistance, 0, 1) * (1 - opened);
        float step = MathHelper.cos(limbAngle * 0.6662f);
        float breath = MathHelper.sin(age * 0.092f);
        head.yaw = MathHelper.clamp(headYaw, -68, 68) * MathHelper.RADIANS_PER_DEGREE;
        head.pitch = MathHelper.clamp(headPitch, -48, 48) * MathHelper.RADIANS_PER_DEGREE - 0.035f;
        rig.pivotY += opened * MathHelper.sin(age * 0.22f) * 0.55f + Math.abs(step) * walk * 0.27f;
        rig.pitch = opened * 0.34f;
        torso.pitch = 0.068f + 0.015f * breath + 0.055f * walk;
        torso.yaw = step * walk * 0.095f;
        rightLeg.pitch = step * walk * 0.70f + 0.40f * opened;
        leftLeg.pitch = -step * walk * 0.70f + 0.48f * opened;
        rightLeg.roll = 0.105f * (1 - opened);
        leftLeg.roll = -rightLeg.roll;
        rightLeg.getChild("knee").pitch = Math.max(0, -step) * walk * 0.45f + 0.22f * opened;
        leftLeg.getChild("knee").pitch = Math.max(0, step) * walk * 0.45f + 0.27f * opened;
        rightLeg.getChild("knee").roll = -rightLeg.roll * 0.85f;
        leftLeg.getChild("knee").roll = -leftLeg.roll * 0.85f;
        rightLeg.yaw = 0.10f * (1 - opened);
        leftLeg.yaw = -0.10f * (1 - opened);
        rightArm.xScale = leftArm.xScale = 1.10f;
        rightArm.zScale = leftArm.zScale = 1.08f;
        rightArm.yScale = leftArm.yScale = 1.055f;
        rightLeg.xScale = leftLeg.xScale = 1.085f;
        setDrapery(torso.getChild("right_wrap"), rightLeg, opened);
        setDrapery(torso.getChild("left_wrap"), leftLeg, opened);
        torso.getChild("left_tie").pitch = -0.13f - Math.max(0, step) * walk * 0.26f;
        torso.getChild("right_tie").pitch = -0.14f - Math.max(0, -step) * walk * 0.26f;
        rightArm.pitch = -0.075f - step * walk * 0.49f + 0.24f * opened;
        leftArm.pitch = 0.055f + step * walk * 0.49f + 0.17f * opened;
        rightArm.roll = 0.215f + 0.014f * breath + 0.27f * opened;
        leftArm.roll = -0.21f - 0.014f * breath - 0.27f * opened;
        rightArm.getChild("elbow").pitch = -0.23f - Math.max(0, step) * walk * 0.24f;
        leftArm.getChild("elbow").pitch = -0.23f - Math.max(0, -step) * walk * 0.24f;
        float flap = MathHelper.sin(age * 0.43f) * 0.19f;
        setWing(rightWing, -1, opened, flap);
        setWing(leftWing, 1, opened, flap);
    }

    private void setDrapery(ModelPart wrap, ModelPart leg, float opened) {
        wrap.pitch = leg.pitch * 0.89f - torso.pitch - opened * 0.13f;
        wrap.roll = leg.roll;
        wrap.xScale = leg.xScale;
        wrap.yaw = leg.yaw - torso.yaw * 0.85f;
    }

    private void slashPose(float load, float strike, float opened) {
        float brace = load + strike * 0.6f;
        rig.pivotY += brace * 0.60f;
        rightLeg.pitch -= 0.36f * brace;
        leftLeg.pitch -= 0.24f * brace;
        rightLeg.getChild("knee").pitch += 0.65f * brace;
        leftLeg.getChild("knee").pitch += 0.50f * brace;
        rightLeg.roll += 0.12f * brace;
        leftLeg.roll -= 0.13f * brace;

        torso.pitch += 0.19f * load + 0.08f * strike;
        torso.yaw += 0.49f * load - 0.39f * strike;
        setDrapery(torso.getChild("right_wrap"), rightLeg, opened);
        setDrapery(torso.getChild("left_wrap"), leftLeg, opened);
        head.yaw -= 0.30f * load - 0.20f * strike;
        rightArm.pitch -= 0.71f * load + 1.48f * strike;
        rightArm.yaw += -0.64f * load + 1.61f * strike;
        rightArm.roll += 0.38f * load + 0.09f * strike;
        ModelPart elbow = rightArm.getChild("elbow");
        elbow.pitch -= 0.75f * load - 0.15f * strike;
        elbow.yaw -= 0.79f * load;
        leftArm.pitch -= 0.38f * load - 0.20f * strike;
        leftArm.roll -= 0.56f * load + 0.67f * strike;
    }

    private static void setWing(ModelPart wing, int side, float opened, float flap) {
        wing.roll = side * MathHelper.lerp(opened, 1.48f, -0.37f + flap);
        wing.yaw = side * MathHelper.lerp(opened, -0.09f, -0.19f);
        ModelPart tip = wing.getChild("tip");
        tip.xScale = MathHelper.lerp(opened, 0.64f, 1.0f);
        tip.yaw = -side * (1 - opened) * 0.075f;
        tip.roll = side * MathHelper.lerp(opened, 0.27f, 0.29f - flap * 0.62f);
    }
}
