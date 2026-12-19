package areahint.api.internal;

/** 各版本主面板共用的分页与悬停范围，末页仍预留整页高度。 */
public final class QuickActionLayout {
    public final int x, width, startY, gap, actionY;
    public final int page, pages, first, rows;

    public QuickActionLayout(int screenWidth, int height, int builtIn, int count, int requestedPage) {
        width = Math.min(180, Math.max(1, screenWidth - 64));
        x = (screenWidth - width) / 2;
        int capacity = Math.max(1, (height - 40) / 24 - builtIn);
        pages = Math.max(1, (count + capacity - 1) / capacity);
        page = Math.max(0, Math.min(requestedPage, pages - 1));
        first = page * capacity;
        rows = Math.min(capacity, count - first);
        int reserved = builtIn + Math.min(count, capacity);
        // 小窗口先压缩行距，再缩减上方留白，保留标题与按钮的点击区域。
        gap = Math.max(20, Math.min(24, (height - 38 - 20) / (reserved - 1)));
        int lastStart = height - 20 - (reserved - 1) * gap;
        startY = Math.max(22, Math.min(lastStart, Math.max(38, lastStart / 2)));
        actionY = startY + builtIn * gap;
    }

    /** 禁用项仍提供悬停说明，箭头和行间隙不命中。 */
    public int hovered(int mouseX, int mouseY) {
        int y = mouseY - actionY;
        if (mouseX < x || mouseX >= x + width || y < 0 || y % gap >= 20 || y / gap >= rows) return -1;
        return first + y / gap;
    }
}
