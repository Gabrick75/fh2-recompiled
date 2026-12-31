package android.graphics.drawable;

import android.graphics.Canvas;
import android.graphics.Rect;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.geom.Path2D;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

import javax.xml.parsers.DocumentBuilderFactory;

import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

/** An Android vector icon (res/drawable): filled and stroked paths over a viewport. */
public class VectorDrawable extends ImageDrawable {
    private static final class Shape {
        Path2D path;
        int fill, stroke;
        float width;
        int cap, join;
    }

    private final List<Shape> shapes = new ArrayList<>();
    private final float viewportWidth, viewportHeight;
    private final int width, height;

    public VectorDrawable(InputStream xml, float density) throws Exception {
        Element vector = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(xml).getDocumentElement();
        viewportWidth = Float.parseFloat(vector.getAttribute("android:viewportWidth"));
        viewportHeight = Float.parseFloat(vector.getAttribute("android:viewportHeight"));
        width = Math.round(Float.parseFloat(vector.getAttribute("android:width").replace("dp", "")) * density);
        height = Math.round(Float.parseFloat(vector.getAttribute("android:height").replace("dp", "")) * density);
        NodeList paths = vector.getElementsByTagName("path");
        for (int i = 0; i < paths.getLength(); i++) {
            Element e = (Element) paths.item(i);
            Shape s = new Shape();
            s.path = parse(e.getAttribute("android:pathData"));
            s.fill = color(e.getAttribute("android:fillColor"));
            s.stroke = color(e.getAttribute("android:strokeColor"));
            String w = e.getAttribute("android:strokeWidth");
            s.width = w.isEmpty() ? 0 : Float.parseFloat(w);
            s.cap = "round".equals(e.getAttribute("android:strokeLineCap")) ? BasicStroke.CAP_ROUND : BasicStroke.CAP_BUTT;
            s.join = "round".equals(e.getAttribute("android:strokeLineJoin")) ? BasicStroke.JOIN_ROUND
                    : BasicStroke.JOIN_MITER;
            shapes.add(s);
        }
    }

    private static int color(String value) {
        return value.isEmpty() ? 0 : (int) Long.parseLong(value.substring(1), 16);
    }

    @Override public int getIntrinsicWidth() { return width; }
    @Override public int getIntrinsicHeight() { return height; }

    @Override
    public void draw(Canvas canvas) {
        Rect b = getBounds();
        Graphics2D g = (Graphics2D) canvas.awt().create();
        g.translate(b.left, b.top);
        g.scale(b.width() / viewportWidth, b.height() / viewportHeight);
        for (Shape s : shapes) {
            if (s.fill >>> 24 != 0) {
                g.setColor(new Color(tint != null ? tint : s.fill, true));
                g.fill(s.path);
            }
            if (s.stroke >>> 24 != 0 && s.width > 0) {
                g.setColor(new Color(tint != null ? tint : s.stroke, true));
                g.setStroke(new BasicStroke(s.width, s.cap, s.join));
                g.draw(s.path);
            }
        }
        g.dispose();
    }

    // ---- Path data: SVG's commands -----------------------------------------------------------------------------

