package areahint.testdriver;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import java.lang.reflect.Array;
import java.lang.reflect.Method;
import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.function.BiFunction;
import java.util.function.Function;

/** 只在测试客户端装载，通过真实地图、权限提供者和渲染目标读取联动结果。 */
public final class IntegrationChecks {
    private IntegrationChecks() {}

    public static Object screenshot(Object minecraft, JsonObject request) throws Exception {
        if (request.has("mapView")) {
            Object screen = GameClient.screen(minecraft);
            String type = screen == null ? "" : screen.getClass().getSimpleName();
            if ("minimap".equals(request.get("mapView").getAsString())) {
                if (java.util.Arrays.asList("GameMenuScreen", "PauseScreen", "IngameMenuScreen", "GuiIngameMenu", "class_433").contains(type)) {
                    // 同一游戏 tick 检查实际界面；暂停菜单遮住 HUD 时通知测试端重新采集整组。
                    GameClient.close(minecraft);
                    return null;
                }
                if (screen != null) throw new IllegalStateException("Expected minimap HUD, found " + screen.getClass().getName());
            } else if (screen == null || !"xaero.map.gui.GuiMap".equals(screen.getClass().getName())) {
                throw new IllegalStateException("Expected Xaero world map, found " + type);
            }
        }
        return FrameCapture.capture(minecraft, request);
    }

    public static Object inspect(Object minecraft, JsonObject request) throws Exception {
        String check = request.get("check").getAsString();
        switch (check) {
            case "overlay": return overlay(request);
            case "minimap-zoom": return minimapZoom(request);
            case "minimap-world-width": return minimapWorldWidth(minecraft);
            case "worldmap-scale": return Reflect.field(GameClient.screen(minecraft), "scale");
            case "compare": return FrameCapture.compare(request);
            case "title-pixels": return FrameCapture.titlePixels(request);
            case "open-map": return openMap();
            case "map-pointer": return mapPointer(minecraft, request);
            case "config-menu": return configMenu(minecraft, request.get("loader").getAsString());
            case "renderer": return renderer();
            case "bluemap": return blueMap(request.get("label").getAsString());
            default: throw new IllegalArgumentException("Unknown integration observation: " + check);
        }
    }

    private static Object invoke(Object self, String method, Object... args) throws ReflectiveOperationException {
        return Reflect.call(self, new String[]{method}, args);
    }

    private static Object overlay(JsonObject request) throws Exception {
        boolean minimap = request.get("minimap").getAsBoolean();
        Object config;
        try {
            config = Reflect.type("areahint.config.ClientConfig");
        } catch (ClassNotFoundException classic) {
            config = invoke(Reflect.type("areahint.classic.ClassicClientSettings"), "get");
        }
        String flag = minimap ? "XaeroMinimapOverlayEnabled" : "XaeroWorldMapOverlayEnabled";
        if (request.has("enabled")) invoke(config, "set" + flag, request.get("enabled").getAsBoolean());
        return invoke(config, "is" + flag);
    }

    private static boolean openMap() throws Exception {
        Object session = invoke(Reflect.type("xaero.map.WorldMapSession"), "getCurrentSession");
        if (session == null) return false;
        Object handler = invoke(session, "getControlsHandler");
        if (handler == null) return false;
        Object key = Reflect.field(Reflect.type("xaero.map.controls.ControlsRegister"), "keyOpenMap");
        // Xaero 自己的键盘事件路径负责挑选维度、地图数据和视角实体。
        invoke(handler, "keyDown", key, false, false);
        invoke(handler, "keyUp", key, false);
        return true;
    }

    private static double minimapZoom(JsonObject request) throws Exception {
        Object session = invoke(Reflect.type("xaero.common.XaeroMinimapSession"), "getCurrentSession");
        Object processor = invoke(session, "getMinimapProcessor");
        if (request.has("step")) {
            int step = request.get("step").getAsInt();
            // 调用 Xaero 缩放键实际使用的入口，让地图和覆盖层一起接收缩放。
            try {
                invoke(Reflect.type("xaero.hud.minimap.config.util.MinimapConfigClientUtils"), "changeZoom", step);
            } catch (ClassNotFoundException | NoSuchMethodException legacy) {
                invoke(invoke(Reflect.field(processor, "modMain"), "getSettings"), "changeZoom", step);
            }
        }
        return ((Number) invoke(processor, "getTargetZoom")).doubleValue();
    }

