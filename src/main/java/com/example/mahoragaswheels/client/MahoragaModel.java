package com.example.mahoragaswheels.client;

import com.example.mahoragaswheels.MahoragasWheels;
import com.example.mahoragaswheels.boss.MahoragaBossEntity;
import com.example.mahoragaswheels.boss.MahoragaCompanion;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Mob;
import com.example.mahoragaswheels.boss.MahoragaBossEntity.Motion;

final class MahoragaModel extends EntityModel<MahoragaRenderState> {
    static final ModelLayerLocation LAYER = new ModelLayerLocation(Identifier.fromNamespaceAndPath(MahoragasWheels.MOD_ID, "mahoraga"), "main");
    static final float WHEEL_TILT = -20.0f * Mth.DEG_TO_RAD;
    private static final int TEETH = 5;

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
        super(root);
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

    static LayerDefinition modelData() {
        MeshDefinition data = new MeshDefinition();
        PartDefinition rig = joint(data.getRoot(), "rig", 0, 7, 0);
        PartDefinition torso = joint(rig, "torso", 0, 0, 0);
        CubeListBuilder teeth = CubeListBuilder.create();
        for (int i = 0; i < 6; i++) {
            float x = -1.53f + i * 0.53f;
            float outer = i == 0 || i == 5 ? 0.12f : 0;
            box(teeth, TEETH, x, -0.02f, -2.72f + outer, 0.44f, 0.55f + outer, 0.35f);
            box(teeth, TEETH, x + 0.035f, 0.77f, -2.65f + outer, 0.41f, 0.36f, 0.3f);
        }
        PartDefinition head = torso.addOrReplaceChild("head", teeth, PartPose.offset(0, -17.0f, -1.52f));
        joint(head, "occipital_tail", 0, -2.72f, 1.15f);
        PartDefinition mount = head.addOrReplaceChild("wheel_mount", CubeListBuilder.create(),
                PartPose.offsetAndRotation(0, -8.7f, 0.7f, WHEEL_TILT, 0, 0));
        joint(mount, "wheel", 0, 0, 0);
        for (int side : new int[]{-1, 1}) {
            String name = side < 0 ? "right" : "left";
            joint(head, name + "_upper_face_wing", side * 0.68f, -1.92f, -2.54f);
            joint(head, name + "_lower_face_wing", side * 0.82f, -0.78f, -2.59f);
            PartDefinition arm = joint(torso, name + "_arm", side * 7.84f, -13.6f, -0.10f);
            joint(arm, "elbow", side * 0.23f, 7.0f, 0.18f);
            PartDefinition leg = joint(rig, name + "_leg", side * 2.79f, -0.1f, 0);
            joint(leg, "knee", 0, 8.3f, -0.17f);
            PartDefinition wing = joint(torso, name + "_wing", side * 3.35f, -13.85f, 3.02f);
            joint(wing, "tip", side * 7.05f, -1.36f, 0.67f);
            joint(torso, name + "_wrap", side * 2.79f, -0.1f, 0);
            joint(torso, name + "_tie", side * 0.72f, -0.55f, -2.95f);
        }
        return LayerDefinition.create(data, 256, 256);
    }

    private static CubeListBuilder box(CubeListBuilder builder, int material, float x, float y, float z,
                                        float width, float height, float depth) {
        return builder.texOffs((material % 4) * 64, (material / 4) * 64).addBox(x, y, z, width, height, depth);
    }

    private static PartDefinition joint(PartDefinition parent, String name, float x, float y, float z) {
        return parent.addOrReplaceChild(name, CubeListBuilder.create(), PartPose.offset(x, y, z));
    }

    void positionWheel(PoseStack matrices) {
        root.translateAndRotate(matrices);
        rig.translateAndRotate(matrices);
        torso.translateAndRotate(matrices);
        head.translateAndRotate(matrices);
        head.getChild("wheel_mount").translateAndRotate(matrices);
        wheel.translateAndRotate(matrices);
    }

    void positionThrowItem(PoseStack matrices) {
        root.translateAndRotate(matrices);
        rig.translateAndRotate(matrices);
        torso.translateAndRotate(matrices);
        leftArm.translateAndRotate(matrices);
        leftArm.getChild("elbow").translateAndRotate(matrices);
        matrices.translate(-0.035f, 0.63f, -0.07f);
    }

