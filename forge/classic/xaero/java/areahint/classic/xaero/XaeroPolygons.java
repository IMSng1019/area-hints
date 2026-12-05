package areahint.classic.xaero;

import areahint.classic.ClassicEditor;
import areahint.xaero.MinimapLevels;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.lwjgl.opengl.GL11;

/** 把域名投影到当前地图；凹多边形按奇偶规则填充，线段裁剪到实际地图边界。 */
final class XaeroPolygons {
    private static List<JsonObject> previous;
    private static final List<XaeroPolygons> shapes = new ArrayList<>();
    private static final List<MinimapLevels.Shape<XaeroPolygons>> labelShapes = new ArrayList<>();
    private static final MinimapLevels<XaeroPolygons> worldLevels = new MinimapLevels<>();
    private static final MinimapLevels<XaeroPolygons> minimapLevels = new MinimapLevels<>();
    private final double[] x, z, px, py, crossings;
    private final int rgb;
    private final JsonObject data;
    private final String name, display;
    private final int level;

    private XaeroPolygons(JsonObject data) {
        this.data = data;
        name = value(data, "name", "");
        display = value(data, "surfacename", name);
        level = data.get("level").getAsInt();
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

    private static String value(JsonObject data, String key, String fallback) {
        JsonElement item = data.get(key);
        if (item == null || !item.isJsonPrimitive() || item.getAsString().trim().isEmpty()) return fallback;
        return item.getAsString();
    }

    static void labels(ClassicXaero.Text text, int mx, int my, int w, int h, double camX, double camZ, double scale) {
        if (!(scale > 0)) return;
        drawNames(worldLevels, text, camX, Double.NaN, camZ, w * 0.5, h * 0.5, 1, 0, scale, w * 0.5, h * 0.5, false);
        XaeroPolygons hovered = null;
        double worldX = camX + (mx - w * 0.5) / scale, worldZ = camZ + (my - h * 0.5) / scale;
        for (XaeroPolygons shape : shapes) {
            if ((hovered == null || shape.level > hovered.level) && shape.inside(worldX,worldZ)) hovered = shape;
        }
        if (hovered != null && mx >= 0 && my >= 0 && mx < w && my < h) hovered.tooltip(text, mx, my, w, h);
    }

    private boolean inside(double wx, double wz) {
        boolean in = false;
        for (int i = 0, j = x.length - 1; i < x.length; j = i++) {
            if ((z[i] > wz) != (z[j] > wz) && wx < x[i] + (wz-z[i]) * (x[j]-x[i]) / (z[j]-z[i])) in = !in;
        }
        return in;
    }

    private void tooltip(ClassicXaero.Text text, int mouseX, int mouseY, int width, int height) {
        String none = text.translate("xaero.areahint.none");
        String unlimited = text.translate("xaero.areahint.unlimited");
        JsonObject bounds = data.has("altitude") && data.get("altitude").isJsonObject() ? data.getAsJsonObject("altitude") : new JsonObject();
        java.util.LinkedHashSet<String> signers = new java.util.LinkedHashSet<>();
        String primary = value(data, "signature", "");
        if (!primary.isEmpty()) signers.add(primary);
        if (data.has("signatures") && data.get("signatures").isJsonArray()) {
            for (JsonElement signer : data.getAsJsonArray("signatures")) if (signer.isJsonPrimitive()) signers.add(signer.getAsString());
        }
        String[] keys = {"name", "surface", "level", "base", "signature", "altitude", "color"};
        String[] values = {name, value(data,"surfacename",none), Integer.toString(level), value(data,"base-name",none),
                signers.isEmpty() ? none : String.join(", ",signers), value(bounds,"min",unlimited) + " ~ " + value(bounds,"max",unlimited),
                value(data,"color","#FFFFFF")};
        List<String> lines = new ArrayList<>();
        int maxWidth = Math.max(16, Math.min(260, width - 12)), maxLines = Math.max(1,(height - 10) / 10);
        for (int i = 0; i < keys.length && lines.size() < maxLines; i++) {
            wrap(lines, text.translate("xaero.areahint.tooltip." + keys[i]).replace("%s",values[i]), text, maxWidth, maxLines);
        }
        String description = ClassicEditor.CLIENT.mapDescription(name);
        if (description != null && !description.isEmpty()) wrap(lines, description, text, maxWidth, maxLines);
        int boxWidth = 0;
        for (String line : lines) boxWidth = Math.max(boxWidth, text.width(line));
        int left = Math.max(4, Math.min(mouseX + 10, width - boxWidth - 5));
        int top = Math.max(4, Math.min(mouseY + 12, height - 10 * lines.size() - 4));
        GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_COLOR_BUFFER_BIT | GL11.GL_CURRENT_BIT);
        try {
            GL11.glDisable(GL11.GL_TEXTURE_2D);
            GL11.glDisable(GL11.GL_DEPTH_TEST);
            GL11.glDisable(GL11.GL_CULL_FACE);
            GL11.glEnable(GL11.GL_BLEND);
            GL11.glBlendFunc(GL11.GL_SRC_ALPHA,GL11.GL_ONE_MINUS_SRC_ALPHA);
            GL11.glColor4f(0.05f,0.04f,0.08f,0.94f);
            GL11.glBegin(GL11.GL_QUADS);
            GL11.glVertex2d(left-3,top-3); GL11.glVertex2d(left+boxWidth+3,top-3);
            GL11.glVertex2d(left+boxWidth+3,top+lines.size()*10); GL11.glVertex2d(left-3,top+lines.size()*10);
            GL11.glEnd();
        } finally { GL11.glPopAttrib(); }
        for (String line : lines) { text.draw(line, left, top, 0xffeeeeee); top += 10; }
    }

