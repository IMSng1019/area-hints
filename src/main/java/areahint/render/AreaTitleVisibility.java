package areahint.render;

import java.util.Objects;
import java.util.function.UnaryOperator;

/** 记录当前维度内的真实域名，控制一次域名停留期间的跳字。 */
public final class AreaTitleVisibility {
    private String currentArea;
    private boolean detected;
    private boolean hidden;

    public void reset() {
        currentArea = null;
        detected = false;
        hidden = false;
    }

    public boolean hasDetection() {
        return detected;
    }

    public boolean isVisible() {
        return detected && !hidden;
    }

    /** parentOf 按真实名称查找低一级的父节点，顶级域名或断链返回 null。 */
    public boolean update(String nextArea, boolean hideOnReturn, UnaryOperator<String> parentOf) {
        if (!detected || !Objects.equals(currentArea, nextArea)) {
            hidden = hideOnReturn && isReturnTo(nextArea, parentOf);
            currentArea = nextArea;
            detected = true;
        }
        return !hidden;
    }

    private boolean isReturnTo(String nextArea, UnaryOperator<String> parentOf) {
        if (currentArea == null) return false;
        // 同一维度内离开所有普通域名，即回到这一整条层级链的维度域名。
        if (nextArea == null) return true;
        for (String parent = parentOf.apply(currentArea); parent != null; parent = parentOf.apply(parent)) {
            if (nextArea.equals(parent)) return true;
        }
        return false;
    }
}
