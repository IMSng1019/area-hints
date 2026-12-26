package areahint.titleeditor;

import areahint.titleeditor.TitleArtwork.Plane;
import areahint.titleeditor.TitleEditorPanel.Canvas;
import areahint.titleeditor.TitlePath.Node;

/** 钢笔新建节点时向两侧拉出控制柄，已有曲线可以分别调整两侧切线。 */
final class TitlePathEditor {
    enum Tool { PEN, LINE, RECT, ELLIPSE, NODE, IN, OUT, AXIS }
    private final TitlePaint p;
    Tool tool = Tool.PEN;
    int index;
    private int startX, startY;
    private Plane pending;
    private TitlePath dragStart;
    boolean moving;

    TitlePathEditor(TitlePaint paint) {
        p = paint;
        if (p.path() != null) tool = Tool.NODE;
    }

    TitlePath path() { return pending == p.plane() ? null : p.path(); }

    void select(int next) {
        pending = null;
        moving = false;
        p.activePath = Math.floorMod(next, Math.max(1, p.plane().count()));
        index = 0;
        tool = Tool.NODE;
    }

    void newPath() {
        if (p.plane().count() >= TitleArtwork.MAX_PATHS) return;
        // 等第一笔落下再添加，返回或取消都不会留下空节点路径。
        pending = p.plane();
        moving = false;
        index = 0;
        tool = Tool.PEN;
    }

    void duplicate() {
        Plane plane = p.plane();
        TitlePath path = path();
        if (path == null || plane.count() >= TitleArtwork.MAX_PATHS) return;
        p.change(() -> {
            plane.add(path.copy());
            select(plane.count() - 1);
        });
    }

    void reorder(int delta) {
        int next = p.activePath + delta;
        if (next < 0 || next >= p.plane().count()) return;
        p.change(() -> {
            p.plane().swap(p.activePath, next);
            select(next);
        });
    }

    void deletePath() {
        if (path() == null) return;
        p.change(() -> {
            p.plane().removePath(p.activePath);
            select(Math.max(0, p.activePath - 1));
            if (path() == null) tool = Tool.PEN;
        });
    }

    Node node() {
        TitlePath path = path();
        if (path == null) return null;
        index = Math.floorMod(index, path.nodes.size());
        return path.nodes.get(index);
    }

    void nudge(int dx, int dy) {
        Node n = node();
        if (n == null) return;
        if (moving) {
            TitlePath start = path().copy();
            p.change(() -> translate(start, dx, dy));
            return;
        }
        p.change(() -> {
            n.x = Math.max(0, Math.min(p.art.width - 1, n.x + dx));
            n.y = Math.max(0, Math.min(p.art.height - 1, n.y + dy));
        });
    }

    void remove() {
        TitlePath path = path();
        if (path == null) return;
        Node selected = node();
        p.change(() -> {
            path.nodes.remove(selected);
            if (path.nodes.isEmpty()) {
                p.plane().removePath(p.activePath);
                select(Math.max(0, p.activePath - 1));
                if (path() == null) tool = Tool.PEN;
            }
            else index = Math.min(index, path.nodes.size() - 1);
        });
    }

    private TitlePath create() {
        TitlePath path = new TitlePath();
        path.color = path.stroke = p.color;
        path.end = p.secondary;
        path.size = p.size;
        path.mirrorX = p.symmetryX;
        path.mirrorY = p.symmetryY;
        if (p.mask || p.plane().adjustment) path.mode = TitlePath.Mode.MASK;
        return path;
    }

    boolean begin(int x, int y) {
        Plane plane = p.plane();
        if (plane.frame >= 0 && plane.frame != p.frame) return false;
        int at = p.raster.new Mapping(plane).source(x, y);
        if (at < 0) return false;
        startX = at % p.art.width;
        startY = at / p.art.width;
        TitlePath path = path();
        dragStart = null;
        if (moving && path != null) {
            dragStart = path.copy();
            return true;
        }
        if (tool == Tool.AXIS) {
            if (path == null || path.hidden || path.mode != TitlePath.Mode.DRAW) return false;
            dragStart = path.copy();
            return true;
        }
        if (tool == Tool.NODE || tool == Tool.IN || tool == Tool.OUT) {
            if (path == null) return false;
            if (tool == Tool.NODE) {
                double best = Double.MAX_VALUE;
                for (int i = 0; i < path.nodes.size(); i++) {
                    Node n = path.nodes.get(i);
                    double d = Math.hypot(n.px() - startX, n.py() - startY);
                    if (d < best) { index = i; best = d; }
                }
                p.revision++;
            }
            return true;
        }
        if (tool == Tool.PEN && path != null && path.nodes.size() == TitlePath.LIMIT) return false;
        p.editValue(() -> {
            if (path == null) {
                plane.add(create());
                p.activePath = plane.count() - 1;
                pending = null;
            }
            TitlePath active = p.path();
            if (tool == Tool.PEN) {
                index = active.nodes.size();
                active.nodes.add(new Node(startX, startY));
            } else {
                index = 0;
                active.shape(startX, startY, startX, startY, tool == Tool.LINE, tool == Tool.ELLIPSE);
            }
        });
        return true;
    }

