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
    public static final class LegacyFabricConnection {
        public Object method_2874(String name) { return null; }
    }
    public static final class LegacyFabricPlayer {
        public final LegacyFabricConnection field_3944 = new LegacyFabricConnection();
        final java.util.List<String> sent = new java.util.ArrayList<>();
        public void method_3142(String text) { sent.add(text); }
    }
    public static final class LegacyFabricGame {
        public final LegacyFabricPlayer field_1724 = new LegacyFabricPlayer();
        public Object field_1687;
        public Object field_1755;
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

    public static final class UiWindow {
        public int getScreenWidth() { return 960; }
        public int getScreenHeight() { return 540; }
        public int getFramebufferWidth() { return 960; }
        public int getFramebufferHeight() { return 540; }
        public int getGuiScaledWidth() { return 480; }
        public int getGuiScaledHeight() { return 270; }
        public double getGuiScale() { return 2; }
    }

    public static final class UiButton {
        public int x = 8, y = 12, width = 50, height = 20;
        public boolean active = true, visible = true;
        public String getMessage() { return "Open"; }
        public boolean isMouseOver(double px, double py) {
            return px >= x && px < x + width && py >= y && py < y + height;
        }
    }

    public static final class UiScreen {
        public int width = 480, height = 270;
        public final UiButton first = new UiButton(), covered = new UiButton();
        int presses, releases;
        public String getTitle() { return "Test"; }
        public java.util.List<UiButton> children() { return java.util.Arrays.asList(first, covered); }
        public java.util.Optional<UiButton> getChildAt(double x, double y) {
            return first.isMouseOver(x, y) ? java.util.Optional.of(first) : java.util.Optional.empty();
        }
        public boolean mouseClicked(double x, double y, int button) {
            if (!first.isMouseOver(x, y) || button != 0 || !first.active) throw new AssertionError("错误的控件命中");
            presses++; return true;
        }
        public boolean mouseReleased(double x, double y, int button) { releases++; return true; }
    }

    public static final class UiGame {
        public UiScreen currentScreen = new UiScreen();
        public final UiWindow window = new UiWindow();
        public UiWindow getWindow() { return window; }
    }

    private static void verifyUiHitTesting() throws Exception {
        UiGame game = new UiGame();
        Class<?> ui = Reflect.type("areahint.testdriver.GuiActions");
        JsonObject req = new JsonObject();
        req.addProperty("action", "snapshot");
        JsonObject state = (JsonObject) Reflect.call(ui, new String[]{"inspect"}, game, req);
        if (state.get("width").getAsInt()!=480 || state.get("framebufferWidth").getAsInt()!=960) {
            throw new AssertionError("界面坐标和帧缓冲像素的比例错误");
        }
        JsonObject front = state.getAsJsonArray("widgets").get(0).getAsJsonObject();
        JsonObject covered = state.getAsJsonArray("widgets").get(1).getAsJsonObject();
        if (!front.get("hit").getAsBoolean() || covered.get("hit").getAsBoolean()) {
            throw new AssertionError("被遮挡的按钮也被标成可点击");
        }
        req.addProperty("action", "click");
        req.addProperty("id", 42);
        req.addProperty("widgetId", front.get("id").getAsString());
        Reflect.call(ui, new String[]{"inspect"}, game, req);
        if (game.currentScreen.presses != 1 || game.currentScreen.releases != 1) {
            throw new AssertionError("点击未使用屏幕的正常分派入口");
        }
        verifyButtonInk(ui, game, front);
    }

    private static void verifyButtonInk(Class<?> ui, UiGame game, JsonObject widget) throws Exception {
        Path evidence = Paths.get(System.getProperty("areahint.test.dir")).resolve("evidence");
        Files.createDirectories(evidence);
        JsonObject req = new JsonObject();
        req.addProperty("action", "buttonInk");
        req.addProperty("guiWidth", 480);
        req.addProperty("guiHeight", 270);
        widget.addProperty("textWidth", 20);
        com.google.gson.JsonArray widgets = new com.google.gson.JsonArray();
        widgets.add(widget);
        req.add("widgets", widgets);
        java.awt.image.BufferedImage image = new java.awt.image.BufferedImage(480,270,java.awt.image.BufferedImage.TYPE_INT_RGB);
        java.awt.Graphics2D canvas = image.createGraphics();
        canvas.setColor(java.awt.Color.darkGray);
        canvas.fillRect(8,12,50,20);
        canvas.setColor(java.awt.Color.white);
        canvas.drawRect(8,12,49,19);
        javax.imageio.ImageIO.write(image, "png", evidence.resolve("button-no-label.png").toFile());
        req.addProperty("frame", "button-no-label");
        JsonObject result = (JsonObject) Reflect.call(ui,new String[]{"inspect"},game,req);
        if (result.getAsJsonArray("buttons").get(0).getAsJsonObject().get("inkPixels").getAsInt() != 0)
            throw new AssertionError("空白按钮边框被误认作标签");
        for (int x=25; x<43; x+=4) canvas.fillRect(x,18,1,7);
        canvas.dispose();
        javax.imageio.ImageIO.write(image, "png", evidence.resolve("button-with-label.png").toFile());
        req.addProperty("frame", "button-with-label");
        result = (JsonObject) Reflect.call(ui,new String[]{"inspect"},game,req);
        JsonObject ink = result.getAsJsonArray("buttons").get(0).getAsJsonObject();
        if (ink.get("inkPixels").getAsInt()<20 || ink.get("maxRuns").getAsInt()<3)
            throw new AssertionError("没有检测到位于按钮中央的笔画");
        // 用现有按钮截图验证图像取样坐标与通道顺序，禁止越界读取。
        Class<?> probe = Reflect.type("areahint.testdriver.PlayerTextProbe");
        req.addProperty("action", "text-argb");
        req.addProperty("x", 24);
        req.addProperty("y", 18);
        req.addProperty("width", 2);
        req.addProperty("height", 1);
        String pixels = (String) Reflect.call(probe, new String[]{"inspect"}, game, req);
        byte[] expected = {(byte)255, 64, 64, 64, (byte)255, (byte)255, (byte)255, (byte)255};
        if (!java.util.Arrays.equals(expected, java.util.Base64.getDecoder().decode(pixels)))
            throw new AssertionError("截图采样坐标或颜色通道错误");
        req.addProperty("x", 479);
        try {
            Reflect.call(probe, new String[]{"inspect"}, game, req);
            throw new AssertionError("越界采样被接受");
        } catch (IllegalArgumentException expectedError) {
            // 超过右边界一个像素也不能静默裁剪。
        }
        // 逐色取整有少许偏差，色域外的装饰不能改变实际字形的包围框。
        image.setRGB(411, 174, 0x54fbfb);
        image.setRGB(415, 193, 0x55ffff);
        image.setRGB(70, 1, 0x67e5c4);
        javax.imageio.ImageIO.write(image, "png", evidence.resolve("gallery.png").toFile());
        req.addProperty("frame", "gallery");
        req.addProperty("action", "text-gallery");
        JsonObject masks = (JsonObject)Reflect.call(probe, new String[]{"inspect"}, game, req);
        if (masks.has("subtitle") || !"[411,174,416,194]".equals(masks.getAsJsonObject("title").get("bounds").toString()))
            throw new AssertionError("没有按实测坐标分离域名笔画 " + masks);
    }

    private static void verifyFrameIntervals() throws Exception {
        Class<?> probe = Reflect.type("areahint.testdriver.TitleFrameProbe");
        Object hud = new Object(), preview = new Object();
        JsonObject usage = (JsonObject)Reflect.call(probe, new String[]{"atlas"}, (Object)new Object[]{hud, null, preview, null});
        if (usage.get("hud").getAsInt() != 1 || usage.get("preview").getAsInt() != 1)
            throw new AssertionError("图集两组槽位统计错误 " + usage);
        try {
            Reflect.call(probe, new String[]{"atlas"}, (Object)new Object[]{null, hud, hud, null});
            throw new AssertionError("预览与 HUD 混用了同一纹理");
        } catch (IllegalStateException expected) {
            // 不同下标也不能混用同一纹理。
        }
        Reflect.call(probe, new String[]{"sample"}, true);
        for (long time : new long[]{1000, 2010, 6000}) Reflect.call(probe, new String[]{"frame"}, time);
        JsonObject sample = (JsonObject)Reflect.call(probe, new String[]{"sample"}, false);
        if (!"[1010,3990]".equals(sample.get("intervalsNs").toString()) || sample.get("usedBytes").getAsLong() <= 0)
            throw new AssertionError("相邻帧没有按单调时钟差值采样 " + sample);
        Reflect.call(probe, new String[]{"frame"}, 10000L);
        Reflect.call(probe, new String[]{"sample"}, true);
        Reflect.call(probe, new String[]{"frame"}, 12000L);
        sample = (JsonObject)Reflect.call(probe, new String[]{"sample"}, false);
        if (sample.getAsJsonArray("intervalsNs").size() != 0)
            throw new AssertionError("新采样包含了上一个场景或截图时间");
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
        verifyUiHitTesting();
        verifyFrameIntervals();
        legacyShutdown(directory);
        LegacyFabricGame legacyFabric = new LegacyFabricGame();
        exchange(directory, legacyFabric, "{\"id\":8,\"op\":\"command\",\"text\":\"areahint sethigh\"}", 8, true);
        exchange(directory, legacyFabric, "{\"id\":9,\"op\":\"chat\",\"text\":\"89\"}", 9, true);
        if (!legacyFabric.field_1724.sent.equals(java.util.Arrays.asList("/areahint sethigh", "89"))) {
            throw new AssertionError("旧 Fabric 的指令和聊天没有经过玩家的发送入口");
        }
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
