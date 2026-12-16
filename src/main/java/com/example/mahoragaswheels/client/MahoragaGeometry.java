package com.example.mahoragaswheels.client;

import org.joml.Vector3f;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.model.geom.ModelPart;

/** Flat-shaded armour, anatomy and drapery attached to the animated vanilla skeleton. */
final class MahoragaGeometry {
    private static final int IVORY = 0, LINEN = 1, BELT = 2, GOLD = 3, STEEL = 4;
    private static final int BONE = 5, SHADE = 7, HEM = 8, EDGE = 9;
    private final List<Surface> surfaces = new ArrayList<>();
    private final Surface necklace;

    MahoragaGeometry(ModelPart root) {
        ModelPart rig = root.getChild("rig");
        ModelPart torso = rig.getChild("torso");
        ModelPart head = torso.getChild("head");
        Surface body = attach(root, rig, torso);
        Surface mask = attach(root, rig, torso, head);
        trunk(body);
        head(mask);
        necklace = attach(root, rig, torso);
        chestOrnament(necklace);
        occipitalTail(attach(root, rig, torso, head, head.getChild("occipital_tail")));
        for (int side : new int[]{-1, 1}) {
            String name = side < 0 ? "right" : "left";
            ModelPart arm = torso.getChild(name + "_arm");
            ModelPart leg = rig.getChild(name + "_leg");
            ModelPart wing = torso.getChild(name + "_wing");
            chest(body, side);
            faceWing(attach(root, rig, torso, head, head.getChild(name + "_upper_face_wing")), side, true);
            faceWing(attach(root, rig, torso, head, head.getChild(name + "_lower_face_wing")), side, false);
            arm(attach(root, rig, torso, arm), attach(root, rig, torso, arm, arm.getChild("elbow")), side);
            leg(attach(root, rig, leg), attach(root, rig, leg, leg.getChild("knee")), side);
            wing(attach(root, rig, torso, wing), attach(root, rig, torso, wing, wing.getChild("tip")), side);
            skirt(attach(root, rig, torso, torso.getChild(name + "_wrap")), side);
            sash(attach(root, rig, torso, torso.getChild(name + "_tie")), side);
        }
    }

    private Surface attach(ModelPart... bones) {
        Surface surface = new Surface(bones);
        surfaces.add(surface);
        return surface;
    }

    private static void trunk(Surface surface) {
        surface.loft(IVORY, ring(-15.65, 0, 0.35, 2.45, 1.95), ring(-14.35, 0, 0.05, 6.27, 2.87),
                ring(-12.15, 0, 0.10, 6.97, 3.37), ring(-9.45, 0, 0.20, 6.39, 3.05),
                ring(-6.60, 0, 0.22, 4.65, 2.47), ring(-2.20, 0, 0.10, 3.70, 2.18),
                ring(-0.15, 0, 0.12, 4.15, 2.40));
        surface.loft(SHADE, ring(-17.7, 0, -0.75, 1.30, 1.29), ring(-15.7, 0, -0.42, 1.82, 1.64),
                ring(-14.50, 0, 0, 2.45, 1.85));
        surface.loft(LINEN, ring(-1.45, 0, 0.12, 3.96, 2.40), ring(0.35, 0, 0.12, 4.65, 2.70),
                ring(1.95, 0, 0.16, 5.03, 2.63));
        surface.loft(BELT, ring(-1.94, 0, 0.07, 3.95, 2.45), ring(-1.65, 0, 0.07, 4.24, 2.66),
                ring(-0.32, 0, 0.07, 4.48, 2.80), ring(-0.15, 0, 0.07, 4.42, 2.75));
        surface.loft(BELT, ring(-1.85, 0.16, -2.56, 1.09, 0.51), ring(-1.33, 0.13, -2.73, 1.14, 0.60),
                ring(-0.05, 0.25, -2.71, 0.95, 0.48));
    }

