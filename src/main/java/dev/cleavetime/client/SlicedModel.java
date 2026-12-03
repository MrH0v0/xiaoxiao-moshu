package dev.cleavetime.client;

import dev.cleavetime.cleave.CutPlane;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;

/** One-time clipping of a posed model in world axes, relative to the mob's position. */
final class SlicedModel {
    static final int CAP = -1, MAX_PLANES = 12, MAX_INPUT = 8192, MAX_OUTPUT = 32768;
    private static final double EPS = 1e-7;

    record Vertex(Vec3 point, float u, float v, int color, Vec3 normal) {}
    record Quad(int material, Vertex a, Vertex b, Vertex c, Vertex d) {}
    record Piece(Vec3 direction, List<Quad> quads) {}

    private record Face(int material, List<Vertex> vertices) {
        int size() { return (vertices.size() - 1) / 2; }

        // Keep faces convex and unsplit until the last stroke. A final triangle repeats its last vertex.
        void emit(List<Quad> output) {
            for (int i = 1; i + 1 < vertices.size(); i += 2) {
                output.add(new Quad(material, vertices.getFirst(), vertices.get(i), vertices.get(i + 1),
                        vertices.get(Math.min(i + 2, vertices.size() - 1))));
            }
        }
    }

    // Each fragment is one clipped convex cuboid or one open face. Group by plane sides only at emission.
    private record Fragment(int sides, List<Face> faces) {}

    static List<Piece> cut(List<Quad> quads, List<CutPlane> planes) {
        if (quads.isEmpty() || quads.size() > MAX_INPUT) return List.of();
        var faces = new ArrayList<Face>(quads.size());
        for (Quad q : quads) {
            var points = new ArrayList<Vertex>(4);
            for (Vertex v : List.of(q.a, q.b, q.c, q.d)) {
                if (points.isEmpty() || !points.getLast().point.equals(v.point)) points.add(v);
            }
            if (points.getFirst().point.equals(points.getLast().point)) points.removeLast();
            if (points.size() >= 3) faces.add(new Face(q.material, points));
        }
        var parts = new ArrayList<Fragment>();
        for (int i = 0; i < faces.size();) {
            int end = i + (cubeAt(faces, i) ? 6 : 1);
            parts.add(new Fragment(0, faces.subList(i, end)));
            i = end;
        }

        var normals = new ArrayList<Vec3>();
        int regions = 1;
        for (CutPlane plane : planes) {
            if (normals.size() == MAX_PLANES) break;
            Vec3 n = plane.normal().normalize();
            if (n.lengthSqr() < 0.5) continue;
            double min = Double.POSITIVE_INFINITY, max = Double.NEGATIVE_INFINITY;
            for (Face face : faces) for (Vertex v : face.vertices) {
                double d = n.dot(v.point);
                min = Math.min(min, d);
                max = Math.max(max, d);
            }
            double d = n.dot(plane.point());
            if (!Double.isFinite(d) || max - min <= 2 * EPS) continue;
            // A hitbox can extend beyond the posed mesh. Move only a missed/tangent cut, parallel to itself.
            if (d <= min + EPS) d = min + (max - min) * .125;
            if (d >= max - EPS) d = max - (max - min) * .125;

            var next = new ArrayList<Fragment>(parts.size());
            int bit = 1 << normals.size();
            int count = 0;
            var used = new BitSet();
            for (Fragment part : parts) {
                int start = next.size();
                split(part, n, d, bit, next);
                for (int i = start; i < next.size(); i++) {
                    Fragment result = next.get(i);
                    used.set(result.sides);
                    for (Face face : result.faces) count += face.size();
                }
                if (count > MAX_OUTPUT) break;
            }
            // Accept whole strokes only, so a budget limit never erases half a model.
            if (count > MAX_OUTPUT) break;
            int newRegions = used.cardinality();
            if (newRegions <= regions) continue;
            regions = newRegions;
            parts = next;
            normals.add(n);
        }

        var groups = new LinkedHashMap<Integer, List<Quad>>();
        for (Fragment part : parts) {
            List<Quad> output = groups.computeIfAbsent(part.sides, key -> new ArrayList<>());
            for (Face face : part.faces) face.emit(output);
        }
        var pieces = new ArrayList<Piece>(groups.size());
        double maxSpeed = 1;
        for (var entry : groups.entrySet()) {
            // Keep each skin layer in order and submit the caps together in one buffer.
            entry.getValue().sort(Comparator.comparingInt(Quad::material));
            Vec3 speed = Vec3.ZERO;
            for (int i = 0; i < normals.size(); i++) {
                speed = (entry.getKey() & (1 << i)) == 0 ? speed.subtract(normals.get(i)) : speed.add(normals.get(i));
            }
            pieces.add(new Piece(speed, entry.getValue()));
            maxSpeed = Math.max(maxSpeed, speed.length());
        }
        // Shared scale makes neighbouring pieces separate along their shared cut, even for parallel strokes.
        double scale = 1 / maxSpeed;
        pieces.replaceAll(p -> new Piece(p.direction.scale(scale), p.quads));
        return pieces;
    }

