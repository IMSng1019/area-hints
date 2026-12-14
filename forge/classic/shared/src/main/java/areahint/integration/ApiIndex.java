package areahint.integration;

import areahint.api.internal.PathLookup;
import areahint.classic.ClassicAreas;

// 五个经典版复用本地按父级向下匹配的域名检测器。
public final class ApiIndex {
    private ApiIndex() { }

    public static PathLookup build(String json) {
        return ClassicAreas.apiIndex(json);
    }
}
