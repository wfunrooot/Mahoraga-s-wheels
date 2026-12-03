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
import net.minecraft.client.render.entity.model.EntityModelLayer;
import net.minecraft.client.render.entity.model.SinglePartEntityModel;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;

final class MahoragaModel<T extends MobEntity> extends SinglePartEntityModel<T> {
    static final EntityModelLayer LAYER = new EntityModelLayer(new Identifier(MahoragasWheels.MOD_ID, "mahoraga"), "main");
    static final float WHEEL_TILT = -20.0f * MathHelper.RADIANS_PER_DEGREE;
    private static final int IVORY = 0, CLOTH = 1, DARK = 2, GOLD = 3, STEEL = 4, TEETH = 5, LIGHT_GOLD = 6;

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
        ModelPartData rig = child(data.getRoot(), "rig", ModelPartBuilder.create(), 0, 10, 0);
        ModelPartBuilder trunk = box(ModelPartBuilder.create(), IVORY, -8, -18, -4, 16, 11, 8);
        box(trunk, IVORY, -6, -7, -3.5f, 12, 6, 7);
        box(trunk, DARK, -7, -2, -4, 14, 3, 8);
        box(trunk, DARK, -2, -2, -4.65f, 4, 3, 1);
        for (int side : new int[]{-1, 1}) {
            float flank = side == -1 ? -7.5f : 0.6f;
            box(trunk, IVORY, flank, -17.9f, -5.3f, 6.9f, 4.1f, 2.45f);
            box(trunk, TEETH, flank + 0.65f, -17.9f, -5.9f, 5.2f, 2.25f, 1.0f);
            box(trunk, CLOTH, side == -1 ? -6.4f : 3.65f, -12.9f, -4.45f, 2.75f, 5.7f, 1.05f);
            for (int muscle = 0; muscle < 3; muscle++) {
                box(trunk, muscle % 2 == 0 ? IVORY : TEETH, side == -1 ? -3.55f : 0.45f,
                        -13.1f + muscle * 2.7f, -5.0f + muscle * 0.37f, 3.1f, 2.05f, 1.45f);
            }
            box(trunk, IVORY, side == -1 ? -6.6f : 1.3f, -17.0f, 3.45f, 5.3f, 6.55f, 1.15f);
        }
        box(trunk, IVORY, -3, -21, -2, 6, 3, 4);
        box(trunk, CLOTH, -7.4f, 0.65f, 3.0f, 14.8f, 3.3f, 2.0f);
        box(trunk, IVORY, -6.8f, 3.8f, 3.15f, 13.6f, 3.7f, 1.7f);
        box(trunk, CLOTH, -6.2f, 7.3f, 3.0f, 12.4f, 2.45f, 1.4f);
        ModelPartData torso = child(rig, "torso", trunk, 0, 0, 0);
        ModelPartBuilder face = box(ModelPartBuilder.create(), IVORY, -4, -5, -4, 8, 8, 8);
        box(face, IVORY, -3.5f, 1, -4.5f, 7, 4, 7);
        box(face, DARK, -3.1f, 1.5f, -5.0f, 6.2f, 2.55f, 1);
        box(face, CLOTH, -3.55f, 3.9f, -4.7f, 7.1f, 0.75f, 1.1f);
        for (int tooth = -2; tooth <= 2; tooth++) {
            box(face, TEETH, tooth * 1.05f - 0.35f, 1.65f, -5, 0.7f, 1, 0.5f);
            box(face, TEETH, tooth * 1.05f - 0.35f, 3.15f, -5.25f, 0.7f, 0.77f, 0.5f);
        }
        ModelPartData head = child(torso, "head", face, 0, -21, -0.5f);
        ModelPartData mount = head.addChild("wheel_mount", ModelPartBuilder.create(),
                ModelTransform.of(0, -8.5f, 1, WHEEL_TILT, 0, 0));
        ModelPartData wheel = child(mount, "wheel",
                box(ModelPartBuilder.create(), GOLD, -1.6f, -0.75f, -1.6f, 3.2f, 1.5f, 3.2f), 0, 0, 0);
        for (int spoke = 0; spoke < 8; spoke++) {
            float angle = spoke * MathHelper.PI / 4.0f;
            ModelPartBuilder beam = box(ModelPartBuilder.create(), GOLD, -0.55f, -0.55f, -7.3f, 1.1f, 1.1f, 7.3f);
            box(beam, LIGHT_GOLD, -1, -1, -8.2f, 2, 2, 2);
            wheel.addChild("spoke_" + spoke, beam, ModelTransform.rotation(0, angle, 0));
            wheel.addChild("rim_" + spoke,
                    box(ModelPartBuilder.create(), GOLD, -2.35f, -0.55f, -6.5f, 4.7f, 1.1f, 1.15f),
                    ModelTransform.rotation(0, angle + MathHelper.PI / 8.0f, 0));
        }

