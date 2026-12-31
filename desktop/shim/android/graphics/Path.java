package android.graphics;

import java.awt.geom.Path2D;
import java.util.ArrayList;
import java.util.List;

/** Straight-edged closed shapes: all the launcher draws. */
public class Path {
    private final List<List<float[]>> polygons = new ArrayList<>();
    int version;

    public void reset() {
        polygons.clear();
        version++;
    }

    public void moveTo(float x, float y) {
        polygons.add(new ArrayList<>());
        lineTo(x, y);
    }

    public void lineTo(float x, float y) {
        polygons.get(polygons.size() - 1).add(new float[] {x, y});
        version++;
    }

    public void close() {}

    Path2D awt(PathEffect effect) {
        Path2D path = new Path2D.Float();
        for (List<float[]> points : polygons) {
            if (points.size() < 3) continue;
            if (effect instanceof CornerPathEffect) {
                ((CornerPathEffect) effect).append(points, path);
                continue;
            }
            path.moveTo(points.get(0)[0], points.get(0)[1]);
            for (float[] p : points.subList(1, points.size())) path.lineTo(p[0], p[1]);
            path.closePath();
        }
        return path;
    }
}