    private static double minimapWorldWidth(Object minecraft) throws Exception {
        try {
            Object transform = invoke(Reflect.type("areahint.xaero.minimap.XaeroMinimapBridge"), "captureTransform");
            return 2 * Math.min(((Number) invoke(transform, "halfViewW")).doubleValue(),
                    ((Number) invoke(transform, "halfViewH")).doubleValue()) / ((Number) invoke(transform, "zoom")).doubleValue();
        } catch (ClassNotFoundException classic) {
            // 经典版直接从 Xaero 绘制后的地图处理器读取画布和当前倍率。
        }
        Object session = invoke(Reflect.type("xaero.common.XaeroMinimapSession"), "getCurrentSession");
        Object processor = invoke(session, "getMinimapProcessor");
        double zoom = ((Number) invoke(processor, "getMinimapZoom")).doubleValue();
        try {
            return ((Number) invoke(processor, "getMinimapSize")).doubleValue() / zoom;
        } catch (NoSuchMethodException legacy) {
            JsonObject ask = new JsonObject();
            ask.addProperty("action", "viewport");
            double scale = ((JsonObject) GuiActions.inspect(minecraft, ask)).get("guiScale").getAsDouble();
            return ((Number) invoke(processor, "getMinimapSize", scale)).doubleValue() / zoom;
        }
    }

    private static JsonObject mapPointer(Object client, JsonObject request) throws Exception {
        Object screen = GameClient.screen(client);
        if (!Reflect.type("xaero.map.gui.GuiMap").isInstance(screen)) throw new IllegalStateException("World map closed");
        Object mouse = Reflect.field(client, "mouse", "mouseHandler", "field_1729", "f_91067_");
        Object window = Reflect.call(client, new String[]{"getWindow", "method_22683", "m_91268_", "func_228018_at_"});
        long handle = ((Number) Reflect.call(window, new String[]{"getHandle","handle","getWindow","method_4490","m_85439_"})).longValue();
        int targetX = request.get("x").getAsInt(), targetZ = request.get("z").getAsInt();
        double zoom = ((Number) Reflect.field(screen, "scale")).doubleValue();
        double cameraX = ((Number) Reflect.field(screen, "cameraX")).doubleValue();
        double cameraZ = ((Number) Reflect.field(screen, "cameraZ")).doubleValue();
        // Xaero 按帧缓冲像素缩放，鼠标回调使用窗口坐标；游戏 Window 同时适用于 GLFW 和 SDL。
        int width = ((Number) Reflect.get(window, "getScreenWidth", "method_4480", "m_85443_", "getWidth")).intValue();
        int height = ((Number) Reflect.get(window, "getScreenHeight", "method_4507", "m_85444_", "getHeight")).intValue();
        int bufferWidth = ((Number) Reflect.get(window, "getFramebufferWidth", "method_4489", "m_85441_", "getWidth")).intValue();
        int bufferHeight = ((Number) Reflect.get(window, "getFramebufferHeight", "method_4506", "m_85442_", "getHeight")).intValue();
        JsonObject result = new JsonObject();
        result.addProperty("clicked", false);
        if (zoom <= 0 || bufferWidth <= 0 || bufferHeight <= 0) return result;
        double x = width * (.5 + (targetX + .5 - cameraX) * zoom / bufferWidth);
        double y = height * (.5 + (targetZ + .5 - cameraZ) * zoom / bufferHeight);
        try {
            Reflect.call(mouse, new String[]{"onCursorPos","onMove","method_1600","m_91561_"}, handle, x, y);
        } catch (NoSuchMethodException newer) {
            Reflect.call(mouse, new String[]{"onMove"}, handle, x, y, 0.0, 0.0);
        }
        // GuiMap 在渲染时更新命中元素；刚移动光标的 tick 可能仍缓存上一次的域名或空白地块。
        int blockX = ((Number) Reflect.field(screen, "mouseBlockPosX")).intValue();
        int blockZ = ((Number) Reflect.field(screen, "mouseBlockPosZ")).intValue();
        Object viewed = Reflect.field(screen, "viewed");
        Object element = viewed == null ? null : invoke(viewed, "getElement");
        String area = element != null && "OverlayArea".equals(element.getClass().getSimpleName())
                ? String.valueOf(invoke(element, "name")) : "";
        result.addProperty("blockX", blockX);
        result.addProperty("blockZ", blockZ);
        result.addProperty("hoveredArea", area);
        if (request.has("click") && !request.get("click").getAsBoolean()) return result;
        if (Math.abs(blockX - targetX) <= 1 && Math.abs(blockZ - targetZ) <= 1 && request.get("area").getAsString().equals(area)) {
            int rightButton;
            try {
                // 26.3 的 SDL 右键是 3；旧版 GLFW 右键是 1。
                rightButton = ((Number) Reflect.field(Reflect.type("com.mojang.blaze3d.platform.InputConstants"), "MOUSE_BUTTON_RIGHT")).intValue();
            } catch (ClassNotFoundException | NoSuchFieldException older) {
                rightButton = ((Number) Reflect.field(Reflect.type("org.lwjgl.glfw.GLFW"), "GLFW_MOUSE_BUTTON_RIGHT")).intValue();
            }
            result.addProperty("button", rightButton);
            // 同一客户端 tick 内发出第二组右键事件，避免 IPC 延迟超出游戏里的双击窗口。
            for (int i = 0; i < 2; i++) {
                mouseButton(mouse, handle, rightButton, 1);
                mouseButton(mouse, handle, rightButton, 0);
            }
            result.addProperty("clicked", true);
        }
        return result;
    }