    private static void chest(Surface surface, int side) {
        // Each pectoral fans from the sternum toward the shoulder, over the same rib cage.
        surface.loft(IVORY, ring(-14.65, side * 3.36, -1.87, 2.65, 1.08, -side * 0.13),
                ring(-13.80, side * 3.51, -2.36, 3.25, 1.37, -side * 0.12),
                ring(-11.25, side * 3.44, -2.80, 3.27, 1.58, -side * 0.075),
                ring(-10.52, side * 3.05, -2.41, 2.62, 1.13, -side * 0.11));
        for (int i = 0; i < 3; i++) {
            double top = -10.8 + i * 2.42;
            double radius = 1.50 - i * 0.135;
            double z = -2.69 + i * 0.26;
            surface.loft(IVORY, ring(top, side * (radius + 0.15), z + 0.2, radius * 0.72, 0.76, side * 0.09),
                    ring(top + 0.72, side * (radius + 0.12), z, radius, 1.01, side * 0.11),
                    ring(top + 2.45, side * (radius - 0.06), z + 0.17, radius * 0.83, 0.80, side * 0.15));
        }
        surface.loft(IVORY, ring(-10.15, side * 4.67, -1.63, 1.35, 0.97, -side * 0.48),
                ring(-8.57, side * 4.35, -1.81, 1.20, 1.02, -side * 0.49),
                ring(-6.12, side * 3.1, -1.65, 0.70, 0.80, -side * 0.30),
                ring(-2.05, side * 2.91, -1.38, 0.65, 0.80));
        surface.loft(IVORY, ring(-15.64, side * 2.21, 0.96, 1.22, 0.93, side * 0.2),
                ring(-14.1, side * 3.7, 1.47, 2.78, 1.41, side * 0.20),
                ring(-12.1, side * 3.31, 2.12, 2.79, 1.35, -side * 0.16),
                ring(-8.55, side * 2.44, 2.04, 1.75, 0.87, -side * 0.18));
    }

    private static void head(Surface surface) {
        surface.facets(IVORY, 0.81, ring(-4.12, 0, -0.32, 1.94, 1.73), ring(-3.84, 0, -0.26, 2.32, 2.03),
                ring(-1.73, 0, -0.40, 2.32, 2.10), ring(-0.57, 0, -0.66, 2.30, 2.20),
                ring(-0.12, 0, -0.66, 1.78, 2.02));
        surface.loft(BELT, ring(-0.30, 0, -1.35, 1.87, 1.13),
                ring(1.21, 0, -1.32, 1.69, 1.17));
        surface.facets(IVORY, 0.75, ring(1.01, 0, -0.64, 1.70, 1.85), ring(1.50, 0, -0.77, 1.77, 1.85),
                ring(1.89, 0, -0.68, 1.39, 1.50));
        for (int side : new int[]{-1, 1}) {
            surface.loft(IVORY, ring(-0.78, side * 1.89, -0.90, 0.48, 1.32),
                    ring(0.31, side * 1.83, -0.65, 0.31, 1.20), ring(1.32, side * 1.56, -0.72, 0.31, 1.17));
        }
    }

    private static void faceWing(Surface surface, int side, boolean upper) {
        double span = upper ? 1 : 0.87;
        double arch = upper ? 1 : 0.60;
        // The elbow crests above the eye. The long primaries sweep back from it in a fan.
        tube(surface, BONE, false, new Vector3f(0, 0, 1),
                node(0, 0, 0, 0.20), node(side * 0.72, -0.48 * arch, -0.04, 0.38),
                node(side * 1.55, -1.85 * arch, 0.10, 0.41),
                node(side * 2.26, -2.90 * arch, 0.25, 0.35),
                node(side * 2.62, -3.03 * arch, 0.38, 0.30),
                node(side * 3.70 * span, -2.86 * arch, 0.63, 0.22));
        for (int i = 0; i < 5; i++) {
            double x = (2.43 - i * 0.27) * span;
            double y = (-2.96 + i * 0.37) * arch;
            double tipY = -2.01 + i * 0.34 + (upper ? 0 : 1.62);
            faceFeather(surface, side, x, y, 0.36 - i * 0.08,
                    (7.52 - i * 0.68) * span, tipY, 2.42 - i * 0.19,
                    0.94 - i * 0.06, i == 0 ? BONE : IVORY);
        }
        for (int i = 0; i < 3; i++) {
            faceFeather(surface, side, 2.26 - i * 0.40, (-2.60 + i * 0.68) * arch, -0.02 - i * 0.10,
                    (4.72 - i * 0.68) * span, (-1.84 + i * 0.55) * arch + (upper ? 0 : 0.64),
                    0.71 - i * 0.16, 0.79, BONE);
        }
    }

