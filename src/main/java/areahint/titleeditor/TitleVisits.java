package areahint.titleeditor;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** 每次连接独享到访记录。切换维度不丢记录，重复检测不生成触发事件。 */
public final class TitleVisits {
    private final Map<String, Set<String>> visited = new HashMap<>();
    private String dimension, current;

    public TitleProject.Visit enter(String dimensionId, String realName) {
        return enter(dimensionId, realName, null);
    }

    public TitleProject.Visit enter(String dimensionId, String realName, String id) {
        if (dimensionId == null) return null;
        String key = realName == null ? "dimension"
                : id == null || id.trim().isEmpty() ? "name:" + realName : "id:" + id;
        if (dimensionId.equals(dimension) && key.equals(current)) return null;
        dimension = dimensionId;
        current = key;
        return visited.computeIfAbsent(dimension, ignored -> new HashSet<>()).add(key)
                ? TitleProject.Visit.FIRST : TitleProject.Visit.RETURN;
    }

    // 切维度后可能在新数据就绪前立刻返回，下一次检测仍是一次真实进入。
    public void leave() { dimension = current = null; }

    public void clear() {
        leave();
        visited.clear();
    }
}
