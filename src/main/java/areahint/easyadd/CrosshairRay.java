package areahint.easyadd;

/** 各加载器共享准心射线范围，具体方块和流体的选取形状交给游戏判断。 */
public final class CrosshairRay {
    private CrosshairRay() {}

    public interface LoadedChunks {
        boolean contains(int chunkX, int chunkZ);
    }

    public interface Segment<T> {
        // 只返回命中的方块坐标，未命中时返回 null，不能拿射线终点当作顶点。
        T hit(double x, double y, double z, double endX, double endY, double endZ);
    }

    public static <T> T cast(double x, double y, double z, float pitch, float yaw, int bottom, int height,
                             LoadedChunks loaded, Segment<T> segment) {
        double vertical = Math.toRadians(pitch), horizontal = Math.toRadians(yaw);
        double dx = component(-Math.sin(horizontal) * Math.cos(vertical));
        double dy = component(-Math.sin(vertical));
        double dz = component(Math.cos(horizontal) * Math.cos(vertical));
        double top = bottom + height;
        if (dy == 0 && (y < bottom || y >= top)) return null;

        // 高空俯视也能选到地面；从高度范围外一格开始检测，保留最顶层方块的外表面。
        double start = dy == 0 ? 0 : Math.max(0, ((dy > 0 ? bottom : top) - y) / dy - 1);
        double limit = dy == 0 ? Double.POSITIVE_INFINITY : ((dy > 0 ? top : bottom) - y) / dy;
        if (!(start < limit)) return null;

        // 沿 X/Z 的区块网格前进，遇到第一个未加载区块即停止，不依赖玩家交互距离或本地视距设置。
        int cx = (int) Math.floor((x + dx * start) / 16);
        int cz = (int) Math.floor((z + dz * start) / 16);
        int stepX = (int) Math.signum(dx), stepZ = (int) Math.signum(dz);
        while (start < limit && loaded.contains(cx, cz)) {
            double nextX = edge(cx, x, dx);
            double nextZ = edge(cz, z, dz);
            double end = Math.min(limit, Math.min(nextX, nextZ));
            // 旧版原版射线单次最多遍历约 200 格，陡峭视角也分段检测，整条射线不设固定长度。
            while (start < end) {
                double next = Math.min(end, start + 96);
                T hit = segment.hit(x + dx * start, y + dy * start, z + dz * start,
                        x + dx * next, y + dy * next, z + dz * next);
                if (hit != null) return hit;
                start = next;
            }
            if (nextX <= nextZ) cx += stepX;
            if (nextZ <= nextX) cz += stepZ;
        }
        return null;
    }

    private static double edge(int chunk, double origin, double direction) {
        if (direction == 0) return Double.POSITIVE_INFINITY;
        double boundary = (chunk + (direction > 0 ? 1 : 0)) * 16.0;
        return (boundary - origin) / direction;
    }

    // 沿坐标轴或竖直瞄准时，消除三角函数残差，防止误入相邻区块。
    private static double component(double value) {
        return Math.abs(value) < 1e-12 ? 0 : value;
    }
}