    private static void faceFeather(Surface surface, int side, double x0, double y0, double z0,
                                    double x1, double y1, double z1, double width, int material) {
        double[] positions = {0, 0.29, 0.62, 0.86, 1};
        double[] breadth = {0.25, 1, 0.85, 0.46, 0.035};
        Point[] previous = null;
        for (int i = 0; i < positions.length; i++) {
            double t = positions[i], half = breadth[i] * width * 0.5;
            double x = x0 + (x1 - x0) * t;
            double y = y0 + (y1 - y0) * t + 0.4 * Math.sin(Math.PI * t);
            double z = z0 + (z1 - z0) * t, depth = breadth[i] * 0.24;
            Point[] edge = {point(side * x, y - half, z), point(side * x, y, z - depth),
                    point(side * x, y + half, z), point(side * x, y, z + depth)};
            if (previous != null) {
                for (int j = 0; j < 4; j++) {
                    int k = (j + 1) % 4;
                    surface.mirroredFace(side, material, previous[j], previous[k], edge[k], edge[j]);
                }
            } else {
                surface.mirroredFace(side, material, edge[3], edge[2], edge[1], edge[0]);
            }
            previous = edge;
        }
        surface.mirroredFace(side, material, previous[0], previous[1], previous[2], previous[3]);
    }

    private static void occipitalTail(Surface surface) {
        tube(surface, IVORY, false, new Vector3f(1, 0, 0),
                node(0, 0, -0.4, 0.67), node(0, -0.28, 1.05, 0.91),
                node(-0.15, -0.61, 2.55, 0.80), node(-0.20, -0.52, 4.15, 0.69),
                node(0.10, -0.12, 5.75, 0.60), node(0.77, 0.19, 7.20, 0.48),
                node(1.62, 0.03, 8.63, 0.37), node(2.16, -0.79, 9.79, 0.26),
                node(2.17, -1.85, 10.36, 0.16), node(1.70, -2.76, 10.40, 0.08),
                node(1.19, -3.16, 10.22, 0.025));
    }

    private static void chestOrnament(Surface surface) {
        Vector3f front = new Vector3f(0, 0, 1);
        tube(surface, STEEL, true, front,
                jewel(-1.32, -13.56, 0.19), jewel(-0.83, -13.84, 0.19), jewel(0, -13.62, 0.19),
                jewel(0.83, -13.84, 0.19), jewel(1.32, -13.56, 0.19), jewel(0.98, -12.78, 0.20),
                jewel(0, -12.58, 0.20), jewel(-0.98, -12.78, 0.20));
        tassel(surface, 0, -12.48, 0, 1.55);
        for (int side : new int[]{-1, 1}) {
            necklaceLink(surface, side, 1.67, -13.66, 0.45, 0.43, 8);
            necklaceLink(surface, side, 2.92, -14.00, 0.92, 0.44, 6);
            necklaceLink(surface, side, 4.22, -14.38, 0.44, 0.42, 8);
            tassel(surface, side * 1.70, -13.27, side * 0.35, 1.13);
            tassel(surface, side * 4.25, -13.98, side * 0.42, 1.15);
            // Return the fine chain over each clavicle to the nape.
            tube(surface, STEEL, false, new Vector3f(0, 1, 0),
                    jewel(side * 4.50, -14.52, 0.12), node(side * 4.60, -14.83, -2.05, 0.12),
                    node(side * 3.65, -15.25, -0.48, 0.12), node(side * 2.52, -15.68, 0.85, 0.12),
                    node(side * 1.68, -15.90, 1.48, 0.12), node(0, -15.96, 1.51, 0.12));
        }
    }

