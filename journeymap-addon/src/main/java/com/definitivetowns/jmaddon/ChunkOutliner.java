package com.definitivetowns.jmaddon;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Turns a set of chunks into outline polygons: one shape per 4-connected group of chunks, each with an
 * outer border and the holes inside it. Coordinates are chunk corners (multiply by 16 for blocks).
 * Every ring is returned counterclockwise as seen on a north-up map, starting at its lower-left
 * (south-west) corner, which is what JourneyMap's MapPolygon expects.
 */
public final class ChunkOutliner {
    private ChunkOutliner() {
    }

    /** A chunk-corner point. x = east, z = south. */
    public record Pt(int x, int z) {
    }

    /** Outer ring plus holes. */
    public record Shape(List<Pt> outer, List<List<Pt>> holes) {
    }

    public static long key(int x, int z) {
        return ((long) x << 32) ^ (z & 0xffffffffL);
    }

    private static int kx(long k) {
        return (int) (k >> 32);
    }

    private static int kz(long k) {
        return (int) k;
    }

    public static List<Shape> outline(Set<Long> chunks) {
        List<Shape> shapes = new ArrayList<>();
        Set<Long> seen = new HashSet<>();
        for (long start : chunks) {
            if (!seen.add(start)) continue;
            // flood fill one 4-connected group
            Set<Long> group = new HashSet<>();
            ArrayDeque<Long> queue = new ArrayDeque<>();
            queue.add(start);
            group.add(start);
            while (!queue.isEmpty()) {
                long c = queue.poll();
                int x = kx(c), z = kz(c);
                for (long n : new long[]{key(x + 1, z), key(x - 1, z), key(x, z + 1), key(x, z - 1)}) {
                    if (chunks.contains(n) && seen.add(n)) {
                        group.add(n);
                        queue.add(n);
                    }
                }
            }
            shapes.add(shape(group));
        }
        return shapes;
    }

    private record Edge(Pt from, Pt to) {
        int dx() { return Integer.signum(to.x() - from.x()); }
        int dz() { return Integer.signum(to.z() - from.z()); }
    }

    private static Shape shape(Set<Long> group) {
        // border edges with the inside on their left (screen view, north up)
        Map<Pt, List<Edge>> out = new HashMap<>();
        int edges = 0;
        for (long c : group) {
            int x = kx(c), z = kz(c);
            if (!group.contains(key(x - 1, z))) edges += add(out, new Pt(x, z), new Pt(x, z + 1));             // west
            if (!group.contains(key(x, z + 1))) edges += add(out, new Pt(x, z + 1), new Pt(x + 1, z + 1));     // south
            if (!group.contains(key(x + 1, z))) edges += add(out, new Pt(x + 1, z + 1), new Pt(x + 1, z));     // east
            if (!group.contains(key(x, z - 1))) edges += add(out, new Pt(x + 1, z), new Pt(x, z));             // north
        }
        List<List<Pt>> rings = new ArrayList<>();
        while (edges > 0) {
            Edge first = null;
            for (List<Edge> l : out.values()) {
                if (!l.isEmpty()) {
                    first = l.get(0);
                    break;
                }
            }
            if (first == null) break;
            List<Pt> ring = new ArrayList<>();
            Edge e = first;
            out.get(e.from()).remove(e);
            edges--;
            ring.add(e.from());
            while (!e.to().equals(first.from())) {
                Edge next = pick(out.get(e.to()), e);
                if (next == null) break; // should not happen for a closed border
                out.get(next.from()).remove(next);
                edges--;
                ring.add(next.from());
                e = next;
            }
            rings.add(simplify(ring));
        }
        // the ring with the largest area is the outer border, the others are holes
        int outerIdx = 0;
        double best = -1;
        for (int i = 0; i < rings.size(); i++) {
            double a = Math.abs(area(rings.get(i)));
            if (a > best) {
                best = a;
                outerIdx = i;
            }
        }
        List<Pt> outer = normalize(rings.get(outerIdx));
        List<List<Pt>> holes = new ArrayList<>();
        for (int i = 0; i < rings.size(); i++) if (i != outerIdx) holes.add(normalize(rings.get(i)));
        return new Shape(outer, holes);
    }

    private static int add(Map<Pt, List<Edge>> out, Pt from, Pt to) {
        out.computeIfAbsent(from, k -> new ArrayList<>()).add(new Edge(from, to));
        return 1;
    }

    /**
     * At a corner where two chunks only touch diagonally there are two ways on. The inside is on the left
     * of every edge, so turning right keeps following the same empty area: holes stay separate from the
     * outer border.
     */
    private static Edge pick(List<Edge> options, Edge in) {
        if (options == null || options.isEmpty()) return null;
        if (options.size() == 1) return options.get(0);
        int rx = -in.dz(), rz = in.dx(); // right of the incoming direction (z points south)
        for (Edge o : options) if (o.dx() == rx && o.dz() == rz) return o;
        for (Edge o : options) if (o.dx() == in.dx() && o.dz() == in.dz()) return o;
        return options.get(0);
    }

    /** Removes points in the middle of straight lines. */
    private static List<Pt> simplify(List<Pt> ring) {
        List<Pt> outRing = new ArrayList<>();
        int n = ring.size();
        for (int i = 0; i < n; i++) {
            Pt prev = ring.get((i - 1 + n) % n), cur = ring.get(i), next = ring.get((i + 1) % n);
            int ax = Integer.signum(cur.x() - prev.x()), az = Integer.signum(cur.z() - prev.z());
            int bx = Integer.signum(next.x() - cur.x()), bz = Integer.signum(next.z() - cur.z());
            if (ax != bx || az != bz) outRing.add(cur);
        }
        return outRing;
    }

    /** Signed area; positive = counterclockwise on a north-up map (z points south, so z is negated). */
    static double area(List<Pt> ring) {
        double a = 0;
        int n = ring.size();
        for (int i = 0; i < n; i++) {
            Pt p = ring.get(i), q = ring.get((i + 1) % n);
            a += (double) p.x() * (-q.z()) - (double) q.x() * (-p.z());
        }
        return a / 2;
    }

    /** Counterclockwise on the map, starting at the lower-left (southernmost, then westernmost) point. */
    static List<Pt> normalize(List<Pt> ring) {
        List<Pt> r = new ArrayList<>(ring);
        if (area(r) < 0) java.util.Collections.reverse(r);
        int start = 0;
        for (int i = 1; i < r.size(); i++) {
            Pt p = r.get(i), s = r.get(start);
            if (p.z() > s.z() || (p.z() == s.z() && p.x() < s.x())) start = i;
        }
        List<Pt> rotated = new ArrayList<>(r.size());
        for (int i = 0; i < r.size(); i++) rotated.add(r.get((start + i) % r.size()));
        return rotated;
    }
}