    private static Path2D parse(String data) {
        Path2D.Double path = new Path2D.Double();
        List<String> tokens = new ArrayList<>();
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("[A-Za-z]|[-+]?(?:\\d+\\.?\\d*|\\.\\d+)(?:[eE][-+]?\\d+)?").matcher(data);
        while (m.find()) tokens.add(m.group());
        double x = 0, y = 0, startX = 0, startY = 0, controlX = 0, controlY = 0;
        char command = 'M', last = ' ';
        for (int[] at = {0}; at[0] < tokens.size(); ) {
            if (Character.isLetter(tokens.get(at[0]).charAt(0))) command = tokens.get(at[0]++).charAt(0);
            boolean relative = Character.isLowerCase(command);
            double ox = relative ? x : 0, oy = relative ? y : 0;
            char kind = Character.toUpperCase(command);
            switch (kind) {
                case 'M':
                    x = ox + next(tokens, at);
                    y = oy + next(tokens, at);
                    path.moveTo(x, y);
                    startX = x;
                    startY = y;
                    command = relative ? 'l' : 'L';
                    break;
                case 'L':
                    x = ox + next(tokens, at);
                    y = oy + next(tokens, at);
                    path.lineTo(x, y);
                    break;
                case 'H':
                    x = ox + next(tokens, at);
                    path.lineTo(x, y);
                    break;
                case 'V':
                    y = oy + next(tokens, at);
                    path.lineTo(x, y);
                    break;
                case 'C':
                case 'S': {
                    double ax = last == 'C' || last == 'S' ? 2 * x - controlX : x;
                    double ay = last == 'C' || last == 'S' ? 2 * y - controlY : y;
                    if (kind == 'C') {
                        ax = ox + next(tokens, at);
                        ay = oy + next(tokens, at);
                    }
                    controlX = ox + next(tokens, at);
                    controlY = oy + next(tokens, at);
                    x = ox + next(tokens, at);
                    y = oy + next(tokens, at);
                    path.curveTo(ax, ay, controlX, controlY, x, y);
                    break;
                }
                case 'Q':
                    controlX = ox + next(tokens, at);
                    controlY = oy + next(tokens, at);
                    x = ox + next(tokens, at);
                    y = oy + next(tokens, at);
                    path.quadTo(controlX, controlY, x, y);
                    break;
                case 'A': {
                    double rx = next(tokens, at), ry = next(tokens, at), turn = next(tokens, at);
                    boolean large = flag(tokens, at), sweep = flag(tokens, at);
                    double toX = ox + next(tokens, at), toY = oy + next(tokens, at);
                    arc(path, x, y, rx, ry, turn, large, sweep, toX, toY);
                    x = toX;
                    y = toY;
                    break;
                }
                case 'Z':
                    path.closePath();
                    x = startX;
                    y = startY;
                    break;
                default: throw new IllegalArgumentException("path command " + command);
            }
            last = kind;
        }
        return path;
    }

    private static double next(List<String> tokens, int[] at) {
        return Double.parseDouble(tokens.get(at[0]++));
    }

    // An arc's flags may be written against what follows: "01-2" is 0, 1, -2; "012.5" is 0, 1, 2.5.
    private static boolean flag(List<String> tokens, int[] at) {
        String token = tokens.get(at[0]);
        if (token.length() == 1) at[0]++;
        else tokens.set(at[0], token.substring(1));
        return token.charAt(0) == '1';
    }

    private static void arc(Path2D path, double x0, double y0, double rx, double ry, double degrees, boolean large,
                            boolean sweep, double x1, double y1) {
        rx = Math.abs(rx);
        ry = Math.abs(ry);
        if (rx == 0 || ry == 0 || x0 == x1 && y0 == y1) {
            path.lineTo(x1, y1);
            return;
        }
        double turn = Math.toRadians(degrees), cos = Math.cos(turn), sin = Math.sin(turn);
        double dx = (x0 - x1) / 2, dy = (y0 - y1) / 2;
        double px = cos * dx + sin * dy, py = -sin * dx + cos * dy;
        double fit = px * px / (rx * rx) + py * py / (ry * ry);
        if (fit > 1) {
            rx *= Math.sqrt(fit);
            ry *= Math.sqrt(fit);
        }
        double under = rx * rx * py * py + ry * ry * px * px;
        double k = Math.sqrt(Math.max(0, (rx * rx * ry * ry - under) / under)) * (large == sweep ? -1 : 1);
        double cxp = k * rx * py / ry, cyp = -k * ry * px / rx;
        double cx = cos * cxp - sin * cyp + (x0 + x1) / 2, cy = sin * cxp + cos * cyp + (y0 + y1) / 2;
        double from = Math.toDegrees(Math.atan2((py - cyp) / ry, (px - cxp) / rx));
        double extent = Math.toDegrees(Math.atan2((-py - cyp) / ry, (-px - cxp) / rx)) - from;
        if (sweep && extent < 0) extent += 360;
        if (!sweep && extent > 0) extent -= 360;
        java.awt.geom.Arc2D arc = new java.awt.geom.Arc2D.Double(cx - rx, cy - ry, 2 * rx, 2 * ry, -from, -extent,
                java.awt.geom.Arc2D.OPEN);
        path.append(java.awt.geom.AffineTransform.getRotateInstance(turn, cx, cy).createTransformedShape(arc), true);
    }
}