    // 所有节点使用同一夹紧位移，触及边缘时不会把形状挤扁，控制柄保持相对位置。
    private void translate(TitlePath start, int dx, int dy) {
        for (Node n : start.nodes) {
            dx = Math.max(-n.x, Math.min(p.art.width - 1 - n.x, dx));
            dy = Math.max(-n.y, Math.min(p.art.height - 1 - n.y, dy));
        }
        TitlePath current = path();
        if (start.axis != null) current.axis = start.axis.translate(dx, dy);
        for (int i = 0; i < current.nodes.size(); i++) {
            Node from = start.nodes.get(i), to = current.nodes.get(i);
            to.x = from.x + dx;
            to.y = from.y + dy;
        }
    }

    void move(int x, int y) {
        int at = p.raster.new Mapping(p.plane()).source(x, y);
        Node n = node();
        if (at < 0 || n == null) return;
        int u = at % p.art.width, v = at / p.art.width;
        p.editValue(() -> {
            if (tool == Tool.AXIS && !moving && dragStart != null) {
                TitlePath current = path();
                boolean changed = startX != u || startY != v;
                current.fill = changed || dragStart.fill;
                current.gradient = changed || dragStart.gradient;
                current.axis = changed ? TitleGradientAxis.line(startX + .5, startY + .5, u - startX, v - startY)
                        : dragStart.axis;
                return;
            }
            if (dragStart != null) {
                translate(dragStart, u - startX, v - startY);
                return;
            }
            switch (tool) {
                case PEN: n.handles(n.x - u, n.y - v, u - n.x, v - n.y); break;
                case NODE: n.x = u; n.y = v; break;
                case IN: n.clearPair(2); n.inX = u - n.x; n.inY = v - n.y; break;
                case OUT: n.clearPair(4); n.outX = u - n.x; n.outY = v - n.y; break;
                default: path().shape(startX, startY, u, v, tool == Tool.LINE, tool == Tool.ELLIPSE);
            }
        });
    }

    // 原稿上的选点与虚线只在编辑页叠加，导出和实播不带辅助标记。
    void guides(Canvas c, int x, int y, int w, int h, int l, int t, int r, int b) {
        TitlePath path = path();
        if (p.plane().hidden) return;
        for (int n = 0; n < p.plane().count(); n++) {
            TitlePath other = p.plane().path(n);
            if (other == path || other.hidden) continue;
            int dots = Math.min(192, other.nodes.size() * 10);
            for (int j = 0; j <= dots; j++) {
                double f = j / (double) dots;
                mark(c, x, y, w, h, l, t, r, b, other.point(f, false), other.point(f, true), 0, 0x997588a0);
            }
        }
        if (path == null || path.hidden) return;
        if (tool == Tool.AXIS && !moving && path.axis != null && path.gradient) {
            TitleGradientAxis axis = path.axis;
            for (int i = 0; i <= 40; i++) {
                double f = i / 40.0;
                mark(c, x, y, w, h, l, t, r, b, axis.x - .5 + f * axis.a, axis.y - .5 + f * axis.b,
                        i == 0 || i == 40 ? 3 : 0, i == 0 ? 0xff74baff : 0xffffbf57);
            }
            return;
        }
        Node current = node();
        int steps = Math.min(512, path.nodes.size() * 18);
        for (int i = 0; i <= steps; i++) {
            double f = i / (double) steps;
            mark(c, x, y, w, h, l, t, r, b, path.point(f, false), path.point(f, true), 0, 0xb367e5c4);
        }
        for (Node n : path.nodes)
            mark(c, x, y, w, h, l, t, r, b, n.px(), n.py(), 2, n == current ? 0xffffbf57 : 0xff67e5c4);
        for (int i = 1; i <= 16; i++) {
            double f = i / 16.0;
            mark(c, x, y, w, h, l, t, r, b, current.px() + f * current.ix(), current.py() + f * current.iy(),
                    i == 16 ? 1 : 0, 0xff6fbbff);
            mark(c, x, y, w, h, l, t, r, b, current.px() + f * current.ox(), current.py() + f * current.oy(),
                    i == 16 ? 1 : 0, 0xffff8585);
        }
    }

    private void mark(Canvas c, int x, int y, int w, int h, int l, int t, int r, int b,
                      double u, double v, int radius, int color) {
        int width = p.art.width, height = p.art.height;
        int px = x + (int) Math.floor((TitlePaintComposite.target(p.plane(), width, height, u, v, false) + .5) * w / width);
        int py = y + (int) Math.floor((TitlePaintComposite.target(p.plane(), width, height, u, v, true) + .5) * h / height);
        if (px < l || px >= r || py < t || py >= b) return;
        c.box(Math.max(l, px - radius), Math.max(t, py - radius), Math.min(r, px + radius + 1), Math.min(b, py + radius + 1), color);
    }
}
