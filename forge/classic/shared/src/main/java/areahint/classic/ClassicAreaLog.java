package areahint.classic;

import areahint.log.AsyncLogManager;
import com.google.gson.JsonObject;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** 在实际跨越边界时记录上一域名的离开与下一域名的进入，独立于标题样式和同名联合域名。 */
public final class ClassicAreaLog implements AutoCloseable {
    private final Map<UUID, Visit> visits = new HashMap<>();
    private final AsyncLogManager writer;

    public ClassicAreaLog(Path base, boolean server) {
        String role = server ? "server" : "client";
        writer = new AsyncLogManager(base.resolve(role + "_log"), role, server ? 7 : 3);
    }

    public void sample(ClassicAreas areas, UUID player, String playerName, String dimension, double x, double y, double z) {
        String name = areas.areaNameAt(dimension,x,y,z);
        if (!changed(player,dimension,name)) return;
        transition(player,playerName,dimension,areas.dimensionName(dimension),name == null ? null : areas.area(dimension,name));
    }

    private boolean changed(UUID player,String dimension,String name) {
        Visit old = visits.get(player);
        if (name == null) return old != null;
        return old == null || !old.name.equals(name) || !old.dimension.equals(dimension);
    }

    void transition(UUID player, String playerName, String dimension, String dimensionName, JsonObject area) {
        String name = area == null ? null : ClassicArea.string(area,"name");
        if (!changed(player,dimension,name)) return;
        leave(player);
        if (name != null) {
            Visit visit = new Visit(playerName,dimension,dimensionName,area);
            visits.put(player,visit);
            writer.log(visit.message("enter"));
        }
    }

    public void leave(UUID player) {
        Visit old = visits.remove(player);
        if (old != null) writer.log(old.message("leave"));
    }

    @Override public void close() {
        for (Visit visit : visits.values()) writer.log(visit.message("leave"));
        visits.clear();
        writer.shutdown();
    }

    private static final class Visit {
        final String player,dimension,dimensionName,name,surface;
        final int level;
        Visit(String player,String dimension,String dimensionName,JsonObject area) {
            this.player = player;
            this.dimension = dimension;
            this.dimensionName = dimensionName == null ? dimension : dimensionName;
            this.name = ClassicArea.string(area,"name");
            this.surface = ClassicArea.string(area,"surfacename");
            this.level = area.get("level").getAsInt();
        }
        String message(String action) {
            String levelText = level >= 1 && level <= 3 ? ClassicLanguage.server("server.log.level." + level)
                    : ClassicLanguage.server("server.log.level.other",level);
            String key = "server.log." + action;
            return surface == null ? ClassicLanguage.server(key,dimensionName,player,levelText,name)
                    : ClassicLanguage.server(key + ".surface",dimensionName,player,levelText,surface,name);
        }
    }
}