    // Cube.compile emits six consecutive quads with identical transformed positions across UV seams.
    // Require eight corners, six distinct faces and twelve edges each used twice before filling any opening.
    private static boolean cubeAt(List<Face> faces, int start) {
        if (start + 6 > faces.size()) return false;
        var corners = new ArrayList<Vec3>(8);
        int[] masks = new int[6];
        long edges = 0, odd = 0;
        for (int i = 0; i < 6; i++) {
            Face face = faces.get(start + i);
            if (face.vertices.size() != 4 || face.material != faces.get(start).material) return false;
            int previous = -1;
            for (int j = 0; j <= 4; j++) {
                Vec3 point = face.vertices.get(j % 4).point;
                int k = corners.indexOf(point);
                if (k < 0) {
                    k = corners.size();
                    if (k == 8) return false;
                    corners.add(point);
                }
                masks[i] |= 1 << k;
                if (j > 0) {
                    long edge = 1L << (8 * Math.min(k, previous) + Math.max(k, previous));
                    edges |= edge;
                    odd ^= edge;
                }
                previous = k;
            }
            if (Integer.bitCount(masks[i]) != 4) return false;
            for (int j = 0; j < i; j++) if (masks[j] == masks[i]) return false;
        }
        return corners.size() == 8 && odd == 0 && Long.bitCount(edges) == 12;
    }

    private static double distance(Vertex v, Vec3 n, double offset) {
        double d = n.dot(v.point) - offset;
        return Math.abs(d) <= EPS ? 0 : d;
    }

    private static void split(Fragment part, Vec3 n, double offset, int bit, List<Fragment> out) {
        boolean below = false, above = false;
        for (Face face : part.faces) for (Vertex v : face.vertices) {
            double d = distance(v, n, offset);
            below |= d < 0;
            above |= d > 0;
        }
        if (!above || !below) {
            // An exactly coplanar fin stays on the same physical side when the stroke reverses.
            if (!above && !below) above = (Math.abs(n.x) > EPS ? n.x : Math.abs(n.y) > EPS ? n.y : n.z) < 0;
            out.add(above ? new Fragment(part.sides | bit, part.faces) : part);
            return;
        }

        var lower = new ArrayList<Face>();
        var upper = new ArrayList<Face>();
        var section = new ArrayList<Vec3>();
        for (Face face : part.faces) {
            var lo = new ArrayList<Vertex>();
            var hi = new ArrayList<Vertex>();
            Vertex a = face.vertices.getLast();
            double da = distance(a, n, offset);
            for (Vertex b : face.vertices) {
                double db = distance(b, n, offset);
                if (da * db < 0) {
                    // Always interpolate from the negative end, including on reverse-wound neighbour faces.
                    Vertex hit = da < 0 ? lerp(a, b, da / (da - db)) : lerp(b, a, db / (db - da));
                    lo.add(hit);
                    hi.add(hit);
                    if (!section.contains(hit.point)) section.add(hit.point);
                }
                if (db <= 0) lo.add(b);
                if (db >= 0) hi.add(b);
                if (db == 0 && !section.contains(b.point)) section.add(b.point);
                a = b;
                da = db;
            }
            if (lo.size() >= 3) lower.add(new Face(face.material, lo));
            if (hi.size() >= 3) upper.add(new Face(face.material, hi));
        }
        if (part.faces.size() > 1 && section.size() >= 3) cap(section, n, lower, upper);
        out.add(new Fragment(part.sides, lower));
        out.add(new Fragment(part.sides | bit, upper));
    }

    private static void cap(List<Vec3> section, Vec3 n, List<Face> lower, List<Face> upper) {
        Vec3 u = n.cross(Math.abs(n.y) < .9 ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0)).normalize();
        Vec3 v = n.cross(u);
        Vec3 sum = Vec3.ZERO;
        for (Vec3 p : section) sum = sum.add(p);
        double cx = u.dot(sum) / section.size(), cy = v.dot(sum) / section.size();
        section.sort(Comparator.comparingDouble(p -> Math.atan2(v.dot(p) - cy, u.dot(p) - cx)));
        var lo = new ArrayList<Vertex>(section.size());
        var hi = new ArrayList<Vertex>(section.size());
        Vec3 opposite = n.scale(-1);
        for (Vec3 p : section) {
            float x = (float) u.dot(p), y = (float) v.dot(p);
            lo.add(new Vertex(p, x, y, -1, n));
            hi.add(new Vertex(p, x, y, -1, opposite));
        }
        lower.add(new Face(CAP, lo));
        upper.add(new Face(CAP, hi.reversed()));
    }

    private static Vertex lerp(Vertex a, Vertex b, double t) {
        int color = a.color;
        if (color != b.color) {
            color = 0;
            for (int shift = 0; shift < 32; shift += 8) {
                int lo = (a.color >>> shift) & 255, hi = (b.color >>> shift) & 255;
                color |= (int) Math.round(lo + (hi - lo) * t) << shift;
            }
        }
        Vec3 normal = a.normal.equals(b.normal) ? a.normal : a.normal.lerp(b.normal, t).normalize();
        return new Vertex(a.point.lerp(b.point, t), (float) (a.u + (b.u - a.u) * t),
                (float) (a.v + (b.v - a.v) * t), color, normal);
    }
}