    void extractPose(Mob entity, MahoragaRenderState state, float partial) {
        animate(entity, state.walkAnimationPos, state.walkAnimationSpeed, state.ageInTicks, state.yRot, state.xRot,
                entity.getSwingAnimation(partial));
        state.bones = allParts().stream().map(ModelPart::storePose).toArray(PartPose[]::new);
    }

    @Override
    public void setupAnim(MahoragaRenderState state) {
        for (int i = 0; i < state.bones.length; i++) allParts().get(i).loadPose(state.bones[i]);
    }

    void submitBody(PoseStack matrices, net.minecraft.client.renderer.SubmitNodeCollector nodes, int light,
                    int overlay, boolean gold) {
        geometry.submit(matrices, nodes, light, overlay, gold);
    }

    private void animate(Mob entity, float limbAngle, float limbDistance, float animationAge, float headYaw,
                         float headPitch, float attackTime) {
        float delta = animationAge - entity.tickCount;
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
            if (entity.isSprinting() && opened < 0.5f) runPose(limbAngle, limbDistance);
            if (companion.escorting()) {
                rig.xRot += opened * (0.60f + Math.clamp(entity.getXRot(), -65, 65) * Mth.DEG_TO_RAD);
                head.xRot *= 1 - 0.8f * opened;
                float turn = Mth.wrapDegrees(entity.yBodyRot - entity.yBodyRotO);
                rig.zRot += Math.clamp(turn * -0.016f, -0.48f, 0.48f) * opened;
            }
            if (companion.activity() != Motion.IDLE) {
                applyMotion(companion.activity(), 10 + 3 * Mth.sin(animationAge * 0.12f), 28, 1, opened);
            }
            long gesture = companion.gesture();
            if (gesture != 0) applyMotion(Motion.of(gesture), (int)entity.level().getGameTime() - (int)(gesture >>> 16) + delta,
                    Motion.duration(gesture), 1, opened);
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
        if (entity instanceof MahoragaBossEntity boss) {
            if (boss.deathTime > 0) {
                defeatPose(boss.defeatAge(delta), opened);
                return;
            }
            boolean attacking = animateBoss(boss, delta, opened);
            long reaction = boss.reaction();
            if (reaction != 0 && applyMotion(Motion.of(reaction), boss.motionElapsed(reaction, delta),
                    Motion.duration(reaction), 1, opened)) return;
            if (attacking) return;
        }
        if (attackTime > 0) {
            float swing = Mth.sin(attackTime * Mth.PI);
            rightArm.xRot -= 1.45f * swing;
            torso.yRot += 0.25f * swing;
        }
    }

    void runPose(float stride, float movement) {
        float amount = Math.clamp(movement * 1.5f, 0, 1);
        float step = Mth.sin(stride * 0.6662f);
        torso.xRot += 0.28f * amount;
        rig.y -= Math.abs(step) * amount * 0.94f;
        rightLeg.xRot = step * 1.02f * amount;
        leftLeg.xRot = -rightLeg.xRot;
        rightLeg.getChild("knee").xRot += Math.max(0, -step) * amount * 0.86f;
        leftLeg.getChild("knee").xRot += Math.max(0, step) * amount * 0.86f;
        rightArm.xRot = (-0.3f - step * 0.80f) * amount;
        leftArm.xRot = (-0.3f + step * 0.80f) * amount;
        rightArm.getChild("elbow").xRot -= 0.8f * amount;
        leftArm.getChild("elbow").xRot -= 0.8f * amount;
        setDrapery(torso.getChild("right_wrap"), rightLeg, 0);
        setDrapery(torso.getChild("left_wrap"), leftLeg, 0);
    }

