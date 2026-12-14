package areahint.classic;

import com.google.gson.*;
import java.awt.geom.Area;
import java.awt.geom.Point2D;
import java.io.IOException;
import java.util.*;
import java.util.function.Consumer;

/** 只接受录点和顶点序号；服务端自行计算轮廓、二级顶点以及分割后继承的数据。 */
final class ClassicGeometryCommands {
    static boolean isGeometry(String op) { return acceptsPoints(op) || "deletehint".equals(op); }
    static boolean acceptsPoints(String op) { return Arrays.asList("expandarea","shrinkarea","dividearea","addhint").contains(op); }

    static boolean record(ClassicCommands.Session session, double x, double z) {
        if (!Double.isFinite(x) || !Double.isFinite(z) || Math.abs(x)>30_000_000 || Math.abs(z)>30_000_000 ||
                session.points.size() >= 8192) return false;
        ClassicEditor.appendVertex(session.points, x, z);
        return true;
    }

    static boolean stage(ClassicCommands.Session s, String step, String value, Consumer<String> reply) throws IOException {
        if (!isGeometry(s.op)) return false;
        String command = "/areahint " + s.op + " ";
        if ("continue".equals(step)) {
            reply.accept(command + ("deletehint".equals(s.op) ? "toggle <index>" : "point <x> <z>"));
            return true;
        }
        if ("point".equals(step) && acceptsPoints(s.op)) {
            String[] coords = value.trim().split("\\s+");
            if (coords.length != 2 || !record(s,Double.parseDouble(coords[0]),Double.parseDouble(coords[1])))
                throw ClassicChanges.error("geometry_coordinates");
            reply.accept("✓ " + s.points.size());
            return true;
        }
        if ("toggle".equals(step) && "deletehint".equals(s.op)) {
            int index = Integer.parseInt(value);
            if (index < 0 || index >= s.original.getAsJsonArray("vertices").size()) throw ClassicChanges.error("invalid");
            if (!s.removed.add(index)) s.removed.remove(index);
            reply.accept(s.removed.toString());
            return true;
        }
        if ("dividearea".equals(s.op) && Arrays.asList("name","surface","color","level","base").contains(step)) {
            String[] tokens = value.split(" ",2);
            int part = tokens.length == 2 && ("1".equals(tokens[0]) || "2".equals(tokens[0])) ?
                    Integer.parseInt(tokens[0])-1 : s.parts[0].has(field(step)) ? 1 : 0;
            String input = tokens.length == 2 && ("1".equals(tokens[0]) || "2".equals(tokens[0])) ? tokens[1].trim() : value;
            if (!ClassicCommands.validName(input)) throw ClassicChanges.error("invalid");
            if ("color".equals(step)) ClassicCommands.color(input);
            if ("level".equals(step)) {
                int level = Integer.parseInt(input);
                if (level < 1) throw ClassicChanges.error("level");
                s.parts[part].addProperty("level",level);
            } else if ("base".equals(step) && "null".equals(input)) s.parts[part].add("base-name",JsonNull.INSTANCE);
            else s.parts[part].addProperty(field(step),input);
            reply.accept(command + "save");
            return true;
        }
        return false;
    }
    private static String field(String step) {
        return "base".equals(step) ? "base-name" : "surface".equals(step) ? "surfacename" : step;
    }
    static void apply(ClassicCommands.Session s, JsonArray document, JsonObject record) throws IOException {
        JsonArray original = record.getAsJsonArray("vertices");
        if ("dividearea".equals(s.op)) { divide(s,document,record); return; }
        if ("shrinkarea".equals(s.op)) {
            ClassicPolygon.validate(s.points);
            ClassicDocuments.fitShrink(record, original, s.points, document, false);
            return;
        }
        JsonArray vertices = new JsonArray();
        if ("deletehint".equals(s.op)) {
            for (int i=0; i<original.size(); i++) if (!s.removed.contains(i)) vertices.add(original.get(i));
        } else if ("addhint".equals(s.op)) {
            List<JsonElement> ordered = new ArrayList<>();
            for (JsonElement point : original) ordered.add(point);
            for (JsonElement point : s.points) {
                int nearest = nearestEdge(ordered,point).edge;
                ordered.add(nearest+1,point);
            }
            for (JsonElement point : ordered) vertices.add(point);
        } else {
            ClassicPolygon.validate(s.points);
            Area shape = ClassicChanges.shape(record), brush = shape(s.points);
            shape.add(brush);
            vertices = ClassicCanvas.contour(shape);
        }
        if (s.points.size()==0 && s.removed.isEmpty() || vertices.equals(original)) throw ClassicChanges.error("no_changes");
        setVertices(record,vertices);
    }
    private static Area shape(JsonArray points) {
        JsonObject holder = new JsonObject(); holder.add("vertices",points);
        return ClassicChanges.shape(holder);
    }
    private static void setVertices(JsonObject record, JsonArray ring) throws IOException {
        ClassicPolygon.validate(ring);
        record.add("vertices",ring);
        record.add("second-vertices", new ClassicArea(record).bounds());
    }
    private static final class Projection {
        int edge;
        double fraction, distance = Double.POSITIVE_INFINITY;
        JsonObject point;
    }
    private static double coord(JsonElement e,String key) { return e.getAsJsonObject().get(key).getAsDouble(); }
    private static Projection nearestEdge(List<JsonElement> ring, JsonElement p) {
        Projection best = new Projection();
        double px = coord(p,"x"), pz = coord(p,"z");
        for (int i=0; i<ring.size(); i++) {
            JsonElement a = ring.get(i), b = ring.get((i+1)%ring.size());
            double x = coord(a,"x"), z = coord(a,"z"), dx = coord(b,"x")-x, dz = coord(b,"z")-z;
            if (dx==0 && dz==0) continue;
            double t = Math.min(1,Math.max(0,((px-x)*dx + (pz-z)*dz)/(dx*dx+dz*dz)));
            double hitX=x+t*dx, hitZ=z+t*dz, distance=Point2D.distanceSq(px,pz,hitX,hitZ);
            if (distance < best.distance) {
                best.distance = distance; best.edge = i; best.fraction = t;
                best.point = new JsonObject(); best.point.addProperty("x",hitX); best.point.addProperty("z",hitZ);
            }
        }
        return best;
    }
    private static void append(JsonArray points, JsonElement p) {
        if (points.size()>0 && same(points.get(points.size()-1),p) || points.size()>1 && same(points.get(0),p)) return;
        points.add(p);
    }
    private static boolean same(JsonElement a,JsonElement b) {
        return Math.abs(coord(a,"x")-coord(b,"x"))<1.e-8 && Math.abs(coord(a,"z")-coord(b,"z"))<1.e-8;
    }
    private static void walk(JsonArray points,List<JsonElement> ring,Projection start,Projection end) {
        append(points,start.point);
        double from = start.edge + start.fraction, to = end.edge + end.fraction;
        if (to <= from) to += ring.size();
        for (int i = (int)Math.floor(from)+1; i<to; i++) append(points,ring.get(i%ring.size()));
        append(points,end.point);
    }