    // 同一算法处理英文与无空格的中日韩描述；只测量可见行，避免长文拖慢地图。
    private static void wrap(List<String> lines, String value, ClassicXaero.Text text, int width, int limit) {
        int start = 0, length = 0;
        for (int i = 0; i < value.length() && lines.size() < limit;) {
            int end = i + Character.charCount(value.codePointAt(i));
            int advance = text.width(value.substring(i,end));
            if (value.charAt(i) == '\n' || (i > start && length + advance > width)) {
                lines.add(value.substring(start,i));
                start = value.charAt(i) == '\n' ? end : i;
                length = 0;
            }
            if (start <= i) length += advance;
            i = end;
        }
        if (lines.size() < limit && start < value.length()) lines.add(value.substring(start));
    }

    private static void refreshShapes() {
        List<JsonObject> snapshot = ClassicEditor.CLIENT.areas();
        if (previous == snapshot) return;
        shapes.clear();
        labelShapes.clear();
        minimapLevels.reset();
        worldLevels.reset();
        for (JsonObject area : snapshot) {
            XaeroPolygons shape = new XaeroPolygons(area);
            shapes.add(shape);
            JsonObject altitude = area.has("altitude") && area.get("altitude").isJsonObject()
                    ? area.getAsJsonObject("altitude") : null;
            labelShapes.add(new MinimapLevels.Shape<>(shape, shape.level, shape.x, shape.z,
                    height(altitude, "min", Double.NEGATIVE_INFINITY), height(altitude, "max", Double.POSITIVE_INFINITY)));
        }
        previous = snapshot;
    }

    private static double height(JsonObject altitude, String key, double fallback) {
        return altitude != null && altitude.has(key) && altitude.get(key).isJsonPrimitive()
                ? altitude.get(key).getAsDouble() : fallback;
    }

    static void drawWorld(double cameraX, double cameraZ, double halfW, double halfH, double scale) {
        if (!(scale > 0 && halfW > 0 && halfH > 0) || !Double.isFinite(scale)) return;
        refreshShapes();
        draw(shapes, cameraX, cameraZ, halfW, halfH, scale, 0, halfW, halfH, false);
    }

    static void drawMinimap(double cameraX, double cameraY, double cameraZ, double cx, double cy, double scale,
                            double angle, double halfW, double halfH, boolean circle, ClassicXaero.Text text) {
        if (!(scale > 0 && halfW > 0 && halfH > 0) || !Double.isFinite(scale)) return;
        refreshShapes();
        double cos = Math.cos(angle), sin = Math.sin(angle);
        draw(shapes, cameraX, cameraZ, cx, cy, cos * scale, sin * scale, halfW, halfH, circle);
        drawNames(minimapLevels, text, cameraX, cameraY, cameraZ, cx, cy, cos, sin, scale, halfW, halfH, circle);
    }

    private static void drawNames(MinimapLevels<XaeroPolygons> levels, ClassicXaero.Text text,
                                  double cameraX, double cameraY, double cameraZ, double cx, double cy,
                                  double cos, double sin, double scale, double halfW, double halfH, boolean circle) {
        List<MinimapLevels.Label<XaeroPolygons>> labels = levels.labels(labelShapes, cameraX, cameraY, cameraZ,
                cos, sin, scale, halfW, halfH, circle, shape -> shape.display, text::width, text.height());
        for (MinimapLevels.Label<XaeroPolygons> label : labels) {
            text.draw(label.text, (int) Math.round(cx + label.x), (int) Math.round(cy + label.y), 0xff000000 | label.value.rgb);
        }
    }

    private static void draw(List<XaeroPolygons> visible, double cameraX, double cameraZ, double cx, double cy,
                             double cos, double sin, double halfW, double halfH, boolean circle) {
        GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_COLOR_BUFFER_BIT | GL11.GL_CURRENT_BIT | GL11.GL_LINE_BIT);
        try {
            GL11.glDisable(GL11.GL_TEXTURE_2D);
            GL11.glDisable(GL11.GL_DEPTH_TEST);
            GL11.glDisable(GL11.GL_ALPHA_TEST);
            GL11.glDisable(GL11.GL_CULL_FACE);
            GL11.glEnable(GL11.GL_BLEND);
            GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
            GL11.glLineWidth(1);
            for (XaeroPolygons shape : visible) {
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