    private static void necklaceLink(Surface surface, int side, double x, double y,
                                     double rx, double ry, int sides) {
        Node[] loop = new Node[sides];
        for (int i = 0; i < sides; i++) {
            double angle = 2 * Math.PI * i / sides;
            double dx = rx * Math.cos(angle);
            loop[i] = jewel(side * (x + dx), y + ry * Math.sin(angle) - 0.26 * dx, 0.16);
        }
        tube(surface, STEEL, true, new Vector3f(0, 0, 1), loop);
    }

    private static Node jewel(double x, double y, double radius) {
        double z = -3.23 - 0.25 * (y + 14.9) - 0.62 * Math.min(1, Math.abs(x) / 2.7)
                + 0.36 * Math.max(0, Math.abs(x) - 3.4);
        return node(x, y, z, radius);
    }

    private static void tassel(Surface surface, double x, double y, double drift, double length) {
        Point top = jewel(x, y, 0).center, tip = jewel(x + drift, y + length, 0).center;
        surface.loft(STEEL, ring(top.y - 0.13, top.x, top.z, 0.16, 0.14),
                ring(top.y + 0.28, top.x, top.z - 0.10, 0.20, 0.16),
                ring(tip.y - 0.20, tip.x, tip.z - 0.14, 0.35, 0.20),
                ring(tip.y, tip.x, tip.z - 0.16, 0.27, 0.16));
    }

    private record Node(Point center, float radius) {}

    private static Node node(double x, double y, double z, double radius) {
        return new Node(point(x, y, z), (float) radius);
    }

    /** Bevelled tube along an open spine or a closed chain link, built once in the bind pose. */
    private static void tube(Surface surface, int material, boolean closed, Vector3f reference, Node... nodes) {
        Point[][] rings = new Point[nodes.length][6];
        for (int i = 0; i < nodes.length; i++) {
            Point before = nodes[i == 0 ? (closed ? nodes.length - 1 : 0) : i - 1].center;
            Point after = nodes[i + 1 == nodes.length ? (closed ? 0 : i) : i + 1].center;
            Vector3f along = new Vector3f(after.x - before.x, after.y - before.y, after.z - before.z).normalize();
            Vector3f u = along.cross(reference, new Vector3f()).normalize();
            Vector3f v = along.cross(u, new Vector3f());
            Node node = nodes[i];
            for (int j = 0; j < 6; j++) {
                double angle = Math.PI * j / 3, a = node.radius * Math.cos(angle), b = node.radius * Math.sin(angle);
                rings[i][j] = point(node.center.x + a*u.x + b*v.x, node.center.y + a*u.y + b*v.y,
                        node.center.z + a*u.z + b*v.z);
            }
        }
        int segments = closed ? nodes.length : nodes.length - 1;
        for (int i = 0; i < segments; i++) {
            Point[] a = rings[i], b = rings[(i + 1) % nodes.length];
            for (int j = 0; j < 6; j++) {
                int k = (j + 1) % 6;
                surface.face(material, a[j], a[k], b[k], b[j]);
            }
        }
        if (!closed) {
            Point[] a = rings[0], b = rings[nodes.length - 1];
            for (int j = 1; j <= 3; j += 2) {
                surface.face(material, a[0], a[j + 2], a[j + 1], a[j]);
                surface.face(material, b[0], b[j], b[j + 1], b[j + 2]);
            }
        }
    }

