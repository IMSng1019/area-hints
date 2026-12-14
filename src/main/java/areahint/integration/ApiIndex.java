package areahint.integration;

import areahint.api.internal.PathLookup;
import areahint.data.AreaData;
import areahint.file.JsonHelper;
import areahint.gamemode.AreaGamemodeResolver;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;

public final class ApiIndex {
    private ApiIndex() {}

    public static PathLookup build(String json) {
        List<AreaData> records = JsonHelper.fromJson(json);
        IdentityHashMap<AreaData, Integer> ordinals = new IdentityHashMap<>();
        for (int i = 0; i < records.size(); i++) ordinals.put(records.get(i), i);
        AreaGamemodeResolver resolver = new AreaGamemodeResolver(records);
        return (x, y, z) -> {
            List<AreaData> path = new ArrayList<>();
            resolver.findArea(x, y, z, path);
            int[] indices = new int[path.size()];
            for (int i = 0; i < indices.length; i++) indices[i] = ordinals.get(path.get(i));
            return indices;
        };
    }
}
