package areahint.testdriver;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;

/** 在游戏主线程处理当前隔离实例的请求，以单调递增的编号防止操作重复执行。 */
public final class TestDriver {
    private static final Gson GSON = new GsonBuilder().serializeNulls().create();
    private static final Path DIRECTORY = Paths.get(System.getProperty("areahint.test.dir", "ingame-test")).toAbsolutePath().normalize();
    private static String loader;
    private static boolean classic;
    private static boolean legacyFml;
    private static Thread finishingServer;
    private static long ticks;
    private static long lastId;
    private static JsonObject reply;
    private static CompletableFuture<?> pending;
    private static boolean stopWhenWritten;
    private static boolean attemptedWorld;
    private static String worldError;
    private static Map<String, String> mods;
    private static String lastIoError;
    private static String startupScreen;

    private TestDriver() {}

    public static Path directory() { return DIRECTORY; }
    static boolean isClassic() { return classic; }

    public static void initializeFabric() {
        loader = "fabric";
        try {
            String api = "net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents";
            Class<?> endTick = Reflect.type(api + "$EndTick");
            Object callback = Proxy.newProxyInstance(endTick.getClassLoader(), new Class<?>[]{endTick}, (object, method, args) -> {
                if (method.getDeclaringClass() == Object.class) {
                    switch (method.getName()) {
                        case "hashCode": return System.identityHashCode(object);
                        case "equals": return object == args[0];
                        default: return "AreaHintsTestEndTick";
                    }
                }
                tick(args[0]);
                return null;
            });
            Object event = Reflect.field(Reflect.type(api), "END_CLIENT_TICK");
            Reflect.type("net.fabricmc.fabric.api.event.Event").getMethod("register", Object.class).invoke(event, callback);
            if (Boolean.getBoolean("areahint.test.titleFrames")) TitleFrameProbe.install(loader);
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException("无法注册 Fabric 客户端测试 tick", error);
        }
    }

    public static void registerPort(String platform) {
        loader = platform;
        String pkg = "areahint." + platform + ".client.";
        try {
            Object event = Reflect.field(Reflect.type(pkg + "ClientTickEvents"), "END_CLIENT_TICK");
            Reflect.type(pkg + "Registration").getMethod("register", Object.class).invoke(event, (Consumer<Object>) TestDriver::tick);
            if (Boolean.getBoolean("areahint.test.titleFrames")) TitleFrameProbe.install(loader);
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException("无法注册 " + platform + " 客户端测试 tick", error);
        }
    }

    public static void registerClassic(Object listener, String fml, boolean oldBus) {
        loader = "forge";
        classic = true;
        legacyFml = oldBus;
        try {
            Object bus = oldBus
                    ? Reflect.get(Reflect.get(Reflect.type(fml + ".common.FMLCommonHandler"), "instance"), "bus")
                    : Reflect.field(Reflect.type("net.minecraftforge.common.MinecraftForge"), "EVENT_BUS");
            Reflect.call(bus, new String[]{"register"}, listener);
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException("无法注册经典 Forge 测试 tick", error);
        }
    }

    /** 1.7.10 的 FML 随后会再次刷新资源，先让原版第一次异步初始化完成，避免两个线程争用同一个 OpenAL 上下文。 */
    public static void awaitLegacySoundStartup() {
        for (Thread worker : Thread.getAllStackTraces().keySet()) {
            if (worker == Thread.currentThread() || !"Sound Library Loader".equals(worker.getName())) continue;
            try {
                worker.join(5000);
                System.out.println("[Areas Hint Test] First sound loader before Forge resource reload: " + worker.getState());
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                return;
            }
        }
    }

    public static void classicTick(Object event) {
        try {
            if ("START".equals(String.valueOf(Reflect.field(event, "phase")))) {
                GameKeys.pollClassic();
            } else {
                Object mc = Reflect.get(Reflect.type("net.minecraft.client.Minecraft"), "getInstance", "getMinecraft", "func_71410_x");
                tick(mc);
            }
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException("经典 Forge 客户端 tick 不可用", error);
        }
    }