    private static void arm(Surface upper, Surface fore, int side) {
        upper.loft(IVORY, ring(-1.18, 0, -0.13, 1.64, 1.79), ring(0.6, side * 0.17, 0, 2.16, 2.12),
                ring(3.2, side * 0.22, -0.12, 2.11, 2.02), ring(5.1, side * 0.17, -0.16, 1.75, 1.79),
                ring(7.46, side * 0.22, 0.13, 1.36, 1.42));
        upper.loft(IVORY, ring(-1.83, side * 0.01, 0.10, 1.35, 1.55, side * 0.15),
                ring(-1.19, side * 0.22, -0.01, 2.11, 2.06, side * 0.18),
                ring(0.57, side * 0.51, -0.10, 2.49, 2.40, side * 0.23),
                ring(2.35, side * 0.64, -0.08, 2.21, 2.16, side * 0.22));
        upper.loft(IVORY, ring(1.78, -side * 0.19, -1.02, 1.34, 0.85),
                ring(3.73, -side * 0.22, -1.06, 1.65, 1.29), ring(6.34, side * 0.01, -0.59, 0.96, 0.82));
        fore.loft(IVORY, ring(-0.79, 0, 0.18, 1.32, 1.42), ring(0.88, side * 0.22, 0.10, 2.03, 1.85),
                ring(2.22, side * 0.32, -0.08, 2.31, 2.08), ring(4.54, side * 0.37, -0.25, 1.97, 1.73),
                ring(7.00, side * 0.19, -0.33, 1.16, 1.18));
        fore.loft(IVORY, ring(6.60, side * 0.21, -0.31, 1.03, 1.12),
                ring(7.68, side * 0.36, -0.45, 1.23, 1.55), ring(8.82, side * 0.32, -0.56, 1.14, 1.47));
        for (int i = 0; i < 3; i++) {
            double z = -1.48 + i * 0.94;
            double length = i == 1 ? 2.55 : i == 0 ? 2.17 : 1.95;
            fore.loft(IVORY, ring(8.36, side * 0.72, z, 0.63, 0.44),
                    ring(9.28, side * 0.88, z - 0.09, 0.58, 0.42),
                    ring(8.50 + length, side * 0.49, z - 0.12, 0.45, 0.37),
                    ring(8.89 + length, -side * 0.07, z - 0.14, 0.28, 0.29));
        }
        fore.loft(IVORY, ring(7.32, -side * 0.32, -1.52, 0.48, 0.51),
                ring(8.13, -side * 0.97, -1.80, 0.50, 0.51), ring(9.22, -side * 1.14, -1.81, 0.38, 0.39),
                ring(9.62, -side * 0.91, -1.83, 0.26, 0.28));
        if (side < 0) blade(fore);
    }

    private static void blade(Surface surface) {
        surface.loft(BELT, ring(1.45, -0.30, -0.04, 2.30, 2.12), ring(2.55, -0.32, -0.09, 2.38, 2.16));
        surface.loft(BELT, ring(5.64, -0.25, -0.25, 1.69, 1.57), ring(6.39, -0.23, -0.30, 1.53, 1.46));
        surface.loft(STEEL, ring(0.66, -2.21, -0.11, 0.57, 1.12), ring(1.10, -2.34, -0.12, 0.72, 1.36),
                ring(3.11, -2.28, -0.14, 0.65, 1.21), ring(3.5, -2.15, -0.15, 0.49, 0.93));
        // A central ridge and two long bevels meet at one point beyond the knuckles.
        Point[][] sections = new Point[4][];
        double[][] shape = {{-0.98, -2.61, 0.38, 0.35}, {1.68, -2.70, 1.13, 0.57},
                {12.87, -3.08, 1.06, 0.39}, {15.24, -3.29, 0.04, 0.035}};
        for (int i = 0; i < shape.length; i++) {
            double[] p = shape[i];
            sections[i] = new Point[]{point(p[1] - p[2], p[0], -0.41), point(p[1], p[0], -0.41 - p[3]),
                    point(p[1] + p[2], p[0], -0.41), point(p[1], p[0], -0.41 + p[3])};
        }
        for (int i = 0; i < sections.length - 1; i++) {
            for (int j = 0; j < 4; j++) {
                int k = (j + 1) % 4;
                surface.face(j == 0 || j == 3 ? EDGE : STEEL, sections[i][j], sections[i + 1][j],
                        sections[i + 1][k], sections[i][k]);
            }
        }
        surface.face(STEEL, sections[0][0], sections[0][1], sections[0][2], sections[0][3]);
    }