    private void defeatPose(float age, float opened) {
        float weaken = smooth(age / 18), recoil = smooth((age - 18) / 5) * (1 - smooth((age - 23) / 12));
        rig.y += 4.5f * weaken;
        torso.xRot += 0.66f * weaken - 0.83f * recoil;
        head.xRot += 0.44f * weaken - 0.68f * recoil;
        head.zRot += 0.18f * weaken;
        rightArm.xRot -= 0.46f * weaken + 1.12f * recoil;
        leftArm.xRot -= 0.34f * weaken + 0.98f * recoil;
        rightArm.zRot += 1.05f * recoil;
        leftArm.zRot -= 1.05f * recoil;
        rightLeg.xRot += 0.24f * weaken;
        leftLeg.xRot -= 0.97f * weaken;
        rightLeg.getChild("knee").xRot += 1.82f * weaken;
        leftLeg.getChild("knee").xRot += 1.22f * weaken;
        setWing(rightWing, -1, recoil, 0);
        setWing(leftWing, 1, recoil, 0);
        setDrapery(torso.getChild("right_wrap"), rightLeg, opened);
        setDrapery(torso.getChild("left_wrap"), leftLeg, opened);
    }

    private boolean animateBoss(MahoragaBossEntity boss, float tickDelta, float opened) {
        long stamp = boss.motion();
        if (stamp == 0) return false;
        float age = boss.motionElapsed(stamp, tickDelta);
        float blend = Math.clamp(age / 2.5f, 0, 1);
        long previous = boss.previousMotion();
        if (blend < 1 && previous != 0) {
            applyMotion(Motion.of(previous), boss.motionElapsed(previous, tickDelta),
                    Motion.duration(previous), 1 - blend, opened);
        }
        return applyMotion(Motion.of(stamp), age, Motion.duration(stamp), blend, opened);
    }

    private static float smooth(float value) {
        float t = Math.clamp(value, 0, 1);
        return t * t * (3 - 2 * t);
    }