    public static void classicServerTick(Object event) {
        try {
            if ("END".equals(String.valueOf(Reflect.field(event, "phase")))) GameServer.classicTick();
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException("经典 Forge 服务端 tick 不可用", error);
        }
    }

    private static Map<String, String> installedMods() throws ReflectiveOperationException {
        if (mods != null) return mods;
        Map<String, String> loaded = new TreeMap<>();
        Collection<?> list;
        if ("fabric".equals(loader)) {
            Object fabric = Reflect.get(Reflect.type("net.fabricmc.loader.api.FabricLoader"), "getInstance");
            list = (Collection<?>) Reflect.get(fabric, "getAllMods");
            for (Object mod : list) {
                Object meta = Reflect.get(mod, "getMetadata");
                Object version = Reflect.get(meta, "getVersion");
                loaded.put(String.valueOf(Reflect.get(meta, "getId")), String.valueOf(Reflect.get(version, "getFriendlyString")));
            }
        } else {
            try {
                list = (Collection<?>) Reflect.get(Reflect.forgeModList(), "getMods");
            } catch (ClassNotFoundException legacy) {
                Class<?> type = Reflect.type("net.minecraftforge.fml.common.Loader", "cpw.mods.fml.common.Loader");
                list = (Collection<?>) Reflect.get(Reflect.get(type, "instance"), "getActiveModList");
            }
            for (Object mod : list) {
                loaded.put(String.valueOf(Reflect.get(mod, "getModId")), String.valueOf(Reflect.get(mod, "getVersion")));
            }
            if (!loaded.containsKey("minecraft") && classic) {
                Class<?> data = Reflect.type("cpw.mods.fml.relauncher.FMLInjectionData", "net.minecraftforge.fml.relauncher.FMLInjectionData");
                loaded.put("minecraft", String.valueOf(((Object[]) Reflect.get(data, "data"))[4]));
            }
        }
        mods = loaded;
        return mods;
    }

    private static void openConfiguredWorld(Object mc) {
        if (ticks < 20) return;
        String name = System.getProperty("areahint.test.world");
        try {
            if (GameClient.world(mc) != null) {
                attemptedWorld = true;
                return;
            }
            Object screen = GameClient.screen(mc);
            String type = screen == null ? "" : screen.getClass().getName();
            if (!type.equals(startupScreen)) {
                System.out.println("[Areas Hint Test] startup screen " + type);
                startupScreen = type;
            }
            // 警告页对单人/专服所有 profile 都可能出现，须先于世界开启逻辑处理。
            boolean modernWarning = type.equals("net.minecraftforge.client.gui.LoadingErrorScreen");
            // 兼容 cpw.mods.fml（1.7.10）与 net.minecraftforge.fml 各代的加载警告页。
            boolean classicWarning = type.endsWith("LoadingErrorScreen") && !modernWarning;
            if (modernWarning || classicWarning) {
                Collection<?> errors = java.util.Collections.emptyList();
                Collection<?> warnings = java.util.Collections.emptyList();
                try { errors = (Collection<?>) Reflect.field(screen, "modLoadErrors"); } catch (ReflectiveOperationException ignored) {}
                try { warnings = (Collection<?>) Reflect.field(screen, "modLoadWarnings"); } catch (ReflectiveOperationException ignored) {}
                System.out.println("[Areas Hint Test] Forge loading warnings " + warnings);
                if (!errors.isEmpty()) throw new IllegalStateException("Forge 模组加载失败 " + errors);
                if (classicWarning) {
                    GuiActions.continueClassicForgeWarning(screen);
                    return;
                }
                // 该页面在只有警告时提供继续按钮，其原生动作就是返回主菜单。
                GameClient.close(mc);
                return;
            }
            // 世界风险/实验性设置确认页（ConfirmScreen）：点“我知道该怎么做”继续进入世界。
            if (type.endsWith("ConfirmScreen") || type.contains("ConfirmExperimental")) {
                GuiActions.confirmWorldRisk(screen);
                return;
            }
            // 专服 profile 无单人世界可开，自动连接由启动参数完成。
            if (name == null || attemptedWorld) return;
            if (!GameClient.titleScreen(mc)) return;
            attemptedWorld = true;
            System.out.println("[Areas Hint Test] opening world " + name);
            GameClient.openWorld(mc, name);
        } catch (Exception | LinkageError error) {
            attemptedWorld = true;
            worldError = error.toString();
            System.err.println("[Areas Hint Test] 自动进入测试世界失败 " + error);
        }
    }