    private static void leg(Surface thigh, Surface shin, int side) {
        thigh.loft(LINEN, ring(-0.37, 0, 0.1, 2.02, 2.29), ring(2.71, side * 0.08, 0.14, 2.43, 2.47),
                ring(6.61, side * 0.12, -0.04, 2.08, 2.12), ring(8.58, 0, -0.02, 1.73, 1.91));
        shin.loft(IVORY, ring(-0.61, 0, 0.09, 1.61, 1.75), ring(1.58, side * 0.08, 0.27, 1.97, 1.97),
                ring(3.22, side * 0.12, 0.38, 1.86, 1.85), ring(6.82, 0, 0, 1.24, 1.28));
        shin.loft(LINEN, ring(-0.45, 0, -0.03, 2.0, 2.11), ring(1.07, 0, 0.08, 2.29, 2.22),
                ring(2.74, side * 0.10, 0.20, 2.30, 2.20, side * 0.15));
        shin.loft(IVORY, ring(5.59, 0, 0.04, 1.22, 1.27), ring(6.85, side * 0.07, -0.64, 1.65, 2.16),
                ring(8.51, side * 0.12, -0.97, 1.92, 2.39), ring(8.64, side * 0.12, -0.97, 1.89, 2.34));
        for (int i = -1; i <= 1; i++) {
            double x = i * 1.13;
            double z = -2.98 - (i == -side ? 0.24 : i == 0 ? 0.10 : 0);
            shin.loft(IVORY, ring(7.45, x + side * 0.10, z + 0.17, 0.43, 0.70),
                    ring(7.88, x + side * 0.13, z, 0.55, 0.94), ring(8.64, x + side * 0.13, z, 0.54, 0.93));
        }
    }

    private static void sash(Surface surface, int side) {
        double end = side < 0 ? 7.42 : 7.91;
        surface.loft(BELT, ring(-0.24, 0, 0, 0.58, 0.25), ring(3.7, side * 0.15, -0.23, 0.61, 0.25),
                ring(end, side * 0.43, -0.41, 0.65, 0.26));
        surface.loft(GOLD, ring(end - 0.83, side * 0.39, -0.42, 0.69, 0.29), ring(end + 0.12, side * 0.43, -0.42, 0.69, 0.29));
    }

    private static void skirt(Surface surface, int side) {
        // The three hems spiral around each thigh; a split stays open down the front.
        panel(surface, side, 0.24, 3.38, 0.91);
        panel(surface, side, 2.50, 3.58, 1.00);
        panel(surface, side, 5.15, 3.76, 1.02);
    }

    private static void panel(Surface surface, int side, double top, double height, double spread) {
        double[] contourX = {-1.82, -0.54, 1.38, 2.52, 2.79, 2.36, 0.86, -1.69};
        double[] contourZ = {-2.60, -3.01, -2.96, -1.91, 0.0, 1.98, 2.83, 2.62};
        double[] hem = {-1.10, -0.45, 0.69, 1.34, 1.13, 0.34, -0.46, -0.85};
        for (int i = 0; i < contourX.length - 1; i++) {
            Point[] a = new Point[4], b = new Point[4];
            for (int k = 0; k < 2; k++) {
                int j = i + k;
                Point[] column = k == 0 ? a : b;
                double x = contourX[j] * side * spread, z = contourZ[j] * spread;
                column[0] = point(x * 0.92, top + hem[j] * 0.69, z * 0.92);
                column[1] = point(x * 1.05, top + height + hem[j] - 0.31, z * 1.05);
                column[2] = point(x * 1.052, top + height + hem[j], z * 1.052);
                column[3] = point(x * 0.95, top + height + hem[j] + 0.02, z * 0.95);
            }
            for (int k = 0; k < 3; k++) {
                surface.mirroredFace(side, k == 0 ? LINEN : HEM, a[k], a[k + 1], b[k + 1], b[k]);
            }
            // Inner face can become visible in a long stride.
            surface.mirroredFace(side, HEM, a[3], a[0], b[0], b[3]);
            if (i == 0) surface.mirroredFace(side, HEM, a[0], a[3], a[2], a[1]);
            if (i == contourX.length - 2) surface.mirroredFace(side, HEM, b[1], b[2], b[3], b[0]);
        }
    }

