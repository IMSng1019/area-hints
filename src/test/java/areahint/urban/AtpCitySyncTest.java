package areahint.urban;

import areahint.api.internal.ApiRuntime;
import areahint.api.internal.Host;
import areahint.api.internal.Position;
import areahint.api.v1.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

class AtpCitySyncTest {
    private static final String WORLD = "minecraft:overworld";
    private static final String NETHER = "minecraft:the_nether";
    private static final String ID = "61f5e4e9-f4f6-4f14-b5fe-976ca30816bb";
    private static final String CITY = "areas-hint:urban/minecraft/overworld/" + ID;
    private static final String URBAN = """
            {"id":"%s","name":"新城","level":1,"type":"urban","altitude":{"min":70,"max":90},
             "vertices":[{"x":-2.5,"z":1},{"x":6,"z":1},{"x":6,"z":8},{"x":-2.5,"z":1}]}
            """.formatted(ID);
    private final ApiRuntime areas = ApiRuntime.SERVER;
    private final Graph graph = new Graph();
    private Subscription subscription;

    @BeforeEach void setup() {
        areas.start(DataSource.SERVER, new Host() {
            public Position position(UUID player) { return null; }
            public Iterable<UUID> online() { return List.of(); }
            public void saved(String dimension, boolean sync) { fail("联动不应修改域名"); }
            public EditResult edit(UUID actor, AreaEdit edit) { return fail("联动不应提交审批"); }
        });
    }

    @AfterEach void stop() {
        if (subscription != null) subscription.close();
        areas.stop();
    }

    private void publish(String dimension, String... rows) {
        areas.publish(dimension, dimension, "[" + String.join(",", rows) + "]", null, false);
        assertTrue(areas.snapshot(dimension).value().isPresent());
    }

    @Test void importsOnlyUrbanPolygonsAndKeepsTheSameUuidSeparateAcrossDimensions() {
        publish(WORLD, URBAN, URBAN.replace(ID, UUID.randomUUID().toString()).replace("urban", "rural"),
                URBAN.replace(ID, UUID.randomUUID().toString()).replace("\"type\":\"urban\",", ""));
        publish(NETHER, URBAN);
        subscription = AtpCitySync.connect(areas, graph);

        assertEquals(Set.of(CITY, "areas-hint:urban/minecraft/the_nether/" + ID), graph.cities.keySet());
        assertEquals(List.of(new Point(WORLD, -2.5, 0, 1), new Point(WORLD, 6, 0, 1),
                new Point(WORLD, 6, 0, 8)), graph.cities.get(CITY));
        publish(NETHER);
        assertEquals(Set.of(CITY), graph.cities.keySet());
    }

    @Test void followsOfficialWritesAndOnlyUpdatesChangedGeometry() {
        String rural = URBAN.replace("urban", "rural");
        publish(WORLD, rural);
        subscription = AtpCitySync.connect(areas, graph);
        areas.reloaded();
        assertTrue(graph.cities.isEmpty());
        areas.approved(false, () -> publish(WORLD, URBAN));
        assertEquals(1, graph.writes);
        publish(WORLD, URBAN.replace("新城", "旧都"));
        areas.reloaded();
        assertEquals(1, graph.writes);
        publish(WORLD, URBAN.replace("\"z\":8", "\"z\":12"));
        assertEquals(12, graph.cities.get(CITY).get(2).z());
        assertEquals(2, graph.writes);
        publish(WORLD, rural);
        assertTrue(graph.cities.isEmpty());
    }

    @Test void removesOnlyOwnedStaleCitiesAfterSuccessfulLoadAndStopsListeningOnWorldExit() {
        var triangle = List.of(new Point(WORLD, 0, 0, 0), new Point(WORLD, 1, 0, 0), new Point(WORLD, 1, 0, 1));
        graph.cities.put(CITY, triangle);
        graph.cities.put("example:city", triangle);
        graph.cities.put("areas-hint:urban/minecraft/overworld/manual", triangle);
        areas.failed(WORLD, new IOException("暂时不可读取"));
        subscription = AtpCitySync.connect(areas, graph);
        areas.reloaded();
        assertEquals(3, graph.cities.size());
        publish(WORLD);
        assertEquals(Set.of("example:city", "areas-hint:urban/minecraft/overworld/manual"), graph.cities.keySet());
        subscription.close();
        publish(WORLD, URBAN);
        areas.reloaded();
        assertFalse(graph.cities.containsKey(CITY));
    }

    @Test void reloadRepairsMissingCitiesEvenWhenTheAreaFileHasNotChanged() {
        subscription = AtpCitySync.connect(areas, graph);
        publish(WORLD, URBAN);
        graph.cities.clear();
        areas.reloaded();
        assertTrue(graph.cities.containsKey(CITY));
    }

    private record Point(String dimension, double x, double y, double z) {}

    private static final class Graph implements AtpCitySync.Registry<Point> {
        final Map<String, List<Point>> cities = new HashMap<>();
        int writes;

        public Map<String, List<Point>> cities(String dimension) {
            Map<String, List<Point>> result = new HashMap<>();
            cities.forEach((id, points) -> {
                if (dimension.equals(points.get(0).dimension())) result.put(id, points);
            });
            return result;
        }

        public Point point(String dimension, double x, double y, double z) { return new Point(dimension, x, y, z); }
        public void register(String dimension, Map<String, List<Point>> updates) {
            cities.putAll(updates);
            writes++;
        }
        public void unregister(String id) { cities.remove(id); }
    }
}