    private static void tick(Object mc) {
        ticks++;
        openConfiguredWorld(mc);
        try {
            GameKeys.repeatHeld(mc);
            if (finishingServer != null) {
                if (finishingServer.isAlive()) return;
                finishingServer = null;
                GameClient.stop(mc);
                return;
            }
            if (pending != null) {
                if (!pending.isDone()) return;
                try {
                    success(pending.get());
                } catch (ExecutionException error) {
                    fail(error.getCause());
                } finally {
                    pending = null;
                }
            }
            if (reply != null) {
                Files.createDirectories(DIRECTORY);
                Path temp = DIRECTORY.resolve("response.part");
                Files.write(temp, GSON.toJson(reply).getBytes(StandardCharsets.UTF_8));
                // Windows 上读取端短暂持有 response.json 会令原子替换撞锁，退避重试直至落地。
                Path target = DIRECTORY.resolve("response.json");
                java.io.IOException lastMoveError = null;
                for (int attempt = 0; attempt < 200; attempt++) {
                    try {
                        try {
                            Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                        } catch (AtomicMoveNotSupportedException oldFs) {
                            Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
                        }
                        lastMoveError = null;
                        break;
                    } catch (java.nio.file.FileSystemException locked) {
                        lastMoveError = locked;
                        try { Thread.sleep(10); } catch (InterruptedException ie) { Thread.currentThread().interrupt(); break; }
                    }
                }
                if (lastMoveError != null) throw lastMoveError;
                reply = null;
                lastIoError = null;
                if (stopWhenWritten) {
                    stopWhenWritten = false;
                    if (legacyFml && GameClient.world(mc) != null) {
                        // 早期 FML 在服务端线程收尾时仍会使用 Display，先退出存档再关闭窗口。
                        Thread server = GameServer.classicThread;
                        GameClient.disconnectLegacy(mc);
                        if (server != null && server.isAlive()) {
                            finishingServer = server;
                            return;
                        }
                    }
                    GameClient.stop(mc);
                    return;
                }
            }
            Path file = DIRECTORY.resolve("request.json");
            if (!Files.isRegularFile(file)) return;
            JsonObject request = new JsonParser().parse(new String(Files.readAllBytes(file), StandardCharsets.UTF_8)).getAsJsonObject();
            long id = request.get("id").getAsLong();
            if (id <= lastId) return;
            lastId = id;
            try {
                Object value = execute(mc, request);
                if (value instanceof CompletableFuture) pending = (CompletableFuture<?>) value;
                else success(value);
            } catch (Exception | LinkageError error) {
                fail(error);
            }
        } catch (Exception | LinkageError error) {
            String detail = error.toString();
            if (!detail.equals(lastIoError)) {
                System.err.println("[Areas Hint Test] 请求/回执读写失败 " + detail);
                lastIoError = detail;
            }
        }
    }

    private static void success(Object value) {
        reply = new JsonObject();
        reply.addProperty("id", lastId);
        reply.addProperty("ok", true);
        reply.add("value", GSON.toJsonTree(value));
    }

    private static void fail(Throwable error) {
        while (error instanceof java.lang.reflect.InvocationTargetException && error.getCause() != null) {
            error = error.getCause();
        }
        reply = new JsonObject();
        reply.addProperty("id", lastId);
        reply.addProperty("ok", false);
        reply.addProperty("error", error.toString());
        System.err.println("[Areas Hint Test] 请求 " + lastId + " 失败 " + error);
    }