    // The contact keyframe falls on the same tick as server damage or projectile release.
    boolean applyMotion(Motion motion, float elapsed, int duration, float weight, float opened) {
        if (duration <= 0 || elapsed >= duration + 7 || motion == Motion.IDLE) return false;
        float time = elapsed / duration;
        float reach = smooth((time - 0.72f) / 0.28f);
        float recovery = 1 - smooth((elapsed - duration) / 7);
        float windup = smooth(time / 0.60f) * (1 - reach) * weight;
        float hit = reach * recovery * weight;
        float hold = smooth(elapsed / 3) * recovery * weight;
        ModelPart elbow = rightArm.getChild("elbow");
        ModelPart offElbow = leftArm.getChild("elbow");
        switch (motion) {
            case CUT -> {
                torso.yRot += 0.36f * windup - 0.26f * hit;
                rightArm.xRot -= 1.65f * windup + 1.17f * hit;
                rightArm.zRot += 0.79f * windup - 0.40f * hit;
                elbow.xRot -= 0.80f * windup;
                rightArm.yRot += 0.58f * windup - 0.63f * hit;
            }
            case PIERCE -> {
                torso.yRot -= 0.44f * windup - 0.19f * hit;
                torso.xRot += 0.23f * hit;
                rightArm.xRot += 0.48f * windup - 1.51f * hit;
                elbow.xRot -= 1.32f * windup - 0.21f * hit;
                rightArm.zRot -= 0.14f * hit;
                leftArm.zRot -= 0.42f * hit;
            }
            case ARC -> {
                // Both the upper arm and the torso carry the long horizontal blade through the arc.
                torso.yRot += 0.73f * windup - 0.65f * hit;
                rightArm.xRot -= 1.34f * (windup + hit);
                rightArm.yRot += 1.12f * windup - 1.22f * hit;
                leftArm.zRot -= 0.54f * (windup + hit);
            }
            case CIRCLE -> {
                float turn = smooth((time - 0.26f) / 0.74f);
                // The end of a full turn is already the neutral yaw during recovery.
                rig.yRot += ((turn > 0.5f ? turn - 1 : turn) * 2 * Mth.PI) * weight;
                torso.yRot -= 0.48f * windup;
                rightArm.xRot -= 1.32f * hold;
                rightArm.yRot += 1.2f * windup - 0.84f * hit;
                leftArm.zRot -= 0.72f * hold;
                rightLeg.getChild("knee").xRot += 0.44f * hold;
            }
            case THROW -> {
                float scoop = (float) Math.sin(Math.PI * smooth(time / 0.53f)) * weight;
                torso.xRot += 0.68f * scoop + 0.25f * hit;
                rig.y += 2.2f * scoop;
                leftLeg.xRot -= 0.58f * scoop;
                rightLeg.xRot -= 0.45f * scoop;
                leftLeg.getChild("knee").xRot += 1.05f * scoop;
                rightLeg.getChild("knee").xRot += 0.93f * scoop;
                torso.yRot -= 0.62f * windup - 0.49f * hit;
                leftArm.xRot -= 2.45f * windup + 1.43f * hit;
                offElbow.xRot -= 0.86f * windup - 0.20f * hit;
                leftArm.zRot -= 0.47f * windup;
                rightArm.zRot += 0.36f * (windup + hit);
            }
            case BRACE, IMPACT -> {
                float crouch = motion == Motion.IMPACT ? (1 - smooth(time)) * weight : hold;
                rig.y += 1.32f * crouch;
                torso.xRot += 0.41f * crouch;
                rightLeg.xRot -= 0.60f * crouch;
                leftLeg.xRot -= 0.52f * crouch;
                rightLeg.getChild("knee").xRot += 1.04f * crouch;
                leftLeg.getChild("knee").xRot += 0.96f * crouch;
                rightArm.zRot += 0.37f * crouch;
            }
            case RUSH, LEAP, DIVE -> {
                float lean = motion == Motion.DIVE ? 0.96f : motion == Motion.LEAP ? -0.46f : 0.42f;
                torso.xRot += lean * hold;
                rightArm.xRot -= (motion == Motion.DIVE ? 0.42f : 1.31f) * hold;
                leftArm.xRot += 0.80f * hold;
                rightLeg.xRot -= 0.37f * hold;
                leftLeg.xRot += 0.42f * hold;
            }
            case RISE, CHARGE -> {
                float gather = motion == Motion.CHARGE ? 1.0f : 0.54f;
                rightArm.xRot -= 1.77f * gather * hold;
                leftArm.xRot -= 1.56f * gather * hold;
                elbow.xRot -= 0.77f * hold;
                offElbow.xRot -= 0.79f * hold;
                rightLeg.xRot -= 0.65f * hold;
                leftLeg.xRot -= 0.40f * hold;
                rightLeg.getChild("knee").xRot += 0.94f * hold;
                leftLeg.getChild("knee").xRot += 0.76f * hold;
            }
            case RAM_LOAD, RAM_HIT -> {
                float crouch = motion == Motion.RAM_LOAD ? hold : hold * 0.65f;
                rig.y += 2.3f * crouch;
                torso.xRot += (motion == Motion.RAM_HIT ? 0.97f : 0.55f) * hold;
                torso.yRot -= 0.43f * hold;
                rightArm.xRot -= 0.94f * hold;
                elbow.xRot -= 1.17f * hold;
                leftArm.xRot += 0.62f * hold;
                rightLeg.xRot -= 0.73f * crouch;
                rightLeg.getChild("knee").xRot += 1.28f * crouch;
            }
            case REACH, PIN, TOSS -> {
                float punch = motion == Motion.PIN ? (float)(Math.exp(-0.23 * Math.pow(elapsed - 7, 2))
                        + Math.exp(-0.23 * Math.pow(elapsed - 20, 2))) * hold : 0;
                torso.xRot += (motion == Motion.PIN ? 0.87f : 0.36f) * hold + punch * 0.22f;
                torso.yRot += motion == Motion.TOSS ? 0.76f * hit - 0.43f * windup : -0.21f * hold;
                leftArm.xRot -= (motion == Motion.REACH ? 1.48f : 0.92f) * hold;
                leftArm.yRot -= 0.35f * hold;
                leftArm.zRot -= (motion == Motion.TOSS ? 1.32f * hit : 0.16f * hold);
                rightArm.xRot -= 1.85f * hold - 1.07f * punch;
                elbow.xRot -= 1.18f * hold - 1.08f * punch;
                leftLeg.xRot -= 0.64f * hold;
                leftLeg.getChild("knee").xRot += 0.96f * hold;
            }
            case STEP_LEFT, STEP_RIGHT -> {
                float side = motion == Motion.STEP_LEFT ? -1 : 1;
                float step = (float)Math.sin(Math.PI * Math.clamp(time, 0, 1)) * weight;
                rig.zRot += side * 0.36f * step;
                rig.x += side * 1.5f * step;
                leftLeg.zRot -= side * 0.39f * step;
                rightLeg.zRot -= side * 0.21f * step;
                torso.yRot += side * 0.42f * step;
                rightArm.xRot -= 0.72f * step;
            }
            case GUARD -> {
                torso.yRot -= 0.45f * hold;
                head.xRot += 0.25f * hold;
                rightArm.xRot -= 1.58f * hold;
                rightArm.yRot -= 0.72f * hold;
                elbow.xRot -= 1.08f * hold;
                leftArm.xRot -= 0.88f * hold;
                offElbow.xRot -= 1.21f * hold;
            }
            case PHASE_TWO, PHASE_THREE -> {
                float flare = (float)Math.sin(Math.PI * Math.clamp(time, 0, 1)) * weight;
                float spread = motion == Motion.PHASE_THREE ? 1.0f : 0.58f;
                head.xRot -= 0.49f * flare;
                torso.xRot -= 0.33f * flare;
                leftArm.zRot -= spread * flare;
                rightArm.zRot += spread * flare;
                elbow.xRot -= 0.61f * flare;
                offElbow.xRot -= 0.53f * flare;
                setWing(rightWing, -1, Math.max(opened, spread * flare), 0);
                setWing(leftWing, 1, Math.max(opened, spread * flare), 0);
            }
            case WATCH, STUDY, CHEST, HOLD, PICKUP, EAT -> {
                boolean bends = motion == Motion.CHEST || motion == Motion.STUDY || motion == Motion.PICKUP;
                float lean = bends ? 0.45f : 0.13f;
                torso.xRot += lean * hold;
                head.zRot += (motion == Motion.WATCH ? -0.19f : 0.11f) * hold;
                head.xRot += (bends ? 0.31f : 0.16f) * hold;
                if (motion != Motion.WATCH && motion != Motion.STUDY) {
                    float lift = motion == Motion.EAT ? 1.69f : motion == Motion.HOLD ? 1.21f : 0.87f;
                    leftArm.xRot -= lift * hold;
                    offElbow.xRot -= (motion == Motion.EAT ? 1.51f : 0.85f) * hold;
                    leftArm.yRot -= 0.28f * hold;
                }
                if (motion == Motion.EAT) head.xRot += 0.17f * Mth.sin(elapsed * 1.4f) * hold;
            }
            case DIG -> {
                torso.yRot += 0.63f * windup - 0.45f * hit;
                torso.xRot += 0.48f * hit;
                rightArm.xRot -= 1.94f * windup + 0.88f * hit;
                elbow.xRot -= 0.98f * windup;
                leftArm.zRot -= 0.42f * hit;
            }
            case EMERGE, HIDE -> {
                float sink = motion == Motion.EMERGE ? 1 - smooth(time) : smooth(time);
                rig.y += sink * 17;
                torso.xRot += 0.74f * sink;
                rightLeg.xRot -= 0.76f * sink;
                leftLeg.xRot -= 0.63f * sink;
                rightLeg.getChild("knee").xRot += sink;
                leftLeg.getChild("knee").xRot += sink;
            }
            default -> { return false; }
        }
        setDrapery(torso.getChild("right_wrap"), rightLeg, opened);
        setDrapery(torso.getChild("left_wrap"), leftLeg, opened);
        return true;
    }

