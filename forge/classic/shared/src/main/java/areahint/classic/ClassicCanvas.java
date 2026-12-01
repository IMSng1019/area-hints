package areahint.classic;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.awt.BasicStroke;
import java.awt.Shape;
import java.awt.geom.*;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Iterator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** 五套 GUI 共用坐标变换，Painter 负责对应版本的实际绘制调用。 */
public final class ClassicCanvas {
    public interface Painter {
        void fill(int left, int top, int right, int bottom, int argb);
        void line(int x1, int y1, int x2, int y2, int argb);
        void text(String text, int x, int y, int argb);
    }

    private double centerX, centerZ;
    private double scale = 2;
    private int left, top, right, bottom;
    private boolean fitted;
    private double fitWidth, fitHeight;
    private enum Tool { PEN, BOUNDARY, RECTANGLE, ELLIPSE, ERASER, WAND, PAN }
    private Iterable<? extends JsonElement> visibleAreas = Collections.emptyList();
    private Tool tool = Tool.PEN;
    private final Deque<String> history = new ArrayDeque<>(), future = new ArrayDeque<>();
    private String error = "";
    private boolean pressed, removing;
    private int startX, startY, lastX, lastY, movingPoint = -1;
    private Path2D.Double stroke;

    public ClassicCanvas(double centerX, double centerZ) {
        this.centerX = centerX;
        this.centerZ = centerZ;
    }

    public void draw(Painter painter, int left, int top, int right, int bottom,
                     Iterable<? extends JsonElement> snapshot, JsonArray vertices) {
        this.left = left;
        this.top = top;
        this.right = right;
        this.bottom = bottom;
        visibleAreas = snapshot;
        if (right <= left || bottom <= top) return;
        if (fitted) {
            scale = clampScale(Math.min((right-left) / fitWidth, (bottom-top) / fitHeight) * 0.85);
            fitted = false;
        }
        painter.fill(left, top, right, bottom, 0xff19232b);
        double grid = Math.pow(2, Math.ceil(Math.log(32 / scale) / Math.log(2)));
        double firstX = Math.ceil(worldX(left) / grid) * grid;
        for (int i=0; i <= (right-left)/32+1; i++) {
            int px = (int) Math.round(screenX(firstX + i*grid));
            if (px < left || px >= right) continue;
            painter.line(px, top, px, bottom - 1, 0xff354651);
        }
        double firstZ = Math.ceil(worldZ(top) / grid) * grid;
        for (int i=0; i <= (bottom-top)/32+1; i++) {
            int py = (int) Math.round(screenY(firstZ + i*grid));
            if (py < top || py >= bottom) continue;
            painter.line(left, py, right - 1, py, 0xff354651);
        }
        for (JsonElement entry : snapshot) {
            JsonObject area = entry.getAsJsonObject();
            String color = ClassicArea.string(area, "color");
            int rgb = 0x7e9fae;
            if (color != null && color.matches("#[a-fA-F0-9]{6}")) rgb = Integer.parseInt(color.substring(1), 16);
            outline(painter, area.getAsJsonArray("vertices"), 0xff000000 | rgb, false);
        }
        outline(painter, vertices, 0xffffd15b, true);
        if (pressed && tool != Tool.PAN && tool != Tool.PEN && tool != Tool.WAND) {
            PathIterator lines = footprint().getPathIterator(null, 0.5/scale);
            double[] pos = new double[6];
            double x = 0, z = 0, sx = 0, sz = 0;
            while (!lines.isDone()) {
                int kind = lines.currentSegment(pos);
                if (kind == PathIterator.SEG_MOVETO) { sx=pos[0]; sz=pos[1]; }
                else {
                    if (kind == PathIterator.SEG_CLOSE) { pos[0]=sx; pos[1]=sz; }
                    clippedLine(painter,screenX(x),screenY(z),screenX(pos[0]),screenY(pos[1]),0xffffffff);
                }
                x=pos[0]; z=pos[1]; lines.next();
            }
        }
        painter.text("X " + Math.round(centerX) + "   Z " + Math.round(centerZ), left + 3, top + 3, 0xffe2ecee);
    }

    private void outline(Painter painter, JsonArray points, int color, boolean handles) {
        if (points == null || points.size() == 0) return;
        JsonObject previous = points.get(points.size()-1).getAsJsonObject();
        double x = screenX(previous.get("x").getAsDouble()), y = screenY(previous.get("z").getAsDouble());
        for (JsonElement element : points) {
            JsonObject point = element.getAsJsonObject();
            double nextX = screenX(point.get("x").getAsDouble()), nextY = screenY(point.get("z").getAsDouble());
            // 先裁剪世界边，避免视野外数百万格的线段拖慢旧版 GUI 的逐像素绘制。
            clippedLine(painter, x, y, nextX, nextY, color);
            if (handles && nextX >= left+2 && nextX < right-2 && nextY >= top+2 && nextY < bottom-2)
                painter.fill((int)nextX-2, (int)nextY-2, (int)nextX+3, (int)nextY+3, color);
            x = nextX;
            y = nextY;
        }
    }

