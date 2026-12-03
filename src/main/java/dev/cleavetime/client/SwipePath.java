package dev.cleavetime.client;

import java.util.ArrayList;
import java.util.List;

/** The preview and the cut use these same ordered GUI-space vertices. */
final class SwipePath {
    record Point(double x, double y) {
        double distance(Point other) { return Math.hypot(x - other.x, y - other.y); }
    }

    private final List<Point> samples = new ArrayList<>();
    private final int limit;
    private List<Point> vertices;
    private double length;

    SwipePath(int limit) { this.limit = limit; }

    void add(double x, double y) {
        Point next = new Point(x, y);
        if (!samples.isEmpty()) {
            double travel = samples.getLast().distance(next);
            if (travel < .25) return;
            length += travel;
        }
        // Compact the oldest samples only on exceptionally long holds. Keep room for later turns.
        if (samples.size() == 256) {
            List<Point> reduced = simplify(samples, 64, .35);
            samples.clear();
            samples.addAll(reduced);
        }
        samples.add(next);
        vertices = null;
    }

    double length() { return length; }
    List<Point> vertices() {
        if (vertices == null) vertices = simplify(samples, limit, .85);
        return vertices;
    }

    private static List<Point> simplify(List<Point> raw, int limit, double tolerance) {
        if (raw.size() <= 2) return List.copyOf(raw);
        List<Integer> keep = new ArrayList<>();
        keep.add(0);
        keep.add(raw.size() - 1);
        // Split the worst segment first. Distances to clamped endpoints retain turns that double back.
        while (keep.size() < limit) {
            double worst = tolerance * tolerance;
            int best = -1, insert = 0;
            for (int leg = 1; leg < keep.size(); leg++) {
                int from = keep.get(leg - 1), to = keep.get(leg);
                Point a = raw.get(from), b = raw.get(to);
                double dx = b.x - a.x, dy = b.y - a.y, span = dx * dx + dy * dy;
                for (int i = from + 1; i < to; i++) {
                    Point p = raw.get(i);
                    double t = span == 0 ? 0 : Math.clamp(((p.x - a.x) * dx + (p.y - a.y) * dy) / span, 0, 1);
                    double ex = p.x - a.x - t * dx, ey = p.y - a.y - t * dy, error = ex * ex + ey * ey;
                    if (error > worst) { worst = error; best = i; insert = leg; }
                }
            }
            if (best < 0) break;
            keep.add(insert, best);
        }
        return keep.stream().map(raw::get).toList();
    }
}
