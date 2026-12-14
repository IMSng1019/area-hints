package areahint.api.v1;

import java.util.*;

// 同一条记录在一次写入中只发一个总事件，可同时包含改名、改边界等多种变化。
public interface AreaChange {
    enum Kind { CREATED, DELETED, RENAMED, UPDATED, BOUNDARY, HIERARCHY, SPLIT, FIELD, DIMENSION }
    enum Origin { STORAGE, SYNC, RELOAD, API_EDIT, FIELD_WRITE, APPROVAL, SPLIT }
    Set<Kind> kinds();
    Origin origin();
    Optional<UUID> actor();
    Optional<AreaView> before();
    Optional<AreaView> after();
    AreaSnapshot previous();
    AreaSnapshot current();
    Set<String> changedKeys();
    // 外层为模组 ID，内层为原样字段名，键名中的点不解释为路径。
    Map<String, Set<String>> changedFields();
    List<AreaView> splitResults();
}