    private static Object addon(String file, String method, Object mc, JsonObject request) throws ReflectiveOperationException {
        return Reflect.call(Reflect.type("areahint.testdriver." + file), new String[]{method}, mc, request);
    }

    private static Object execute(Object mc, JsonObject req) throws Exception {
        String op = req.get("op").getAsString();
        switch (op) {
            case "ready":
                Map<String, Object> ready = new LinkedHashMap<>();
                ready.put("protocol", 1);
                ready.put("loader", loader);
                ready.put("mods", installedMods());
                ready.put("mc", installedMods().get("minecraft"));
                ready.put("player", GameClient.playerName(GameClient.player(mc)));
                ready.put("world", GameClient.playable(mc));
                Object current = GameClient.screen(mc);
                ready.put("screen", current == null ? null : current.getClass().getName());
                ready.put("connection", GameClient.connection(mc) != null);
                ready.put("level", GameClient.world(mc) != null);
                ready.put("ticks", ticks);
                if (worldError != null) ready.put("worldError", worldError);
                return ready;
            case "mods": return installedMods();
            case "state": return GameClient.state(mc, ticks);
            case "commands": return GameServer.commands(mc);
            case "command":
            case "chat":
                GameClient.send(mc, req.get("text").getAsString(), op.equals("command"));
                return true;
            case "server-command":
            case "server_command": {
                Object server = GameClient.server(mc);
                return GameServer.submit(server, () -> GameServer.command(server, req.get("text").getAsString()));
            }
            case "role": {
                Object server = GameClient.server(mc);
                String name = GameClient.playerName(GameClient.player(mc));
                return GameServer.submit(server, () -> GameServer.role(server, name, req.get("operator").getAsBoolean()));
            }
            case "key":
                return GameKeys.apply(mc, req.get("name").getAsString(), req.get("down").getAsBoolean(),
                        req.has("repeat") && req.get("repeat").getAsBoolean());
            case "look":
                GameClient.look(GameClient.player(mc), req.get("yaw").getAsFloat(), req.get("pitch").getAsFloat());
                return true;
            case "screen":
                Object screen = GameClient.screen(mc);
                return screen == null ? null : screen.getClass().getName();
            case "close":
                GameClient.close(mc);
                return true;
            case "recover":
                try {
                    GameKeys.releaseAll();
                } finally {
                    GameClient.close(mc);
                }
                return true;
            case "screenshot": return addon("IntegrationChecks", "screenshot", mc, req);
            case "title-frames": return TitleFrameProbe.sample(req.get("start").getAsBoolean());
            case "title-sequence": return TitleFrameProbe.sequence();
            case "title-atlas": return TitleFrameProbe.atlas((Object[]) Reflect.field(
                    Reflect.type("areahint.render.TitleFontTexture"), "SLOTS"));
            case "integration": return addon("IntegrationChecks", "inspect", mc, req);
            case "ui": return addon("GuiActions", "inspect", mc, req);
            case "approval-view": return addon("ApprovalGuiProbe", "inspect", mc, req);
            case "area-gui": return addon("AreaGui", "inspect", mc, req);
            case "book-view": return addon("BookPageProbe", "inspect", mc, req);
            case "hud":
                String probe = req.get("action").getAsString().startsWith("text-") ? "PlayerTextProbe" : "HudVisual";
                return addon(probe, "inspect", mc, req);
            case "capture-key": return addon("CaptureKey", "press", mc, req);
            case "book-input": return addon("CaptureKey", "book", mc, req);
            case "approval-action": return addon("CaptureKey", "approval", mc, req);
            case "editor-action": return addon("EditorActions", "run", mc, req);
            case "shutdown":
                stopWhenWritten = true;
                return true;
            default: throw new IllegalArgumentException("未实现测试动作 " + op);
        }
    }
}