    private static void wing(Surface base, Surface tip, int side) {
        plume(base, side, -0.35, 0.00, 0.15, 8.13, -1.71, 0.67, 2.24, IVORY);
        for (int i = 0; i < 4; i++) {
            plume(base, side, 0.25 + i * 1.44, 0.36 - i * 0.28, 0.15,
                    3.15 + i * 1.66, 5.40 - i * 0.65, 0.92 + i * 0.09, 2.48, i==0 ? SHADE : IVORY);
        }
        // A short, capped joint seats each folded fan against the upper back.
        base.facets(IVORY, 0.77, ring(-0.74, side * 2.99, 0.87, 2.63, 0.60, -side * 0.16),
                ring(0.65, side * 2.99, 1.09, 2.64, 0.65, -side * 0.16));
        for (int i = 0; i < 2; i++) {
            double x = side * (1.45 + i * 2.85);
            double y = 0.06 - i * 0.44;
            base.loft(STEEL, ring(y - 0.15, x, 1.72, 0.18, 0.15),
                    ring(y + 0.15, x, 1.72, 0.18, 0.15));
        }
        // Five overlapping flight feathers, each with a ridge, a clipped tip and its own trailing edge.
        for (int i = 0; i < 5; i++) {
            plume(tip, side, -0.70 - i * 0.54, 0.03 + i * 0.66, 0.30 + i * 0.21,
                    14.48 - i * 1.91, -0.43 + i * 1.68, 0.80 + i * 0.23, 2.24 - i * 0.069, i==0 ? BONE : IVORY);
        }
    }

    /** Long tapered feather. The V-shaped section catches different light along its shaft. */
    private static void plume(Surface surface, int side, double x0, double y0, double z0, double x1, double y1, double z1,
                              double width, int material) {
        double dx = x1 - x0, dy = y1 - y0, length = Math.hypot(dx, dy);
        double px = -dy / length, py = dx / length;
        double[] positions = {0, 0.34, 0.82, 1};
        double[] widths = {0.44, 1, 0.98, 0.62};
        Point[][] bands = new Point[4][];
        for (int i = 0; i < 4; i++) {
            double t = positions[i], half = widths[i] * width * 0.5;
            double x = x0 + t * dx, y = y0 + t * dy + 0.16 * Math.sin(t * Math.PI), z = z0 + t * (z1 - z0);
            bands[i] = new Point[]{point(side * (x - px * half), y - py * half, z), point(side * x, y, z - 0.42 * widths[i]),
                    point(side * (x + px * half), y + py * half, z + 0.06), point(side * x, y, z + 0.38 * widths[i])};
        }
        for (int i = 0; i < 3; i++) {
            for (int j = 0; j < 4; j++) {
                int k = (j + 1) % 4;
                surface.mirroredFace(side, material, bands[i][j], bands[i][k], bands[i + 1][k], bands[i + 1][j]);
            }
        }
        surface.mirroredFace(side, material, bands[0][3], bands[0][2], bands[0][1], bands[0][0]);
        surface.mirroredFace(side, material, bands[3][0], bands[3][1], bands[3][2], bands[3][3]);
    }

    private record Point(float x, float y, float z) {}
    private record Ring(double y, double x, double z, double rx, double rz, double slope) {
        Point[] outline(double flat) {
            double[] xs = {-flat, flat, 1, 1, flat, -flat, -1, -1};
            double[] zs = {-1, -1, -0.52, 0.52, 1, 1, 0.52, -0.52};
            Point[] points = new Point[8];
            for (int i = 0; i < 8; i++) points[i] = point(x + xs[i] * rx, y + slope * xs[i] * rx, z + zs[i] * rz);
            return points;
        }
    }

    private static Ring ring(double y, double x, double z, double rx, double rz) {
        return ring(y, x, z, rx, rz, 0);
    }
    private static Ring ring(double y, double x, double z, double rx, double rz, double slope) {
        return new Ring(y, x, z, rx, rz, slope);
    }
    private static Point point(double x, double y, double z) {
        return new Point((float) x, (float) y, (float) z);
    }

    private record Quad(Point[] vertices, float nx, float ny, float nz, float u, float v, float du, float dv) {}
    private static final class Surface {
        private final ModelPart[] bones;
        private final List<Quad> quads = new ArrayList<>();
        Surface(ModelPart[] bones) {
            this.bones = bones;
        }

