package com.example.mahoragaswheels.boss;

import net.minecraft.util.Mth;

final class MahoragaVisualState {
    private float fromTurn;
    private int targetTurn;
    private int startAge;
    private int turnDuration = 1;
    private float previousWingOpen;
    private float wingOpen;

    void updateTurn(int target, int age) {
        fromTurn = age < 2 ? target : turnAt(age);
        targetTurn = target;
        startAge = age;
        turnDuration = Math.clamp(Math.round(Math.abs(target - fromTurn) * 9.0f), 1, 48);
    }

    private float turnAt(float age) {
        float progress = Math.clamp((age - startAge) / turnDuration, 0.0f, 1.0f);
        return Mth.lerp(progress * progress * (3.0f - 2.0f * progress), fromTurn, targetTurn);
    }

    float wheelAngle(float age) {
        return (turnAt(age) % 8.0f) * Mth.PI / 4.0f;
    }

    void tickWings(boolean flying) {
        previousWingOpen = wingOpen;
        wingOpen = Math.clamp(wingOpen + (flying ? 0.14f : -0.12f), 0.0f, 1.0f);
    }

    float wingOpen(float tickDelta) {
        return Mth.lerp(Math.clamp(tickDelta, 0.0f, 1.0f), previousWingOpen, wingOpen);
    }
}
