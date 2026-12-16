package com.example.mahoragaswheels.boss;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.Direction.Axis;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** A circular sector swept between the two aim rays, with a constant thickness normal to the cut. */
public record SlashShape(Vec3 origin, Vec3 first, Vec3 tangent, Vec3 normal, double angle) {
    public static final double DEPTH = 128;
    public static final double HALF_THICKNESS = 1.5;
    private static final int[][] FACES = {{0,1,3,2},{4,5,7,6},{0,1,5,4},{2,3,7,6},{0,2,6,4},{1,3,7,5}};

    public static SlashShape between(Vec3 eye, Vec3 firstLook, Vec3 lastLook) {
        Vec3 first = firstLook.normalize(), last = lastLook.normalize();
        Vec3 cross = first.cross(last);
        double angle = Math.atan2(cross.length(), first.dot(last));
        if (!Double.isFinite(angle) || cross.lengthSqr() < 1e-8 || angle < 0.001) return null;
        Vec3 normal = cross.normalize();
        return new SlashShape(eye, first, normal.cross(first), normal, angle);
    }

    public Vec3 direction(double fraction) {
        double a = fraction * angle;
        return first.scale(Math.cos(a)).add(tangent.scale(Math.sin(a)));
    }

    public Vec3 point(double fraction, double offset, double radius) {
        return origin.add(normal.scale(offset)).add(direction(fraction).scale(radius));
    }

    public AABB bounds() {
        AABB bounds = new AABB(origin, point(0, 0, DEPTH)).minmax(new AABB(origin, point(1, 0, DEPTH)));
        for (var axis : new net.minecraft.core.Direction.Axis[]{net.minecraft.core.Direction.Axis.X,
                net.minecraft.core.Direction.Axis.Y, net.minecraft.core.Direction.Axis.Z}) {
            double a = Math.atan2(tangent.get(axis), first.get(axis));
            for (int i = -1; i <= 2; i++) {
                double t = a + i * Math.PI;
                if (t > 0 && t < angle) bounds = bounds.minmax(new AABB(origin, point(t / angle, 0, DEPTH)));
            }
        }
        return bounds.inflate(HALF_THICKNESS);
    }

    private Vec3 inPlane(Vec3 v) { return v.subtract(normal.scale(v.dot(normal))); }

    // Clip each face to the slab and the two gesture boundaries, then test the circular outer edge.
    Vec3 contact(AABB box) {
        if (box.contains(origin)) return origin;
        var axisHit = box.clip(origin.add(normal.scale(-HALF_THICKNESS)), origin.add(normal.scale(HALF_THICKNESS)));
        if (axisHit.isPresent()) return axisHit.get();
        Vec3[] corners = new Vec3[8];
        for (int i = 0; i < 8; i++) corners[i] = new Vec3((i&1)==0 ? box.minX : box.maxX,
                (i&2)==0 ? box.minY : box.maxY, (i&4)==0 ? box.minZ : box.maxZ).subtract(origin);
        Vec3 endPlane = direction(1).cross(normal);
        for (int[] face : FACES) {
            List<Vec3> poly = List.of(corners[face[0]], corners[face[1]], corners[face[2]], corners[face[3]]);
            poly = clip(poly, normal, HALF_THICKNESS);
            poly = clip(poly, normal.reverse(), HALF_THICKNESS);
            poly = clip(poly, tangent, 0);
            poly = clip(poly, endPlane, 0);
            for (int i = 0; i < poly.size(); i++) {
                Vec3 a = poly.get(i), edge = poly.get((i + 1) % poly.size()).subtract(a);
                Vec3 flat = inPlane(edge);
                double t = flat.lengthSqr() < 1e-12 ? 0
                        : Math.clamp(-inPlane(a).dot(flat) / flat.lengthSqr(), 0, 1);
                Vec3 nearest = a.add(edge.scale(t));
                if (inPlane(nearest).lengthSqr() <= DEPTH * DEPTH) return origin.add(nearest);
            }
        }
        return null;
    }

    private static List<Vec3> clip(List<Vec3> polygon, Vec3 plane, double offset) {
        if (polygon.isEmpty()) return polygon;
        List<Vec3> result = new ArrayList<>();
        Vec3 prev = polygon.get(polygon.size() - 1);
        double before = prev.dot(plane) + offset;
        for (Vec3 v : polygon) {
            double after = v.dot(plane) + offset;
            if ((before >= 0) != (after >= 0)) result.add(prev.lerp(v, before / (before - after)));
            if (after >= 0) result.add(v);
            before = after;
            prev = v;
        }
        return result;
    }
}