    private static void mouseButton(Object mouse, long handle, int button, int action) throws Exception {
        String[] names = {"onMouseButton", "onPress", "onButton", "method_1601", "m_91530_"};
        try {
            Reflect.call(mouse, names, handle, button, action, 0);
            return;
        } catch (NoSuchMethodException inputRecord) {
            // 新版 MC 把按键编号及修饰键合并为事件对象；从实际签名取得映射后的记录类。
            for (Method method : mouse.getClass().getDeclaredMethods()) {
                Class<?>[] parameters = method.getParameterTypes();
                if (parameters.length != 3 || parameters[0] != long.class || parameters[2] != int.class) continue;
                if (!java.util.Arrays.asList(names).contains(method.getName())) continue;
                Object input = parameters[1].getDeclaredConstructor(int.class, int.class).newInstance(button, 0);
                method.setAccessible(true);
                method.invoke(mouse, handle, input, action);
                return;
            }
            throw inputRecord;
        }
    }

    @SuppressWarnings("unchecked")
    private static String configMenu(Object client, String loader) throws Exception {
        Object parent = GameClient.screen(client);
        Object screen;
        if ("fabric".equals(loader)) {
            Class<?> modMenu = Reflect.type("com.terraformersmc.modmenu.ModMenu", "io.github.prospector.modmenu.ModMenu");
            screen = invoke(modMenu, "getConfigScreen", "areas-hint", parent);
        } else {
            boolean neo = "neoforge".equals(loader);
            String platform = neo ? "net.neoforged" : "net.minecraftforge";
            // 早期 NeoForge 1.20.1 仍有以 net.minecraftforge 命名的 FML 类。
            Object modList = Reflect.forgeModList();
            Object container = ((Optional<?>) invoke(modList, "getModContainerById", "areas_hint")).get();
            Object info = invoke(container, "getModInfo");
            Class<?> api = Reflect.type(platform + ".neoforge.client.gui.IConfigScreenFactory",
                    platform + ".neoforge.client.ConfigScreenHandler", "net.minecraftforge.client.ConfigScreenHandler",
                    "net.minecraftforge.client.ConfigGuiHandler", "net.minecraftforge.fml.client.ConfigGuiHandler");
            if (api.getSimpleName().equals("IConfigScreenFactory")) {
                Object factory = ((Optional<?>) invoke(api, "getForMod", info)).get();
                try {
                    screen = invoke(factory, "createScreen", container, parent);
                } catch (NoSuchMethodException olderNeoForge) {
                    screen = invoke(factory, "createScreen", client, parent);
                }
            } else {
                Object factory = ((Optional<?>) invoke(api, "getScreenFactoryFor", info)).get();
                if (factory instanceof BiFunction) screen = ((BiFunction<Object, Object, ?>) factory).apply(client, parent);
                else screen = ((Function<Object, ?>) factory).apply(parent);
            }
        }
        if (screen == null) throw new IllegalStateException("Configuration factory supplied no screen");
        GameClient.setScreen(client, screen);
        Object displayed = GameClient.screen(client);
        return displayed == null ? "" : displayed.getClass().getName();
    }