        for (int side : new int[]{-1, 1}) {
            String name = side < 0 ? "right" : "left";
            addHeadFins(head, name, side);
            addArm(torso, name, side);
            addLeg(rig, name, side);
            addWing(torso, name, side);
            addWrap(torso, name, side);
        }
        return TexturedModelData.of(data, 256, 256);
    }

    private static void addWrap(ModelPartData torso, String name, int side) {
        ModelPartBuilder cloth = box(ModelPartBuilder.create(), CLOTH, -3.5f, 0, -0.5f, 7, 3.4f, 1.4f);
        box(cloth, IVORY, -3.1f, 2.6f, -0.76f, 6.2f, 3.8f, 1.35f);
        box(cloth, CLOTH, -2.6f, 5.9f, -0.49f, 5.2f, 3.0f, 1.2f);
        box(cloth, IVORY, -2.2f, 8.15f, -0.39f, 4.4f, 2.2f, 1);
        torso.addChild(name + "_wrap", cloth,
                ModelTransform.of(side * 3.9f, 0.4f, -3.4f, -0.22f, side * -0.30f, side * -0.12f));
        float length = side == -1 ? 8.9f : 7.5f;
        ModelPartBuilder ties = box(ModelPartBuilder.create(), DARK, -0.67f, 0, -0.22f, 1.34f, length, 0.83f);
        box(ties, GOLD, -0.73f, length - 1.35f, -0.32f, 1.46f, 1.5f, 0.92f);
        torso.addChild(name + "_tie", ties,
                ModelTransform.of(side * 0.91f, -0.5f, -5.1f, -0.10f, 0, side * -0.035f));
    }

    private static void addHeadFins(ModelPartData head, String name, int side) {
        for (int fin = 0; fin < 2; fin++) {
            float length = fin == 0 ? 6.5f : 5.3f;
            ModelPartBuilder feathers = box(ModelPartBuilder.create(), IVORY, side < 0 ? -length : 0,
                    -0.6f, -0.75f, length, 1.4f, 1.5f);
            box(feathers, TEETH, side < 0 ? -length - 1.3f : length, -0.4f, -0.5f, 1.3f, 1, 1);
            box(feathers, CLOTH, side < 0 ? -length + 0.4f : 0.4f, 0.43f, 0.25f, length - 0.45f, 0.45f, 0.75f);
            head.addChild(name + "_fin_" + fin, feathers, ModelTransform.of(side * 3.2f,
                    fin == 0 ? -1.8f : 0.3f, -3.0f, 0, side * -0.19f, side * (fin == 0 ? -0.39f : -0.12f)));
        }
    }

    private static void addArm(ModelPartData torso, String name, int side) {
        ModelPartBuilder upper = box(ModelPartBuilder.create(), IVORY, -2.7f, -1.8f, -2.75f, 5.4f, 8.8f, 5.5f);
        box(upper, IVORY, -3.1f, -2.5f, -3.0f, 6.2f, 3.9f, 6);
        ModelPartData arm = child(torso, name + "_arm", upper, side * 9.2f, -15.0f, 0);
        ModelPartBuilder lower = box(ModelPartBuilder.create(), IVORY, -2.6f, 0, -2.5f, 5.2f, 7, 5);
        box(lower, IVORY, -2.3f, 7, -2.45f, 4.6f, 2.4f, 4.9f);
        for (int finger = -1; finger <= 1; finger++) {
            box(lower, TEETH, finger * 1.4f - 0.6f, 9.4f, -2.25f, 1.2f, 1.35f, 2.25f);
        }
        if (side < 0) {
            box(lower, DARK, -3.05f, 2, -2.85f, 6.1f, 2, 5.7f);
            box(lower, DARK, -2.9f, 5.75f, -2.77f, 5.8f, 1.25f, 5.54f);
            box(lower, STEEL, -4.0f, 1.5f, -2.3f, 1.25f, 13.0f, 3.4f);
            box(lower, TEETH, -4.1f, 1.65f, -2.35f, 0.42f, 12.6f, 0.92f);
            box(lower, TEETH, -4.0f, 14.5f, -1.85f, 1.15f, 2.2f, 2.4f);
            box(lower, STEEL, -3.99f, 16.65f, -1.45f, 1.05f, 1.3f, 1.7f);
        }
        child(arm, "elbow", lower, 0, 7, 0);
    }

    private static void addLeg(ModelPartData rig, String name, int side) {
        ModelPartBuilder thigh = box(ModelPartBuilder.create(), IVORY, -2.65f, 0, -2.55f, 5.3f, 7, 5.1f);
        box(thigh, CLOTH, -3.0f, -1.3f, -3.2f, 6, 6.8f, 5.9f);
        box(thigh, TEETH, -2.75f, 0.2f, -3.4f, 5.5f, 6.5f, 0.9f);
        ModelPartData leg = child(rig, name + "_leg", thigh, side * 3.15f, 0, 0);
        ModelPartBuilder shin = box(ModelPartBuilder.create(), IVORY, -2.25f, 0, -2.2f, 4.5f, 6, 4.4f);
        box(shin, TEETH, -2.65f, 5, -4.0f, 5.3f, 2, 6.6f);
        for (int toe = -1; toe <= 1; toe++) {
            box(shin, IVORY, toe * 1.69f - 0.75f, 5.25f, -4.63f, 1.5f, 1.75f, 1.05f);
        }
        child(leg, "knee", shin, 0, 7, 0);
    }

    private static void addWing(ModelPartData torso, String name, int side) {
        ModelPartBuilder base = box(ModelPartBuilder.create(), CLOTH, side < 0 ? -6 : 0, -1, -0.5f, 6, 3.7f, 2);
        box(base, IVORY, side < 0 ? -7 : 0, 1.4f, -0.1f, 7, 3.9f, 1.3f);
        ModelPartData wing = child(torso, name + "_wing", base, side * 5.2f, -15, 4);
        ModelPartBuilder feathers = box(ModelPartBuilder.create(), IVORY, side < 0 ? -8 : 0, -0.8f, 0, 8, 2.0f, 1.35f);
        box(feathers, TEETH, side < 0 ? -10 : 0, 0.9f, 0.25f, 10, 1.9f, 1.15f);
        box(feathers, IVORY, side < 0 ? -8 : 0, 2.5f, 0.5f, 8, 1.8f, 1);
        box(feathers, CLOTH, side < 0 ? -5.3f : 0, 4.0f, 0.75f, 5.3f, 1.8f, 0.9f);
        for (int feather = 0; feather < 4; feather++) {
            float offset = 1.5f + feather * 1.7f;
            box(feathers, feather % 2 == 0 ? TEETH : IVORY, side < 0 ? -offset - 1.35f : offset,
                    4.15f - feather * 0.80f, -0.15f + feather * 0.22f, 1.35f,
                    2.9f - feather * 0.32f, 0.85f);
        }
        child(wing, "tip", feathers, side * 5.5f, 0, 0);
    }

    private static ModelPartBuilder box(ModelPartBuilder builder, int cloth, float x, float y, float z,
                                         float width, float height, float depth) {
        return builder.uv((cloth % 4) * 64, (cloth / 4) * 64).cuboid(x, y, z, width, height, depth);
    }

    private static ModelPartData child(ModelPartData parent, String name, ModelPartBuilder cubes,
                                       float x, float y, float z) {
        return parent.addChild(name, cubes, ModelTransform.pivot(x, y, z));
    }

    @Override
    public ModelPart getPart() {
        return root;
    }

    @Override
    public void setAngles(T entity, float limbAngle, float limbDistance, float animationAge, float headYaw, float headPitch) {
        root.traverse().forEach(ModelPart::resetTransform);
        float delta = animationAge - entity.age;
        float opened = 0.0f;
        if (entity instanceof MahoragaBossEntity boss) {
            wheel.yaw = boss.getWheelAngle(animationAge);
            opened = boss.getWingOpen(delta);
        } else if (entity instanceof MahoragaCompanion companion) {
            wheel.yaw = companion.getWheelAngle(animationAge);
            opened = companion.getWingOpen(delta);
        }
        float walk = Math.min(1.0f, limbDistance) * (1.0f - opened);
        float step = MathHelper.cos(limbAngle * 0.6662f);
        head.yaw = headYaw * MathHelper.RADIANS_PER_DEGREE;
        head.pitch = headPitch * MathHelper.RADIANS_PER_DEGREE;
        rig.pivotY += opened * MathHelper.sin(animationAge * 0.22f) * 0.55f - Math.abs(step) * walk * 0.45f;
        rig.pitch = opened * 0.35f;
        torso.yaw = step * walk * 0.075f;
        torso.getChild("left_wrap").pitch += step * walk * -0.20f - opened * 0.26f;
        torso.getChild("right_wrap").pitch += step * walk * 0.20f - opened * 0.26f;
        torso.getChild("left_tie").roll += step * walk * 0.08f;
        torso.getChild("right_tie").roll -= step * walk * 0.08f;
        rightLeg.pitch = step * walk * 0.70f + 0.40f * opened;
        leftLeg.pitch = -step * walk * 0.70f + 0.48f * opened;
        rightLeg.getChild("knee").pitch = Math.max(0, -step) * walk * 0.45f + 0.22f * opened;
        leftLeg.getChild("knee").pitch = Math.max(0, step) * walk * 0.45f + 0.27f * opened;
        rightArm.pitch = -step * walk * 0.40f + 0.20f * opened;
        leftArm.pitch = step * walk * 0.40f + 0.20f * opened;
        rightArm.roll = 0.07f + 0.24f * opened;
        leftArm.roll = -rightArm.roll;
        rightArm.getChild("elbow").pitch = -0.15f;
        leftArm.getChild("elbow").pitch = -0.15f;
        float flap = MathHelper.sin(animationAge * 0.43f) * 0.19f;
        setWing(rightWing, -1, opened, flap);
        setWing(leftWing, 1, opened, flap);

        if (entity instanceof MahoragaCompanion companion) {
            float windup = companion.getSlashWindup(animationAge);
            float release = companion.getSlashRelease(animationAge);
            if (release >= 0.0f) {
                if (release < 0.22f) {
                    slashPose(1 - release / 0.22f, release / 0.22f);
                } else {
                    slashPose(0.0f, 1.0f - (release - 0.22f) / 0.78f);
                }
                return;
            }
            if (windup > 0) {
                slashPose(windup, 0.0f);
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

    private void slashPose(float load, float strike) {
        torso.yaw += 0.54f * load - 0.55f * strike;
        rightArm.pitch -= 1.03f * load + 1.19f * strike;
        rightArm.yaw -= 0.65f * load;
        rightArm.roll += -0.89f * load + 1.40f * strike;
        rightArm.getChild("elbow").pitch -= 0.95f * load;
        leftArm.pitch -= 0.40f * load;
        leftArm.roll -= 0.43f * strike;
    }

    private static void setWing(ModelPart wing, int side, float opened, float flap) {
        wing.roll = side * MathHelper.lerp(opened, 1.47f, -0.17f + flap);
        wing.yaw = side * MathHelper.lerp(opened, 0.28f, -0.15f);
        wing.getChild("tip").roll = side * MathHelper.lerp(opened, 0.17f, -flap * 0.62f);
    }
}
