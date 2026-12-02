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
        default void terrain(double west,double north,double scale,int l,int t,int r,int b) {}
    }

    private double centerX, centerZ;
    private boolean showTerrain = true;
    private areahint.vizedit.geometry.BoundaryTerrainCache terrainCache;

    public void setTerrain(areahint.vizedit.geometry.BoundaryTerrainCache.Reader reader) {
        terrainCache = new areahint.vizedit.geometry.BoundaryTerrainCache(reader);
    }

    public int terrainAt(int x,int z) { return terrainCache == null ? 0 : terrainCache.sample(x,z); }
    public void toggleTerrain() { showTerrain = !showTerrain; }
    public String terrainToggleKey() { return showTerrain ? "vizedit.ui.grid" : "vizedit.ui.map"; }
    private double scale = 2;
    private int left, top, right, bottom;
    private boolean fitted;
    private double fitWidth, fitHeight;
    private enum Tool { PEN, BOUNDARY, RECTANGLE, ELLIPSE, ERASER, WAND, PAN }
    private Iterable<? extends JsonElement> visibleAreas = Collections.emptyList();
    private Tool tool = Tool.PEN;
    private static final class Snapshot {
        final String vertices;
        final BoundaryBrush.State limits;
        final Area incomplete;
        Snapshot(String vertices,BoundaryBrush.State limits,Area incomplete) {
            this.vertices=vertices; this.limits=limits; this.incomplete=incomplete;
        }
    }
    private final Deque<Snapshot> history = new ArrayDeque<>(), future = new ArrayDeque<>();
    private BoundaryBrush.State limits = new BoundaryBrush.State();
    private Area incomplete;
    private String incompleteReason="";
    private BoundaryBrush.Stroke boundary;
    private BoundaryBrush.Result sample;
    private String parent;
    private int level=1;
    private String error = "";
    private boolean pressed, removing;
    private int startX, startY, lastX, lastY;
    private final ClassicPen pen = new ClassicPen(this);
    private int brushWidth = 4;
    private boolean shift, alt, ctrl;
    private String target;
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
        if (showTerrain) painter.terrain(worldX(left),worldZ(top),scale,left,top,right,bottom);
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
        Area currentShape=shape(vertices);
        fillDraft(painter,currentShape);
        if (incomplete==null) outline(painter, vertices, 0xffffd15b, tool != Tool.PEN);
        else for (double[] e : VizEditGeometry.segments(incomplete)) penSegment(painter,e,0xffffd15b);
        if (tool == Tool.PEN) drawPen(painter);
        if (pressed && sample!=null) {
            for (double[] edge : sample.guides()) clippedLine(painter,screenX(edge[0]),screenY(edge[1]),screenX(edge[2]),screenY(edge[3]),0xff65dae6);
            for (double[] edge : VizEditGeometry.segments(sample.shape())) clippedLine(painter,screenX(edge[0]),screenY(edge[1]),screenX(edge[2]),screenY(edge[3]),0xffffff77);
        } else if (pressed && tool != Tool.PAN && tool != Tool.PEN && tool != Tool.WAND) {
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

    private void penSegment(Painter painter,double[] e,int color) {
        clippedLine(painter,screenX(e[0]),screenY(e[1]),screenX(e[2]),screenY(e[3]),color);
    }

    // 用奇偶扫描线为正在编辑的草稿填色，尚待连接的多个外环与孔洞都可继续修改。
    private void fillDraft(Painter painter,Area shape) {
        if (shape.isEmpty()) return;
        List<double[]> edges=VizEditGeometry.segments(shape);
        List<double[]> visible=new ArrayList<>();
        for (double[] edge : edges) {
            double x1=screenX(edge[0]), y1=screenY(edge[1]), x2=screenX(edge[2]), y2=screenY(edge[3]);
            if (y1==y2 || Math.max(y1,y2)<=top || Math.min(y1,y2)>=bottom) continue;
            visible.add(y1<y2 ? new double[]{x1,y1,x2,y2} : new double[]{x2,y2,x1,y1});
        }
        visible.sort(java.util.Comparator.comparingDouble(a -> a[1]));
        List<double[]> active=new ArrayList<>();
        List<Double> hits=new ArrayList<>();
        int next=0;
        for (int y=top;y<bottom;y+=2) {
            double scan=y+.5;
            while (next<visible.size() && visible.get(next)[1]<=scan) active.add(visible.get(next++));
            active.removeIf(a -> a[3]<=scan);
            hits.clear();
            for (double[] a : active) hits.add(a[0]+(scan-a[1])*(a[2]-a[0])/(a[3]-a[1]));
            Collections.sort(hits);
            for (int i=1;i<hits.size();i+=2) {
                int x0=(int)Math.max(left,Math.min(right,hits.get(i-1))), x1=(int)Math.max(left,Math.min(right,hits.get(i)));
                if (x1>x0) painter.fill(x0,y,x1,Math.min(bottom,y+2),0x397cbaec);
            }
        }
    }
    private void drawPen(Painter painter) {
        List<ClassicPenPath.Vertex> stroke = pen.path().flatten(pen.closing(),null);
        for (int i=1;i<stroke.size();i++) penLine(painter,stroke.get(i-1),stroke.get(i),0xffffff77);
        for (ClassicPenPath.Anchor anchor : pen.path().anchors()) {
            penLine(painter,anchor.in,anchor.point,0xff55aeef);
            penLine(painter,anchor.out,anchor.point,0xff55aeef);
            marker(painter,anchor.in,1,0xff55aeef);
            marker(painter,anchor.out,1,0xff55aeef);
            marker(painter,anchor.point,2,0xffffd15b);
        }
    }
    private void marker(Painter painter, ClassicPenPath.Vertex v, int radius, int color) {
        int x=(int)Math.round(screenX(v.x)), y=(int)Math.round(screenY(v.z));
        if (x-radius>=left && x+radius<right && y-radius>=top && y+radius<bottom)
            painter.fill(x-radius,y-radius,x+radius+1,y+radius+1,color);
    }
    private void penLine(Painter painter, ClassicPenPath.Vertex a, ClassicPenPath.Vertex b,int color) {
        clippedLine(painter,screenX(a.x),screenY(a.z),screenX(b.x),screenY(b.z),color);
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
    public void forgetHistory() {
        history.clear(); future.clear(); pressed=false; pen.cancel(); error="";
        limits=new BoundaryBrush.State(); sample=null; boundary=null; incomplete=null; incompleteReason="";
    }
    public void draftContext(JsonObject draft,String target) {
        setTarget(target);
        int nextLevel=draft.get("level").getAsInt();
        String nextParent=ClassicArea.string(draft,"base-name");
        if (nextLevel!=level || !java.util.Objects.equals(parent,nextParent)) limits=limits.withoutHardConstraints();
        level=nextLevel; parent=nextParent;
    }
    public void modifiers(boolean shift,boolean alt,boolean ctrl) { this.shift=shift; this.alt=alt; this.ctrl=ctrl; }
    public int brushWidth() { return brushWidth; }
    public void brushWidth(int value) { brushWidth=Math.max(1,Math.min(256,value)); }
    public void setTarget(String name) { target=name; }
    public boolean pendingPen() { return pen.path().size() > 0; }
    public String pendingIssue() { return pendingPen() ? "vizedit.pen.unfinished" : incompleteReason; }
    public void selectPen() { tool = Tool.PEN; }
    public void finishPen() { pen.finishOpen(); }
    public void cancelPen() { pen.cancel(); }
    public void deleteAnchor() { pen.delete(); }
    void penError(String key) { error = key == null ? "vizedit.error.invalid" : key; }
    List<double[]> snapEdges() {
        List<double[]> edges = new ArrayList<>();
        for (JsonElement element : visibleAreas) {
            JsonObject area = element.getAsJsonObject();
            if (!java.util.Objects.equals(target,ClassicArea.string(area,"name"))) appendEdges(edges,area.getAsJsonArray("vertices"));
        }
        return edges;
    }
    void addInk(JsonArray vertices, Area ink) throws IOException {
        Area old=shape(vertices);
        applyShape(vertices,VizEditGeometry.union(old,ink),limits);
    }
    private Area shape(JsonArray vertices) {
        if (incomplete!=null) return new Area(incomplete);
        if (vertices.size()<3) return new Area();
        JsonObject holder=new JsonObject();
        holder.add("vertices",vertices);
        return ClassicChanges.shape(holder);
    }
    private void applyShape(JsonArray vertices,Area next,BoundaryBrush.State nextLimits) {
        Area previous=shape(vertices);
        if (next.equals(previous) && limits.same(nextLimits)) return;
        // 文件格式仅支持单环，画笔中途的孔洞与分离区域先保存在工作区，连接后再生成可提交的顶点。
        VizEditGeometry.Validation result = VizEditGeometry.validate(next);
        String key=result.valid() ? "" : result.errorKey();
        if (!next.isEmpty() && !result.valid() && !key.endsWith("holes") && !key.endsWith("disconnected"))
            throw new IllegalArgumentException(key);
        JsonArray ring=new JsonArray();
        if (result.valid()) for (ClassicPenPath.Vertex v : result.vertices()) {
            JsonObject point=new JsonObject(); point.addProperty("x",v.x); point.addProperty("z",v.z); ring.add(point);
        }
        remember(vertices.toString());
        incomplete = !result.valid() && !next.isEmpty() ? new Area(next) : null;
        incompleteReason = incomplete == null ? "" : key;
        replace(vertices,ring); limits=nextLimits;
    }
    private void remember(String before) {
        if (history.size()==64) history.removeLast();
        history.push(new Snapshot(before,limits,incomplete));
        future.clear();
    }

    public void press(JsonArray vertices, int px, int py, boolean remove) {
        error="";
        if (px < left || px >= right || py < top || py >= bottom) return;
        pressed=true;
        removing=remove;
        startX=lastX=px;
        startY=lastY=py;
        stroke = new Path2D.Double();
        stroke.moveTo(worldX(px),worldZ(py));
        if (tool == Tool.PEN && !remove) {
            pen.press(vertices,new ClassicPenPath.Vertex(worldX(px),worldZ(py)),6/scale,shift,alt,ctrl);
        } else if (tool==Tool.BOUNDARY && !remove) {
            JsonObject data=new JsonObject(); data.add("vertices",vertices);
            Area existing=shape(vertices), parentShape=null;
            List<Area> peers=new ArrayList<>();
            for (JsonElement entry : visibleAreas) {
                JsonObject area=entry.getAsJsonObject();
                String name=ClassicArea.string(area,"name");
                if (name!=null && name.equals(parent)) parentShape=ClassicChanges.shape(area);
                if (!java.util.Objects.equals(name,target) && area.has("level") && area.get("level").getAsInt()==level) peers.add(ClassicChanges.shape(area));
            }
            boundary=new BoundaryBrush.Stroke(existing,parentShape,peers,limits,terrainCache==null ? null : this::terrainAt,brushWidth);
            boundarySample(px,py);
        }
    }

    private void boundarySample(int x,int y) {
        try { sample=boundary.paint(new ClassicPenPath.Vertex(worldX(x),worldZ(y))); }
        catch (IllegalArgumentException invalid) { error=invalid.getMessage(); pressed=false; boundary=null; sample=null; }
    }

    public void drag(int px,int py) {
        if (!pressed || px == lastX && py == lastY) return;
        if (tool == Tool.PEN && !removing) pen.drag(new ClassicPenPath.Vertex(worldX(px),worldZ(py)),shift,alt);
        else if (tool == Tool.PAN) pan(px-lastX,py-lastY);
        else if (tool==Tool.BOUNDARY && boundary!=null) boundarySample(px,py);
        else if (tool == Tool.BOUNDARY || tool == Tool.ERASER) stroke.lineTo(worldX(px),worldZ(py));
        lastX=px;
        lastY=py;
    }

    public void release(JsonArray vertices,int px,int py) {
        if (!pressed) return;
        drag(px,py);
        pressed=false;
        if (boundary!=null && sample!=null) {
            try {
                Area optimized=VizEditGeometry.optimize(sample.shape(),shape(vertices),sample.state().forbidden());
                applyShape(vertices,optimized,sample.state());
            } catch (IllegalArgumentException rejected) { error=rejected.getMessage(); }
            boundary=null; sample=null; return;
        }
        if (tool == Tool.PAN) return;
        String before=vertices.toString();
        if (tool == Tool.PEN) {
            if (removing) {
                if (pen.active()) pen.delete(); else click(vertices,px,py,true);
            } else { pen.release(); return; }
        } else {
            try {
                Area previous=shape(vertices);
                Area result=new Area(previous);
                Area change = tool == Tool.WAND ? enclosedFace(vertices,px,py) : new Area(footprint());
                if (change == null || change.isEmpty()) { if (tool==Tool.WAND) error="vizedit.client.no_closed_region"; return; }
                if (tool == Tool.ERASER || removing) result.subtract(change);
                else result.add(change);
                applyShape(vertices,VizEditGeometry.optimize(result,previous,limits.forbidden()),limits);
                return;
            } catch (IllegalArgumentException invalid) {
                error=invalid.getMessage();
                return;
            }
        }
        if (!before.equals(vertices.toString())) {
            // 一次拖动产生一条历史记录，超出最近的操作数后丢弃最旧的一条。
            remember(before);
        }
    }

    private Shape footprint() {
        double x=worldX(startX), z=worldZ(startY), dx=worldX(lastX)-x, dz=worldZ(lastY)-z;
        if (shift && (tool==Tool.RECTANGLE || tool==Tool.ELLIPSE)) {
            double size = Math.max(Math.abs(dx),Math.abs(dz));
            dx = Math.copySign(size,dx); dz = Math.copySign(size,dz);
        }
        if (tool == Tool.RECTANGLE) return new Rectangle2D.Double(Math.min(x,x+dx), Math.min(z,z+dz), Math.abs(dx),Math.abs(dz));
        if (tool == Tool.ELLIPSE) return new Ellipse2D.Double(Math.min(x,x+dx), Math.min(z,z+dz), Math.abs(dx),Math.abs(dz));
        if (stroke.getBounds2D().getWidth()==0 && stroke.getBounds2D().getHeight()==0)
            return new Ellipse2D.Double(x-brushWidth/2.0,z-brushWidth/2.0,brushWidth,brushWidth);
        return new BasicStroke(brushWidth,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND).createStrokedShape(stroke);
    }

    private Area enclosedFace(JsonArray draft, int px, int py) {
        List<double[]> segments = new ArrayList<>();
        for (JsonElement entry : visibleAreas) appendEdges(segments,entry.getAsJsonObject().getAsJsonArray("vertices"));
        if (incomplete!=null) segments.addAll(VizEditGeometry.segments(incomplete)); else appendEdges(segments,draft);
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

    static JsonArray contour(Area area) throws IOException {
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

    private static JsonArray points(Area shape,Area forbidden) {
        JsonArray points=new JsonArray();
        if (shape.isEmpty()) return points;
        for (ClassicPenPath.Vertex v : VizEditGeometry.prepareForSave(shape,forbidden)) ClassicEditor.appendVertex(points,v.x,v.z);
        return points;
    }
    public boolean prepare(JsonArray vertices) {
        error=pendingIssue();
        if (!error.isEmpty()) return false;
        try {
            ClassicPolygon.validate(vertices);
            JsonArray ring=points(shape(vertices),null);
            if (!ring.equals(vertices)) { remember(vertices.toString()); replace(vertices,ring); }
            return true;
        } catch (IOException | IllegalArgumentException invalid) { error=invalid.getMessage(); return false; }
    }

    /** 安全简化遵循同一格偏移、旧边和笔画禁区规则，成功的修改可以撤销。 */
    public void simplify(JsonArray vertices) {
        if (vertices.size()<3) return;
        JsonObject data=new JsonObject(); data.add("vertices",vertices);
        try {
            JsonArray next=points(ClassicChanges.shape(data),limits.forbidden());
            if (!next.equals(vertices)) { remember(vertices.toString()); replace(vertices,next); }
        } catch (IllegalArgumentException rejected) { error=rejected.getMessage(); }
    }

    public void undo(JsonArray vertices) {
        if (tool == Tool.PEN && pen.active()) { pen.undo(); return; }
        if (history.isEmpty()) return;
        future.push(new Snapshot(vertices.toString(),limits,incomplete));
        restore(vertices,history.pop());
    }

    public void redo(JsonArray vertices) {
        if (tool == Tool.PEN && pen.active()) { pen.redo(); return; }
        if (future.isEmpty()) return;
        history.push(new Snapshot(vertices.toString(),limits,incomplete));
        restore(vertices,future.pop());
    }

    private void restore(JsonArray vertices,Snapshot saved) {
        replace(vertices,new JsonParser().parse(saved.vertices).getAsJsonArray());
        limits=saved.limits;
        incomplete=saved.incomplete;
        incompleteReason=incomplete==null ? "" : VizEditGeometry.validate(incomplete).errorKey();
    }
    private static void replace(JsonArray vertices,JsonArray source) {
        for (Iterator<JsonElement> it=vertices.iterator();it.hasNext();) { it.next(); it.remove(); }
        vertices.addAll(source);
    }
}