        boolean applyPose(PoseStack matrices) {
            for (ModelPart bone : bones) {
                if (!bone.visible) return false;
                bone.translateAndRotate(matrices);
            }
            return !bones[bones.length - 1].skipDraw;
        }

        void loft(int material, Ring... rings) {
            facets(material, 0.57, rings);
        }

        void facets(int material, double flat, Ring... rings) {
            Point[] top = rings[0].outline(flat);
            cap(material, top, false);
            for (int level = 1; level < rings.length; level++) {
                Point[] bottom = rings[level].outline(flat);
                for (int i = 0; i < 8; i++) {
                    int j = (i + 1) % 8;
                    face(material, top[i], bottom[i], bottom[j], top[j]);
                }
                top = bottom;
            }
            cap(material, top, true);
        }

        void cap(int material, Point[] p, boolean bottom) {
            for (int i = 1; i < 7; i += 2) {
                if (bottom) face(material, p[0], p[i + 2], p[i + 1], p[i]);
                else face(material, p[0], p[i], p[i + 1], p[i + 2]);
            }
        }

        void mirroredFace(int side, int material, Point a, Point b, Point c, Point d) {
            if (side > 0) face(material, a, b, c, d);
            else face(material, d, c, b, a);
        }

        void face(int material, Point a, Point b, Point c, Point d) {
            // The art uses a 64-pixel tile per material. Sampling in model units keeps texel density consistent.
            float abx = b.x - a.x, aby = b.y - a.y, abz = b.z - a.z;
            float adx = d.x - a.x, ady = d.y - a.y, adz = d.z - a.z;
            float nx = aby * adz - abz * ady, ny = abz * adx - abx * adz, nz = abx * ady - aby * adx;
            float norm = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
            if (norm < 0.00001f) return;
            int offset = quads.size();
            float u = ((material % 4) * 64 + 2 + (offset * 7) % 29) / 256f;
            float v = ((material / 4) * 64 + 2 + (offset * 11) % 29) / 256f;
            float du = Math.min(31, (float) Math.sqrt(adx * adx + ady * ady + adz * adz) * 1.6f) / 256;
            float dv = Math.min(31, (float) Math.sqrt(abx * abx + aby * aby + abz * abz) * 1.6f) / 256;
            quads.add(new Quad(new Point[]{a, b, c, d}, nx / norm, ny / norm, nz / norm, u, v, du, dv));
        }
    }

    void submit(PoseStack matrices, net.minecraft.client.renderer.SubmitNodeCollector collector,
                int light, int overlay, boolean goldNecklace) {
        for (Surface surface : surfaces) {
            matrices.pushPose();
            if (surface.applyPose(matrices)) {
                collector.submitCustomGeometry(matrices, net.minecraft.client.renderer.rendertype.RenderTypes.entityCutout(MahoragaBossRenderer.TEXTURE), (transform, target) -> {
                    Vector3f transformed = new Vector3f();
                    boolean gold = surface == necklace && goldNecklace;
                    float shiftU = gold ? ((GOLD % 4) - (STEEL % 4)) / 4f : 0;
                    float shiftV = gold ? ((GOLD / 4) - (STEEL / 4)) / 4f : 0;
                    for (Quad quad : surface.quads) {
                        transform.normal().transform(quad.nx, quad.ny, quad.nz, transformed);
                        float nx = transformed.x, ny = transformed.y, nz = transformed.z;
                        for (int i = 0; i < 4; i++) {
                            Point corner = quad.vertices[i];
                            transform.pose().transformPosition(corner.x / 16, corner.y / 16, corner.z / 16, transformed);
                            float u = quad.u + shiftU + (i >= 2 ? quad.du : 0);
                            float v = quad.v + shiftV + (i == 1 || i == 2 ? quad.dv : 0);
                            target.addVertex(transformed.x, transformed.y, transformed.z, 0xFFFFFFFF,
                                    u, v, overlay, light, nx, ny, nz);
                        }
                    }
                });
            }
            matrices.popPose();
        }
    }
}
