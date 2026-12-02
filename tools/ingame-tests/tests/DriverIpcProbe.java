import areahint.testdriver.Reflect;
import areahint.testdriver.TestDriver;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.concurrent.CountDownLatch;

/** 在独立 JVM 内检验编码、回执和去重，无需开启游戏窗口。 */
public final class DriverIpcProbe {
    public static final class Connection {
        int calls;
        public void sendCommand(String text) {
            if (!"areahint reload".equals(text)) throw new AssertionError(text);
            calls++;
        }
    }
    public static final class Player {
        public final Connection networkHandler = new Connection();
    }
    public static final class Key {
        public int getCode() { return 87; }
    }
    public static final class Binding {
        public final Key boundKey = new Key();
        public boolean down;
        public void setPressed(boolean value) { down = value; }
        public static void click(Key key) {}
    }
    public static final class Options {
        public Binding forwardKey = new Binding();
    }
    public static final class Game {
        public final Player player = new Player();
        public final Options options = new Options();
        public Object currentScreen;
        public void setScreen(Object value) { currentScreen = value; }
    }
    public static final class LegacyWorld {
        boolean disconnected;
        public void func_72882_A() { disconnected = true; }
    }
    public static final class LegacyGame {
        public LegacyWorld theWorld = new LegacyWorld();
        boolean mainMenu;
        boolean stopped;
        public void func_71403_a(LegacyWorld next) { theWorld = next; }
        public void func_147108_a(Object screen) { mainMenu = theWorld == null && screen == null; }
        public void func_71400_g() { stopped = true; }
    }

    public static void main(String[] args) throws Exception {
        Path directory = Paths.get(args[0]);
        System.setProperty("areahint.test.dir", directory.toString());
        Game game = new Game();
        exchange(directory, game, "{\"id\":1,\"op\":\"command\",\"text\":\"/areahint reload\"}", 1, true);
        exchange(directory, game, "{\"id\":1,\"op\":\"command\",\"text\":\"/areahint reload\"}", 1, true);
        exchange(directory, game, "{\"id\":2,\"op\":\"unknown\"}", 2, false);
        exchange(directory, game, "{\"id\":3,\"op\":\"command\",\"text\":\"areahint reload\"}", 3, true);
        if (game.player.networkHandler.calls != 2) throw new AssertionError("请求被重放或丢失");
        exchange(directory, game, "{\"id\":4,\"op\":\"key\",\"name\":\"forward\",\"down\":true}", 4, true);
        Binding original = game.options.forwardKey;
        if (!original.down) throw new AssertionError("没有按住前进键");
        game.options.forwardKey = new Binding();
        game.currentScreen = new Object();
        exchange(directory, game, "{\"id\":5,\"op\":\"recover\"}", 5, true);
        if (original.down || game.currentScreen != null) throw new AssertionError("重新绑定后原键或界面未恢复");
        legacyShutdown(directory);
        System.out.println("DriverIpcProbe passed on Java " + System.getProperty("java.version"));
    }

    private static void legacyShutdown(Path directory) throws Exception {
        LegacyGame game = new LegacyGame();
        LegacyWorld world = game.theWorld;
        CountDownLatch saved = new CountDownLatch(1);
        Thread server = new Thread(() -> {
            try {
                saved.await();
            } catch (InterruptedException error) {
                Thread.currentThread().interrupt();
            }
        });
        Reflect.set(TestDriver.class, true, "legacyFml");
        Reflect.set(Reflect.type("areahint.testdriver.GameServer"), server, "classicThread");
        server.start();
        try {
            exchange(directory, game, "{\"id\":6,\"op\":\"shutdown\"}", 6, true);
            if (!world.disconnected || game.theWorld != null || !game.mainMenu) throw new AssertionError("旧版卸载世界后须立即回到主菜单");
            if (game.stopped) throw new AssertionError("服务端收尾前关闭了窗口");
        } finally {
            saved.countDown();
            server.join();
        }
        Reflect.call(TestDriver.class, new String[]{"tick"}, game);
        if (!game.stopped) throw new AssertionError("服务端结束后未关闭客户端");
    }

    private static void exchange(Path directory, Object game, String request, int id, boolean ok) throws Exception {
        Files.write(directory.resolve("request.json"), request.getBytes(StandardCharsets.UTF_8));
        for (int i = 0; i < 3; i++) Reflect.call(TestDriver.class, new String[]{"tick"}, game);
        String raw = new String(Files.readAllBytes(directory.resolve("response.json")), StandardCharsets.UTF_8);
        JsonObject reply = new JsonParser().parse(raw).getAsJsonObject();
        if (id != reply.get("id").getAsInt() || ok != reply.get("ok").getAsBoolean()) throw new AssertionError(raw);
        if (!ok && reply.get("error").getAsString().isEmpty()) throw new AssertionError("缺少失败原因");
    }
}
