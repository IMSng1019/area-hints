package areahint.classic;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Objects;
import java.util.stream.Stream;

/** 用真实世界文件验证五个 Forge 版本共用的检测和写入逻辑。 */
public final class ClassicAreasTest {
    private static final String WORLD = "minecraft:overworld";
    private static final String SQUARE = "\"vertices\":[{\"x\":-10,\"z\":-10},{\"x\":10,\"z\":-10},"
            + "{\"x\":10,\"z\":10},{\"x\":-10,\"z\":10}]";

    public static void main(String[] args) throws IOException {
        Path game = Files.createTempDirectory("areas-hint-classic");
        try {
            if (Arrays.equals(args,new String[]{"--menus"})) { ClassicMenuTest.verify(game); return; }
            verify(game);
            ClassicCommandsTest.verify(game);
            ClassicServerParityTest.verify(game);
            ClassicMenuTest.verify(game);
        } finally {
            try (Stream<Path> paths = Files.walk(game)) {
                for (Path path : paths.sorted(Comparator.reverseOrder()).toArray(Path[]::new)) Files.delete(path);
            }
        }
    }

    private static void verify(Path game) throws IOException {
        ClassicAreas areas = ClassicAreas.open(game.resolve("config").toFile(), "领域/测试");
        ClassicPersonalTest.run(game);
        Path file = game.resolve("areas-hint/localhost_领域_测试/overworld.json");
        equal("[]", new String(Files.readAllBytes(file), StandardCharsets.UTF_8).trim());
        equal("蛮荒大陆", areas.title(WORLD, 1, 2, 3));
        equal("minecraft:the_nether", ClassicAreas.dimension(-1));
        equal("minecraft:the_end", ClassicAreas.dimension(1));

        String town = "{\"name\":\"城\",\"level\":1,\"surfacename\":\"镇\",\"extension\":42," + SQUARE + "}";
        String gate = "{\"name\":\"门\",\"level\":2,\"base-name\":\"城\",\"altitude\":{\"min\":5,\"max\":8}," + SQUARE + "}";
        areas.add(WORLD, town);
        areas.add(WORLD, gate);
        equal("镇·门", areas.title(WORLD, 0, 5, 0));
        equal("镇·门", areas.title(WORLD, 0, 8, 0));
        equal("镇", areas.title(WORLD, 0, 9, 0));
        equal("蛮荒大陆", areas.title(WORLD, 10, 6, 0));
        equal(Arrays.asList("镇", "门"), areas.names(WORLD));
        equal(true, new String(Files.readAllBytes(file), StandardCharsets.UTF_8).contains("\"extension\""));
        byte[] saved = Files.readAllBytes(file);
        expectFailure(() -> areas.add(WORLD, town));
        expectFailure(() -> areas.add(WORLD, gate.replace("城", "不存在").replace("门", "桥")));
        expectFailure(() -> areas.add("custom:dimension", town));
        equal(true, Arrays.equals(saved, Files.readAllBytes(file)));
        Files.write(file, "[".getBytes(StandardCharsets.UTF_8));
        expectFailure(areas::reload);
        equal("镇·门", areas.title(WORLD, 0, 5, 0));
        Files.write(file, saved);
        areas.reload();
        equal("镇·门", areas.title(WORLD, 0, 5, 0));

        // 重叠一级域名取顶点中心最近者，等距时按原文件顺序取首个。
        String plaza = "{\"name\":\"广场\",\"level\":1,\"color\":\"#ff5555\",\"subtitle\":\"入口\","
                + "\"vertices\":[{\"x\":0,\"z\":0},{\"x\":4,\"z\":0},{\"x\":0,\"z\":4}]}";
        areas.add(WORLD, plaza);
        areas.add(WORLD, plaza.replace("广场", "后建广场"));
        ClassicAreas.Hint hint = areas.hint(WORLD, 1.5, 12, 1.5);
        equal("§c广场§r", hint.title);
        equal("入口", hint.subtitle);
        equal("镇", areas.title(WORLD, 3, 12, 3));
        equal(null, areas.hint("mod:moon", 0, 0, 0).title);
        equal("恶堕之域", areas.title(ClassicAreas.dimension(-1), 0, 0, 0));
        equal("蛮荒大陆", ClassicAreas.open(game.resolve("config").toFile(), "另一个世界").title(WORLD, 0, 5, 0));
        ClassicEditorTest.verify(areas, WORLD);
    }

    private interface Operation { void run() throws IOException; }

    private static void expectFailure(Operation operation) throws IOException {
        try {
            operation.run();
        } catch (IOException expected) {
            return;
        }
        throw new AssertionError("应当拒绝无效数据");
    }

    private static void equal(Object expected, Object actual) {
        if (!Objects.equals(expected, actual)) throw new AssertionError(expected + " != " + actual);
    }
}