    void pose(float limbAngle, float limbDistance, float age, float headYaw, float headPitch, float wheelYaw, float opened) {
        resetPose();
        wheel.yRot = wheelYaw;
        float walk = Math.clamp(limbDistance, 0, 1) * (1 - opened);
        float step = Mth.cos(limbAngle * 0.6662f);
        float breath = Mth.sin(age * 0.092f);
        head.yRot = Math.clamp(headYaw, -68, 68) * Mth.DEG_TO_RAD;
        head.xRot = Math.clamp(headPitch, -48, 48) * Mth.DEG_TO_RAD - 0.035f;
        rig.y += opened * Mth.sin(age * 0.22f) * 0.55f + Math.abs(step) * walk * 0.27f;
        rig.xRot = opened * 0.34f;
        torso.xRot = 0.068f + 0.015f * breath + 0.055f * walk;
        torso.yRot = step * walk * 0.095f;
        rightLeg.xRot = step * walk * 0.70f + 0.40f * opened;
        leftLeg.xRot = -step * walk * 0.70f + 0.48f * opened;
        rightLeg.zRot = 0.105f * (1 - opened);
        leftLeg.zRot = -rightLeg.zRot;
        rightLeg.getChild("knee").xRot = Math.max(0, -step) * walk * 0.45f + 0.22f * opened;
        leftLeg.getChild("knee").xRot = Math.max(0, step) * walk * 0.45f + 0.27f * opened;
        rightLeg.getChild("knee").zRot = -rightLeg.zRot * 0.85f;
        leftLeg.getChild("knee").zRot = -leftLeg.zRot * 0.85f;
        rightLeg.yRot = 0.10f * (1 - opened);
        leftLeg.yRot = -0.10f * (1 - opened);
        rightArm.xScale = leftArm.xScale = 1.10f;
        rightArm.zScale = leftArm.zScale = 1.08f;
        rightArm.yScale = leftArm.yScale = 1.055f;
        rightLeg.xScale = leftLeg.xScale = 1.085f;
        setDrapery(torso.getChild("right_wrap"), rightLeg, opened);
        setDrapery(torso.getChild("left_wrap"), leftLeg, opened);
        torso.getChild("left_tie").xRot = -0.13f - Math.max(0, step) * walk * 0.26f;
        torso.getChild("right_tie").xRot = -0.14f - Math.max(0, -step) * walk * 0.26f;
        rightArm.xRot = -0.075f - step * walk * 0.49f + 0.24f * opened;
        leftArm.xRot = 0.055f + step * walk * 0.49f + 0.17f * opened;
        rightArm.zRot = 0.215f + 0.014f * breath + 0.27f * opened;
        leftArm.zRot = -0.21f - 0.014f * breath - 0.27f * opened;
        rightArm.getChild("elbow").xRot = -0.23f - Math.max(0, step) * walk * 0.24f;
        leftArm.getChild("elbow").xRot = -0.23f - Math.max(0, -step) * walk * 0.24f;
        float flap = Mth.sin(age * 0.43f) * 0.19f;
        setWing(rightWing, -1, opened, flap);
        setWing(leftWing, 1, opened, flap);
    }