    private static JsonObject renderer() throws Exception {
        Object manager = invoke(Reflect.type("areahint.AreashintClient"), "getRenderManager");
        Object current = Reflect.field(manager, "currentRender");
        JsonObject info = new JsonObject();
        info.addProperty("active", current.getClass().getSimpleName());
        info.addProperty("config", String.valueOf(invoke(Reflect.type("areahint.config.ClientConfig"), "getHintRender")));
        Object text = Reflect.field(current, "currentText");
        info.addProperty("title", text == null ? "" : text.toString());
        info.addProperty("alpha", (Number) Reflect.field(current, "lastAlpha"));
        return info;
    }

    private static JsonObject blueMap(String label) throws Exception {
        JsonObject result = new JsonObject();
        JsonArray matches = new JsonArray();
        result.add("markers", matches);
        Optional<?> instance = (Optional<?>) invoke(Reflect.type("de.bluecolored.bluemap.api.BlueMapAPI"), "getInstance");
        result.addProperty("enabled", instance.isPresent());
        if (!instance.isPresent()) return result;
        Collection<?> maps = (Collection<?>) invoke(instance.get(), "getMaps");
        result.addProperty("maps", maps.size());
        for (Object map : maps.toArray()) {
            Map<?, ?> sets = (Map<?, ?>) invoke(map, "getMarkerSets");
            Object areas = sets.get("areas-hint-domains");
            if (areas == null) continue;
            Map<?, ?> markers = (Map<?, ?>) invoke(areas, "getMarkers");
            for (Object marker : markers.values().toArray()) {
                String actualLabel = String.valueOf(invoke(marker, "getLabel"));
                if (!label.equals(actualLabel)) continue;
                JsonObject value = new JsonObject();
                value.addProperty("label", actualLabel);
                boolean extruded = Reflect.type("de.bluecolored.bluemap.api.markers.ExtrudeMarker").isInstance(marker);
                value.addProperty("extruded", extruded);
                if (extruded) {
                    value.addProperty("bottom", (Number) invoke(marker, "getShapeMinY"));
                    value.addProperty("top", (Number) invoke(marker, "getShapeMaxY"));
                    Object color = invoke(marker, "getFillColor");
                    int rgb = ((Number) invoke(color, "getRed")).intValue() << 16
                            | ((Number) invoke(color, "getGreen")).intValue() << 8
                            | ((Number) invoke(color, "getBlue")).intValue();
                    value.addProperty("rgb", rgb);
                    JsonArray points = new JsonArray();
                    Object corners = invoke(invoke(marker, "getShape"), "getPoints");
                    for (int i = 0; i < Array.getLength(corners); i++) {
                        Object point = Array.get(corners, i);
                        JsonArray coords = new JsonArray();
                        coords.add(new JsonPrimitive((Number) invoke(point, "getX")));
                        coords.add(new JsonPrimitive((Number) invoke(point, "getY")));
                        points.add(coords);
                    }
                    value.add("points", points);
                }
                matches.add(value);
            }
        }
        return result;
    }

}
