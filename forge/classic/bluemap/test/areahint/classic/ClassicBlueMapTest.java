package areahint.classic;

import de.bluecolored.bluemap.api.BlueMapAPI;
import de.bluecolored.bluemap.api.BlueMapMap;
import de.bluecolored.bluemap.api.BlueMapWorld;
import de.bluecolored.bluemap.api.RenderManager;
import de.bluecolored.bluemap.api.WebApp;
import de.bluecolored.bluemap.api.markers.ExtrudeMarker;
import de.bluecolored.bluemap.api.markers.MarkerSet;
import de.bluecolored.bluemap.api.plugin.Plugin;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;

/** 用目标版真实的 BlueMap 标记类验证地图生命周期；存档和服务端数据使用临时目录。 */
public final class ClassicBlueMapTest extends BlueMapAPI {
    private final Path folder;
    private final Map<String, MarkerSet> sets = new HashMap<>();

    private ClassicBlueMapTest(Path folder) { this.folder = folder; }

    public Collection<BlueMapWorld> getWorlds() {
        return Collections.singletonList(new BlueMapWorld() {
            public String getId() { return "map-world"; }
            public Path getSaveFolder() { return folder; }
            public Collection<BlueMapMap> getMaps() { return ClassicBlueMapTest.this.getMaps(); }
        });
    }

    public Collection<BlueMapMap> getMaps() {
        // 与上游一致，每次枚举返回新的视图，内部标记集合保持不变。
        BlueMapMap map = (BlueMapMap) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{BlueMapMap.class},
                (proxy, method, args) -> {
                    if (method.getName().equals("getMarkerSets")) return sets;
                    throw new AssertionError(method);
                });
        return Collections.singletonList(map);
    }

    public RenderManager getRenderManager() { return null; }
    public WebApp getWebApp() { return null; }
    public Plugin getPlugin() { return null; }
    public Optional<BlueMapWorld> getWorld(Object world) { return Optional.empty(); }
    public Optional<BlueMapMap> getMap(String id) { return Optional.empty(); }
    public String getBlueMapVersion() { return "test"; }

    public static void main(String[] args) throws Exception {
        Path temp = Files.createTempDirectory("areahint-bluemap");
        ClassicBlueMapTest api = new ClassicBlueMapTest(temp.resolve("world"));
        String set = "areas-hint-domains";
        try {
            ClassicAreas areas = ClassicAreas.open(temp.resolve("config").toFile(), "Map");
            ClassicIntegrations.start(areas, api.folder.toFile());
            ClassicIntegrations.tick();
            registerInstance(api);
            areas.add("minecraft:overworld", "{\"name\":\"town\",\"surfacename\":\"<x>\",\"color\":\"#123456\",\"level\":1,"
                    + "\"vertices\":[{\"x\":1,\"z\":1},{\"x\":8,\"z\":1},{\"x\":1,\"z\":8},{\"x\":1,\"z\":1}],"
                    + "\"altitude\":{\"min\":10,\"max\":30}}");
            ClassicIntegrations.tick();
            MarkerSet initial = api.sets.get(set);
            ExtrudeMarker marker = (ExtrudeMarker) initial.getMarkers().get("town");
            if (marker.getShape().getPointCount() != 3 || marker.getShapeMinY() != 10 || marker.getShapeMaxY() != 30
                    || marker.getFillColor().getGreen() != 0x34 || !"&lt;x&gt;".equals(marker.getLabel())) throw new AssertionError();
            Files.write(temp.resolve("areas-hint/localhost_Map/overworld.json"), "[]".getBytes(StandardCharsets.UTF_8));
            areas.reload();
            ClassicIntegrations.tick();
            if (!api.sets.get(set).getMarkers().isEmpty()) throw new AssertionError("deleted marker");
            ClassicIntegrations.stop();
            if (api.sets.containsKey(set)) throw new AssertionError("stale marker set");
            if (!"minecraft:the_nether".equals(ClassicBlueMap.dimension(api.folder, api.folder.resolve("DIM-1")))
                    || ClassicBlueMap.dimension(api.folder, temp.resolve("other")) != null) throw new AssertionError("world");
        } finally {
            ClassicIntegrations.stop();
            unregisterInstance(api);
            try (Stream<Path> files = Files.walk(temp)) {
                for (Path path : files.sorted(Comparator.reverseOrder()).toArray(Path[]::new)) Files.delete(path);
            }
        }
    }
}
