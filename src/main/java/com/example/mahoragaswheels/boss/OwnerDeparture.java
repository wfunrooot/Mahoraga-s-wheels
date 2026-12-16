package com.example.mahoragaswheels.boss;

import net.minecraft.world.phys.Vec3;

final class OwnerDeparture {
    private Vec3 origin;
    private int still;

    boolean update(Vec3 current, Vec3 step, boolean onFoot) {
        double speed = step.horizontalDistance();
        if (!onFoot || speed > 1.8 || Math.abs(step.y) > 2.5) {
            origin = null;
            still = 0;
            return false;
        }
        if (speed < 0.025) {
            if (++still >= 3) origin = null;
            return false;
        }
        still = 0;
        if (origin == null) origin = current.subtract(step);
        // Net displacement rejects pacing in place while allowing an ordinary turn in a path.
        return current.subtract(origin).horizontalDistanceSqr() >= 100;
    }
}
