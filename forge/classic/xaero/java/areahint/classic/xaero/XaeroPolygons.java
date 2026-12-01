package areahint.classic.xaero;

import areahint.classic.ClassicEditor;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.lwjgl.opengl.GL11;

/** 把域名投影到当前地图；凹多边形按奇偶规则填充，线段裁剪到实际地图边界。 */
final class XaeroPolygons {
    private static List<JsonObject> previous;
    private static final List<XaeroPolygons> shapes = new ArrayList<>();
    private final double[] x, z, px, py, crossings;
    private final int rgb;

    private XaeroPolygons(JsonObject data) {
        JsonArray vertices = data.getAsJsonArray("vertices");
        x = new double[vertices.size()];
        z = new double[x.length];
        px = new double[x.length];
        py = new double[x.length];
        crossings = new double[x.length];
        for (int i = 0; i < x.length; i++) {
            JsonObject point = vertices.get(i).getAsJsonObject();
            x[i] = point.get("x").getAsDouble();
            z[i] = point.get("z").getAsDouble();
        }
        String hex = data.has("color") && data.get("color").isJsonPrimitive() ? data.get("color").getAsString() : "";
        rgb = hex.matches("#[0-9a-fA-F]{6}") ? Integer.parseInt(hex.substring(1), 16) : 0x66ccff;
    }

    static void draw(double cameraX, double cameraZ, double cx, double cy, double scale,
                     double angle, double halfW, double halfH, boolean circle) {
        if (!(scale > 0 && halfW > 0 && halfH > 0) || !Double.isFinite(scale)) return;
        List<JsonObject> snapshot = ClassicEditor.CLIENT.areas();
        if (previous != snapshot) {
            shapes.clear();
            for (JsonObject area : snapshot) shapes.add(new XaeroPolygons(area));
            previous = snapshot;
        }
        double cos = Math.cos(angle) * scale, sin = Math.sin(angle) * scale;
        GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_COLOR_BUFFER_BIT | GL11.GL_CURRENT_BIT | GL11.GL_LINE_BIT);
        try {
            GL11.glDisable(GL11.GL_TEXTURE_2D);
            GL11.glDisable(GL11.GL_DEPTH_TEST);
            GL11.glDisable(GL11.GL_ALPHA_TEST);
            GL11.glDisable(GL11.GL_CULL_FACE);
            GL11.glEnable(GL11.GL_BLEND);
            GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
            GL11.glLineWidth(1);
            for (XaeroPolygons shape : shapes) {
                shape.render(cameraX, cameraZ, cx, cy, cos, sin, halfW, halfH, circle);
            }
        } finally {
            GL11.glPopAttrib();
        }
    }

    private void render(double cameraX, double cameraZ, double cx, double cy, double cos, double sin,
                        double halfW, double halfH, boolean circle) {
        double minY = Double.POSITIVE_INFINITY, maxY = Double.NEGATIVE_INFINITY;
        double minX = Double.POSITIVE_INFINITY, maxX = Double.NEGATIVE_INFINITY;
        for (int i = 0; i < x.length; i++) {
            double dx = x[i] - cameraX, dz = z[i] - cameraZ;
            px[i] = dx * cos - dz * sin;
            py[i] = dx * sin + dz * cos;
            minY = Math.min(minY, py[i]);
            maxY = Math.max(maxY, py[i]);
            minX = Math.min(minX, px[i]);
            maxX = Math.max(maxX, px[i]);
        }
        if (maxX < -halfW || minX > halfW || maxY < -halfH || minY > halfH) return;
        color(0.18f);
        GL11.glBegin(GL11.GL_QUADS);
        int start = (int)Math.floor(Math.max(minY, -halfH) + cy);
        int end = (int)Math.ceil(Math.min(maxY, halfH) + cy);
        for (int row = start; row < end; row++) {
            double ordinate = row + 0.5 - cy;
            double span = circle ? Math.sqrt(Math.max(0, halfW * halfW - ordinate * ordinate)) : halfW;
            int count = 0;
            for (int i = 0, j = x.length - 1; i < x.length; j = i++) {
                if ((py[i] > ordinate) != (py[j] > ordinate)) {
                    crossings[count++] = px[i] + (ordinate - py[i]) * (px[j] - px[i]) / (py[j] - py[i]);
                }
            }
            Arrays.sort(crossings, 0, count);
            for (int i = 0; i + 1 < count; i += 2) {
                double left = Math.max(-span, crossings[i]), right = Math.min(span, crossings[i+1]);
                if (left >= right) continue;
                GL11.glVertex2d(cx + left, row);
                GL11.glVertex2d(cx + right, row);
                GL11.glVertex2d(cx + right, row + 1);
                GL11.glVertex2d(cx + left, row + 1);
            }
        }
        GL11.glEnd();
        color(0.94f);
        GL11.glBegin(GL11.GL_LINES);
        for (int i = 0, j = x.length - 1; i < x.length; j = i++) {
            edge(px[j], py[j], px[i], py[i], cx, cy, halfW, halfH, circle);
        }
        GL11.glEnd();
    }

    private void color(float alpha) {
        GL11.glColor4f((rgb >> 16 & 255) / 255f, (rgb >> 8 & 255) / 255f, (rgb & 255) / 255f, alpha);
    }

    private static void edge(double ax, double ay, double bx, double by, double cx, double cy,
                             double halfW, double halfH, boolean circle) {
        double dx = bx - ax, dy = by - ay, start = 0, end = 1;
        if (circle) {
            double lengthSq = dx * dx + dy * dy;
            if (lengthSq == 0) return;
            double dot = ax * dx + ay * dy;
            double discriminant = dot * dot - lengthSq * (ax * ax + ay * ay - halfW * halfW);
            if (discriminant < 0) return;
            double root = Math.sqrt(discriminant);
            start = Math.max(start, (-dot - root) / lengthSq);
            end = Math.min(end, (-dot + root) / lengthSq);
        } else {
            if (dx == 0 && Math.abs(ax) > halfW || dy == 0 && Math.abs(ay) > halfH) return;
            if (dx != 0) {
                double first = (-halfW - ax) / dx, last = (halfW - ax) / dx;
                start = Math.max(start, Math.min(first, last));
                end = Math.min(end, Math.max(first, last));
            }
            if (dy != 0) {
                double first = (-halfH - ay) / dy, last = (halfH - ay) / dy;
                start = Math.max(start, Math.min(first, last));
                end = Math.min(end, Math.max(first, last));
            }
        }
        if (start > end) return;
        GL11.glVertex2d(cx + ax + dx * start, cy + ay + dy * start);
        GL11.glVertex2d(cx + ax + dx * end, cy + ay + dy * end);
    }
}
