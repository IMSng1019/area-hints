package areahint.titleeditor;

import areahint.titleeditor.TitleArtwork.Plane;
import areahint.titleeditor.TitleEditorPanel.Canvas;
import areahint.titleeditor.TitlePath.Node;

/** 钢笔新建节点时向两侧拉出控制柄，已有曲线可以分别调整两侧切线。 */
final class TitlePathEditor {
    enum Tool { PEN, LINE, RECT, ELLIPSE, NODE, IN, OUT }
    private final TitlePaint p;
    Tool tool = Tool.PEN;
    int index;
    private int startX, startY;

    TitlePathEditor(TitlePaint paint) {
        p = paint;
        if (p.plane().path != null) tool = Tool.NODE;
    }

    Node node() {
        TitlePath path = p.plane().path;
        if (path == null) return null;
        index = Math.floorMod(index, path.nodes.size());
        return path.nodes.get(index);
    }

    void nudge(int dx, int dy) {
        Node n = node();
        if (n == null) return;
        p.change(() -> {
            n.x = Math.max(0, Math.min(p.art.width - 1, n.x + dx));
            n.y = Math.max(0, Math.min(p.art.height - 1, n.y + dy));
        });
    }

    void remove() {
        TitlePath path = p.plane().path;
        if (path == null) return;
        Node selected = node();
        p.change(() -> {
            path.nodes.remove(selected);
            if (path.nodes.isEmpty()) p.plane().path = null;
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
        TitlePath path = plane.path;
        if (tool == Tool.NODE || tool == Tool.IN || tool == Tool.OUT) {
            if (path == null) return false;
            if (tool == Tool.NODE) {
                double best = Double.MAX_VALUE;
                for (int i = 0; i < path.nodes.size(); i++) {
                    Node n = path.nodes.get(i);
                    double d = Math.hypot(n.x - startX, n.y - startY);
                    if (d < best) { index = i; best = d; }
                }
                p.revision++;
            }
            return true;
        }
        if (tool == Tool.PEN && path != null && path.nodes.size() == TitlePath.LIMIT) return false;
        p.editValue(() -> {
            if (path == null) plane.path = create();
            if (tool == Tool.PEN) {
                index = plane.path.nodes.size();
                plane.path.nodes.add(new Node(startX, startY));
            } else {
                index = 0;
                plane.path.shape(startX, startY, startX, startY, tool == Tool.LINE, tool == Tool.ELLIPSE);
            }
        });
        return true;
    }

    void move(int x, int y) {
        int at = p.raster.new Mapping(p.plane()).source(x, y);
        Node n = node();
        if (at < 0 || n == null) return;
        int u = at % p.art.width, v = at / p.art.width;
        p.editValue(() -> {
            switch (tool) {
                case PEN: n.handles(n.x - u, n.y - v, u - n.x, v - n.y); break;
                case NODE: n.x = u; n.y = v; break;
                case IN: n.inX = u - n.x; n.inY = v - n.y; break;
                case OUT: n.outX = u - n.x; n.outY = v - n.y; break;
                default: p.plane().path.shape(startX, startY, u, v, tool == Tool.LINE, tool == Tool.ELLIPSE);
            }
        });
    }

    // 原稿上的选点与虚线只在编辑页叠加，导出和实播不带辅助标记。
    void guides(Canvas c, int x, int y, int w, int h, int l, int t, int r, int b) {
        TitlePath path = p.plane().path;
        if (path == null || p.plane().hidden) return;
        Node current = node();
        int steps = Math.min(512, path.nodes.size() * 18);
        for (int i = 0; i <= steps; i++) {
            double f = i / (double) steps;
            mark(c, x, y, w, h, l, t, r, b, path.point(f, false), path.point(f, true), 0, 0xb367e5c4);
        }
        for (Node n : path.nodes)
            mark(c, x, y, w, h, l, t, r, b, n.x, n.y, 2, n == current ? 0xffffbf57 : 0xff67e5c4);
        for (int i = 1; i <= 16; i++) {
            double f = i / 16.0;
            mark(c, x, y, w, h, l, t, r, b, current.x + f * current.inX, current.y + f * current.inY,
                    i == 16 ? 1 : 0, 0xff6fbbff);
            mark(c, x, y, w, h, l, t, r, b, current.x + f * current.outX, current.y + f * current.outY,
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