    private static final class Crossing {
        final double along;
        final Projection boundary;
        Crossing(double along,Projection boundary) { this.along=along; this.boundary=boundary; }
    }
    private static List<Crossing> crossings(JsonArray stroke,List<JsonElement> ring) {
        List<Crossing> found=new ArrayList<>();
        for (int k=1; k<stroke.size(); k++) {
            JsonElement p=stroke.get(k-1), q=stroke.get(k);
            double x=coord(p,"x"), z=coord(p,"z"), dx=coord(q,"x")-x, dz=coord(q,"z")-z;
            for (int i=0; i<ring.size(); i++) {
                JsonElement a=ring.get(i), b=ring.get((i+1)%ring.size());
                double ax=coord(a,"x"), az=coord(a,"z"), ex=coord(b,"x")-ax, ez=coord(b,"z")-az;
                double determinant=dx*ez-dz*ex;
                if (determinant==0) continue;
                double t=((ax-x)*ez-(az-z)*ex)/determinant, u=((ax-x)*dz-(az-z)*dx)/determinant;
                if (t<0 || t>1 || u<0 || u>1) continue;
                Projection hit=new Projection();
                hit.edge=i; hit.fraction=u;
                hit.point=new JsonObject(); hit.point.addProperty("x",x+t*dx); hit.point.addProperty("z",z+t*dz);
                found.add(new Crossing(k-1+t,hit));
            }
        }
        found.sort(Comparator.comparingDouble(crossing -> crossing.along));
        for (int i=found.size()-1; i>0; i--)
            if (Math.abs(found.get(i).along-found.get(i-1).along)<1.e-9) found.remove(i);
        return found;
    }
    private static void divide(ClassicCommands.Session s, JsonArray document, JsonObject record) throws IOException {
        if (s.points.size()<2 || !s.parts[0].has("name") || !s.parts[1].has("name")) throw ClassicChanges.error("invalid");
        List<JsonElement> ring = new ArrayList<>();
        for (JsonElement p : record.getAsJsonArray("vertices")) ring.add(p);
        List<Crossing> hits=crossings(s.points,ring);
        if (hits.size()>2) throw ClassicChanges.error("geometry_disconnected");
        int last=s.points.size()-1;
        boolean startsInside=ClassicEditor.hit(record,coord(s.points.get(0),"x"),coord(s.points.get(0),"z"));
        Crossing start=new Crossing(0,nearestEdge(ring,s.points.get(0)));
        Crossing end=new Crossing(last,nearestEdge(ring,s.points.get(last)));
        if (!hits.isEmpty() && (!startsInside || hits.size()==2 || hits.get(0).along==0)) start=hits.get(0);
        if (!hits.isEmpty() && (start!=hits.get(0) || hits.size()==2)) end=hits.get(hits.size()-1);
        // 穿过边界的笔画使用实际交点，始于域名内部的折线从最近边延伸到首尾录点。
        JsonArray first = new JsonArray(), second = new JsonArray();
        walk(first,ring,start.boundary,end.boundary); walk(second,ring,end.boundary,start.boundary);
        for (int i=(int)Math.floor(end.along); i>=Math.ceil(start.along); i--)
            if (ClassicEditor.hit(record,coord(s.points.get(i),"x"),coord(s.points.get(i),"z"))) append(first,s.points.get(i));
        for (int i=(int)Math.ceil(start.along); i<=Math.floor(end.along); i++)
            if (ClassicEditor.hit(record,coord(s.points.get(i),"x"),coord(s.points.get(i),"z"))) append(second,s.points.get(i));
        JsonObject[] result = {ClassicAreas.copy(record).getAsJsonObject(),ClassicAreas.copy(record).getAsJsonObject()};
        // 分割新建两个域名，只允许声明了可继承的字段进入新记录。
        for (JsonObject part : result) {
            // 分割的两条记录均为新域名，即便沿用旧名也重新生成标识。
            part.remove("id");
            JsonElement old = part.remove("extensions");
            if (old != null && old.isJsonObject()) {
                JsonObject inherited = areahint.api.internal.Extensions.split(old.getAsJsonObject());
                if (inherited != null && !inherited.entrySet().isEmpty()) part.add("extensions", inherited);
            }
        }
        for (int i=0; i<2; i++) {
            for (Map.Entry<String,JsonElement> entry : s.parts[i].entrySet()) result[i].add(entry.getKey(),entry.getValue());
            setVertices(result[i],i==0 ? first : second);
            JsonObject exists = ClassicCommands.find(document,"name", ClassicArea.string(result[i],"name"));
            if (exists != null && exists != record) throw ClassicChanges.error("duplicate");
        }
        String a = ClassicArea.string(result[0],"name"), b = ClassicArea.string(result[1],"name");
        if (a.equals(b)) throw ClassicChanges.error("duplicate");
        Area coverage = shape(first); coverage.add(shape(second)); coverage.exclusiveOr(ClassicChanges.shape(record));
        Area overlap = shape(first); overlap.intersect(shape(second));
        if (!coverage.isEmpty() || !overlap.isEmpty()) throw ClassicChanges.error("geometry_self_intersection");
        Map<String,List<JsonObject>> children=new HashMap<>();
        for (JsonElement entry : document) {
            JsonObject child = entry.getAsJsonObject();
            children.computeIfAbsent(ClassicArea.string(child,"base-name"),ignored -> new ArrayList<>()).add(child);
        }
        for (JsonObject child : children.getOrDefault(s.target,Collections.emptyList())) {
            // 子域名只能完整位于其中一侧，跨过分割线时保留原存档并提示用户调整。
            Area geometry = ClassicChanges.shape(child);
            Area outsideFirst = new Area(geometry); outsideFirst.subtract(shape(first));
            geometry.subtract(shape(second));
            if (!outsideFirst.isEmpty() && !geometry.isEmpty()) throw ClassicChanges.error("children");
            int part=outsideFirst.isEmpty() ? 0 : 1;
            child.addProperty("base-name",part==0 ? a : b);
            int delta=result[part].get("level").getAsInt()-record.get("level").getAsInt();
            if (delta!=0) shiftLevels(child,children,delta);
        }
        for (Iterator<JsonElement> it = document.iterator(); it.hasNext();) if (it.next()==record) it.remove();
        document.add(result[0]); document.add(result[1]);
    }

    private static void shiftLevels(JsonObject child,Map<String,List<JsonObject>> children,int delta) throws IOException {
        Set<String> visited=new HashSet<>();
        Deque<JsonObject> remaining=new ArrayDeque<>();
        remaining.add(child);
        while (!remaining.isEmpty()) {
            JsonObject record=remaining.remove();
            String name=ClassicArea.string(record,"name");
            if (!visited.add(name)) throw ClassicChanges.error("cycle");
            long level=(long)record.get("level").getAsInt()+delta;
            if (level<1 || level>Integer.MAX_VALUE) throw ClassicChanges.error("level");
            record.addProperty("level",level);
            remaining.addAll(children.getOrDefault(name,Collections.emptyList()));
        }
    }
}