    private int outside(double x, double y) {
        return (x < left ? 1 : x > right-1 ? 2 : 0) | (y < top ? 4 : y > bottom-1 ? 8 : 0);
    }

    private void clippedLine(Painter painter, double x, double y, double endX, double endY, int color) {
        if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(endX) || !Double.isFinite(endY)) return;
        while (true) {
            int start = outside(x, y), end = outside(endX, endY);
            if ((start & end) != 0) return;
            if ((start | end) == 0) {
                painter.line((int)Math.round(x), (int)Math.round(y), (int)Math.round(endX), (int)Math.round(endY), color);
                return;
            }
            int code = start != 0 ? start : end;
            double clippedX, clippedY;
            if ((code & 12) != 0) {
                clippedY = (code & 4) != 0 ? top : bottom-1;
                clippedX = x + (endX-x) * ((clippedY-y)/(endY-y));
            } else {
                clippedX = (code & 1) != 0 ? left : right-1;
                clippedY = y + (endY-y) * ((clippedX-x)/(endX-x));
            }
            if (start != 0) { x = clippedX; y = clippedY; }
            else { endX = clippedX; endY = clippedY; }
        }
    }

    private double screenX(double x) { return (left+right)*0.5 + (x-centerX)*scale; }
    private double screenY(double z) { return (top+bottom)*0.5 + (z-centerZ)*scale; }
    public double worldX(int px) { return centerX + (px-(left+right)*0.5)/scale; }
    public double worldZ(int py) { return centerZ + (py-(top+bottom)*0.5)/scale; }
    private static double clampScale(double n) { return Math.max(0.000001, Math.min(64, n)); }

    public void zoom(double amount, int mouseX, int mouseY) {
        double x = worldX(mouseX), z = worldZ(mouseY);
        scale = clampScale(scale * Math.pow(1.25, Math.signum(amount)));
        centerX += x-worldX(mouseX);
        centerZ += z-worldZ(mouseY);
    }

    public void pan(int px, int py) { centerX -= px/scale; centerZ -= py/scale; }

    public void click(JsonArray vertices, int mouseX, int mouseY, boolean remove) {
        if (mouseX < left || mouseX >= right || mouseY < top || mouseY >= bottom) return;
        if (!remove) {
            ClassicEditor.appendVertex(vertices, worldX(mouseX), worldZ(mouseY));
            return;
        }
        JsonElement nearest = null;
        double radius = 10;
        for (JsonElement point : vertices) {
            JsonObject p = point.getAsJsonObject();
            double distance = Math.hypot(screenX(p.get("x").getAsDouble())-mouseX, screenY(p.get("z").getAsDouble())-mouseY);
            if (distance <= radius) { radius = distance; nearest = point; }
        }
        for (Iterator<JsonElement> it = vertices.iterator(); it.hasNext();) {
            if (it.next() == nearest) { it.remove(); break; }
        }
    }

    public void fit(JsonArray vertices) {
        if (vertices == null || vertices.size() == 0) return;
        double minX = Double.POSITIVE_INFINITY, maxX = Double.NEGATIVE_INFINITY;
        double minZ = Double.POSITIVE_INFINITY, maxZ = Double.NEGATIVE_INFINITY;
        for (JsonElement element : vertices) {
            JsonObject point = element.getAsJsonObject();
            double x = point.get("x").getAsDouble(), z = point.get("z").getAsDouble();
            minX = Math.min(minX,x); maxX = Math.max(maxX,x);
            minZ = Math.min(minZ,z); maxZ = Math.max(maxZ,z);
        }
        centerX = (minX+maxX)*0.5;
        centerZ = (minZ+maxZ)*0.5;
        fitWidth = Math.max(4, maxX-minX);
        fitHeight = Math.max(4, maxZ-minZ);
        fitted = true;
    }

    public String toolKey() { return "vizedit.tool." + tool.name().toLowerCase(java.util.Locale.ROOT); }
    public void nextTool() { pressed=false; tool = Tool.values()[(tool.ordinal()+1)%Tool.values().length]; }
    public String errorKey() { return error; }
    public void forgetHistory() { history.clear(); future.clear(); pressed=false; error=""; }

    public void press(JsonArray vertices, int px, int py, boolean remove) {
        error="";
        if (px < left || px >= right || py < top || py >= bottom) return;
        pressed=true;
        removing=remove;
        startX=lastX=px;
        startY=lastY=py;
        stroke = new Path2D.Double();
        stroke.moveTo(worldX(px),worldZ(py));
        movingPoint=-1;
        if (tool == Tool.PEN && !remove) {
            double distance=7;
            for (int i=0; i<vertices.size(); i++) {
                JsonObject p=vertices.get(i).getAsJsonObject();
                double d=Math.hypot(screenX(p.get("x").getAsDouble())-px,screenY(p.get("z").getAsDouble())-py);
                if (d < distance) { movingPoint=i; distance=d; }
            }
        }
    }

    public void drag(int px,int py) {
        if (!pressed || px == lastX && py == lastY) return;
        if (tool == Tool.PAN) pan(px-lastX,py-lastY);
        else if (tool == Tool.BOUNDARY || tool == Tool.ERASER) stroke.lineTo(worldX(px),worldZ(py));
        lastX=px;
        lastY=py;
    }

    public void release(JsonArray vertices,int px,int py) {
        if (!pressed) return;
        drag(px,py);
        pressed=false;
        if (tool == Tool.PAN) return;
        String before=vertices.toString();
        if (tool == Tool.PEN) {
            if (movingPoint < 0 || removing) click(vertices,px,py,removing);
            else if (px != startX || py != startY) {
                JsonObject p=vertices.get(movingPoint).getAsJsonObject();
                p.addProperty("x",Math.rint(worldX(px)*10)/10);
                p.addProperty("z",Math.rint(worldZ(py)*10)/10);
            }
        } else {
            try {
                JsonObject draft = new JsonObject();
                draft.add("vertices",vertices);
                Area result = vertices.size() >= 3 ? ClassicChanges.shape(draft) : new Area();
                Area change = tool == Tool.WAND ? enclosedFace(vertices,px,py) : new Area(footprint());
                if (change == null) { error="vizedit.client.no_closed_region"; return; }
                if (tool == Tool.ERASER || removing) result.subtract(change);
                else result.add(change);
                replace(vertices, contour(result));
            } catch (IOException invalid) {
                error=invalid.getMessage();
                return;
            }
        }
        if (!before.equals(vertices.toString())) {
            // 一次拖动产生一条历史记录，超出最近的操作数后丢弃最旧的一条。
            if (history.size()==64) history.removeLast();
            history.push(before);
            future.clear();
        }
    }

    private Shape footprint() {
        double x=worldX(startX), z=worldZ(startY), dx=worldX(lastX)-x, dz=worldZ(lastY)-z;
        if (tool == Tool.RECTANGLE) return new Rectangle2D.Double(Math.min(x,x+dx), Math.min(z,z+dz), Math.abs(dx),Math.abs(dz));
        if (tool == Tool.ELLIPSE) return new Ellipse2D.Double(Math.min(x,x+dx), Math.min(z,z+dz), Math.abs(dx),Math.abs(dz));
        if (stroke.getBounds2D().getWidth()==0 && stroke.getBounds2D().getHeight()==0) return new Ellipse2D.Double(x-2,z-2,4,4);
        return new BasicStroke(4,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND).createStrokedShape(stroke);
    }

    private Area enclosedFace(JsonArray draft, int px, int py) {
        List<double[]> segments = new ArrayList<>();
        for (JsonElement entry : visibleAreas) appendEdges(segments,entry.getAsJsonObject().getAsJsonArray("vertices"));
        appendEdges(segments,draft);
        return ClassicFenceFaces.faceAt(segments,Math.floor(worldX(px))+0.5,Math.floor(worldZ(py))+0.5);
    }

    private static void appendEdges(List<double[]> segments,JsonArray vertices) {
        if (vertices.size()<3) return;
        JsonObject a=vertices.get(vertices.size()-1).getAsJsonObject();
        for (JsonElement entry : vertices) {
            JsonObject b=entry.getAsJsonObject();
            segments.add(new double[]{a.get("x").getAsDouble(),a.get("z").getAsDouble(),
                    b.get("x").getAsDouble(),b.get("z").getAsDouble()});
            a=b;
        }
    }

    private static JsonArray contour(Area area) throws IOException {
        JsonArray points=new JsonArray();
        PathIterator path=area.getPathIterator(null,0.15);
        double[] p=new double[6];
        while (!path.isDone()) {
            int kind=path.currentSegment(p);
            if (kind == PathIterator.SEG_MOVETO && points.size()>0) {
                // 域名文件只能保存单外环；无效笔画保留原草稿供继续调整。
                throw ClassicChanges.error("geometry_disconnected");
            }
            if (kind != PathIterator.SEG_CLOSE) {
                double x=Math.rint(p[0]*10)/10, z=Math.rint(p[1]*10)/10;
                if (!samePoint(points,points.size()-1,x,z) && !samePoint(points,0,x,z)) ClassicEditor.appendVertex(points,x,z);
            }
            path.next();
        }
        if (points.size()>0) ClassicPolygon.validate(points);
        return points;
    }

    private static boolean samePoint(JsonArray points,int index,double x,double z) {
        if (index < 0 || index >= points.size()) return false;
        JsonObject p=points.get(index).getAsJsonObject();
        return p.get("x").getAsDouble()==x && p.get("z").getAsDouble()==z;
    }

    public void undo(JsonArray vertices) {
        if (history.isEmpty()) return;
        future.push(vertices.toString());
        replace(vertices,new JsonParser().parse(history.pop()).getAsJsonArray());
    }

    public void redo(JsonArray vertices) {
        if (future.isEmpty()) return;
        history.push(vertices.toString());
        replace(vertices,new JsonParser().parse(future.pop()).getAsJsonArray());
    }

    private static void replace(JsonArray vertices,JsonArray source) {
        for (Iterator<JsonElement> it=vertices.iterator();it.hasNext();) { it.next(); it.remove(); }
        vertices.addAll(source);
    }
}