    private void setDrapery(ModelPart wrap, ModelPart leg, float opened) {
        wrap.xRot = leg.xRot * 0.89f - torso.xRot - opened * 0.13f;
        wrap.zRot = leg.zRot;
        wrap.xScale = leg.xScale;
        wrap.yRot = leg.yRot - torso.yRot * 0.85f;
    }

    private void slashPose(float load, float strike, float opened) {
        float brace = load + strike * 0.6f;
        rig.y += brace * 0.60f;
        rightLeg.xRot -= 0.36f * brace;
        leftLeg.xRot -= 0.24f * brace;
        rightLeg.getChild("knee").xRot += 0.65f * brace;
        leftLeg.getChild("knee").xRot += 0.50f * brace;
        rightLeg.zRot += 0.12f * brace;
        leftLeg.zRot -= 0.13f * brace;

        torso.xRot += 0.19f * load + 0.08f * strike;
        torso.yRot += 0.49f * load - 0.39f * strike;
        setDrapery(torso.getChild("right_wrap"), rightLeg, opened);
        setDrapery(torso.getChild("left_wrap"), leftLeg, opened);
        head.yRot -= 0.30f * load - 0.20f * strike;
        rightArm.xRot -= 0.71f * load + 1.48f * strike;
        rightArm.yRot += -0.64f * load + 1.61f * strike;
        rightArm.zRot += 0.38f * load + 0.09f * strike;
        ModelPart elbow = rightArm.getChild("elbow");
        elbow.xRot -= 0.75f * load - 0.15f * strike;
        elbow.yRot -= 0.79f * load;
        leftArm.xRot -= 0.38f * load - 0.20f * strike;
        leftArm.zRot -= 0.56f * load + 0.67f * strike;
    }

    private static void setWing(ModelPart wing, int side, float opened, float flap) {
        wing.zRot = side * Mth.lerp(opened, 1.48f, -0.37f + flap);
        wing.yRot = side * Mth.lerp(opened, -0.09f, -0.19f);
        ModelPart tip = wing.getChild("tip");
        tip.xScale = Mth.lerp(opened, 0.64f, 1.0f);
        tip.yRot = -side * (1 - opened) * 0.075f;
        tip.zRot = side * Mth.lerp(opened, 0.27f, 0.29f - flap * 0.62f);
    }
}
