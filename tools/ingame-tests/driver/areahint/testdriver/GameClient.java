package areahint.testdriver;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 在客户端线程观察真实玩家、界面与渲染器，并通过游戏已有的输入入口操作。 */
final class GameClient {
    private GameClient() {}

    static Object player(Object mc) throws ReflectiveOperationException {
        return Reflect.field(mc, "player", "thePlayer", "field_1724", "f_91074_", "field_71439_g");
    }

    static Object world(Object mc) throws ReflectiveOperationException {
        return Reflect.field(mc, "world", "level", "theWorld", "field_1687", "f_91073_", "field_71441_e");
    }

    static Object screen(Object mc) throws ReflectiveOperationException {
        try {
            return Reflect.call(Reflect.type("areahint.util.ClientScreenCompat"), new String[]{"getScreen"}, mc);
        } catch (ClassNotFoundException legacy) { /* 26.x 前由客户端直接持有界面。 */ }
        return Reflect.field(mc, "currentScreen", "screen", "field_1755", "f_91080_", "field_71462_r");
    }

    static Object server(Object mc) throws ReflectiveOperationException {
        return Reflect.get(mc, "getServer", "getSingleplayerServer", "getIntegratedServer",
                "method_1576", "m_91092_", "func_71401_C");
    }

    static Object connection(Object mc) throws ReflectiveOperationException {
        Object player = player(mc);
        if (player != null) {
            try {
                Object handler = Reflect.field(player, "networkHandler", "connection", "sendQueue",
                        "field_3944", "f_108617_", "field_71174_a");
                if (handler != null) return handler;
            } catch (NoSuchFieldException oldClient) { /* 部分版本从客户端访问连接。 */ }
        }
        return Reflect.get(mc, "getNetworkHandler", "getConnection", "getNetHandler",
                "method_1562", "m_91403_", "func_147114_u");
    }

    static String playerName(Object player) throws ReflectiveOperationException {
        if (player == null) return null;
        Object profile = Reflect.get(player, "getGameProfile", "method_7334", "m_36316_", "func_146103_bH");
        return String.valueOf(Reflect.get(profile, "getName", "name"));
    }

    static void send(Object mc, String text, boolean command) throws ReflectiveOperationException {
        if (text.isEmpty() || text.indexOf('\n') >= 0 || text.indexOf('\r') >= 0) {
            throw new IllegalArgumentException("游戏指令或聊天内容须为非空单行");
        }
        if (command && text.charAt(0) == '/') text = text.substring(1);
        try {
            String[] names = command
                    ? new String[]{"sendChatCommand", "sendCommand", "method_45730", "m_246623_"}
                    : new String[]{"sendChatMessage", "sendChat", "method_45729", "m_246175_"};
            Reflect.call(connection(mc), names, text);
        } catch (NoSuchMethodException oldProtocol) {
            try {
                // 1.19 系连接类仅 method_2874(String)（签名聊天）；1.19.1+ 命令包需签名，适配待后续完善。
                Reflect.call(connection(mc), new String[]{"method_2874"}, text);
            } catch (NoSuchMethodException noConn) {
                Reflect.call(player(mc), new String[]{"sendChatMessage", "chat", "method_3142", "m_108627_", "func_71165_d"}, command ? "/" + text : text);
            }
        }
    }

    static double coordinate(Object player, String method, String intermediary, String srg, String oldForge, String field, String legacy) throws ReflectiveOperationException {
        try {
            return ((Number) Reflect.get(player, method, intermediary, srg, oldForge)).doubleValue();
        } catch (NoSuchMethodException oldPosition) {
            return ((Number) Reflect.field(player, field, legacy)).doubleValue();
        }
    }

    static List<Double> position(Object player) throws ReflectiveOperationException {
        return Arrays.asList(coordinate(player, "getX", "method_23317", "m_20185_", "func_226277_ct_", "posX", "field_70165_t"),
                feetY(player),
                coordinate(player, "getZ", "method_23321", "m_20189_", "func_226281_cx_", "posZ", "field_70161_v"));
    }

    private static double feetY(Object player) throws ReflectiveOperationException {
        try {
            return ((Number) Reflect.get(player, "getY", "method_23318", "m_20186_", "func_226278_cu_")).doubleValue();
        } catch (NoSuchMethodException oldPosition) {
            // 1.7.10 的客户端 posY 含眼高，碰撞箱底面才与 tp 和方块坐标的语义一致。
            try {
                Object box = Reflect.field(player, "boundingBox", "field_70121_D");
                return ((Number) Reflect.field(box, "minY", "field_72338_b")).doubleValue();
            } catch (NoSuchFieldException legacyBox) {
                return ((Number) Reflect.field(player, "posY", "field_70163_u")).doubleValue();
            }
        }
    }

    static void look(Object player, float yaw, float pitch) throws ReflectiveOperationException {
        if (!Float.isFinite(yaw) || !Float.isFinite(pitch) || pitch < -90 || pitch > 90) {
            throw new IllegalArgumentException("无效的玩家朝向");
        }
        try {
            Reflect.call(player, new String[]{"setYaw", "setYRot", "method_36456", "m_146922_"}, yaw);
            Reflect.call(player, new String[]{"setPitch", "setXRot", "method_36457", "m_146926_"}, pitch);
        } catch (NoSuchMethodException oldRotation) {
            Reflect.set(player, yaw, "yaw", "rotationYaw", "field_6031", "field_70177_z");
            Reflect.set(player, pitch, "pitch", "rotationPitch", "field_5965", "field_70125_A");
        }
    }

    static void close(Object mc) throws ReflectiveOperationException {
        if (screen(mc) != null) {
            try {
                Reflect.call(Reflect.type("areahint.util.ClientScreenCompat"), new String[]{"setScreen"}, mc, null);
            } catch (ClassNotFoundException legacy) {
                Reflect.call(mc, new String[]{"setScreen", "openScreen", "displayGuiScreen", "method_1507", "m_91152_", "func_147108_a"}, (Object) null);
            }
        }
    }

    static void stop(Object mc) throws ReflectiveOperationException {
        Reflect.get(mc, "scheduleStop", "stop", "shutdown", "method_1592", "m_91395_", "func_71400_g");
    }

    static void disconnectLegacy(Object mc) throws ReflectiveOperationException {
        Object world = world(mc);
        if (world != null) {
            Reflect.get(world, "sendQuittingDisconnectingPacket", "func_72882_A");
            Reflect.call(mc, new String[]{"loadWorld", "func_71403_a"}, (Object) null);
            // 旧版在世界为空时传 null 会打开主菜单，让服务端存档期间的下一帧能正常渲染。
            Reflect.call(mc, new String[]{"displayGuiScreen", "func_147108_a"}, (Object) null);
        }
    }

    static void openWorld(Object mc, String name) throws ReflectiveOperationException {
        Object menu = screen(mc);
        Object loader;
        try {
            loader = Reflect.get(mc, "createIntegratedServerLoader", "createWorldOpenFlows", "createWorldOpenFlowsForLoading", "method_41735", "m_231466_");
        } catch (NoSuchMethodException named) {
            // 早期 Forge 字段用 SRG 名（各代不同），按类型 CreateWorldOpenFlows 兜底查找。
            loader = createWorldOpenFlows(mc);
        }
        if (loader != null) {
            try {
                Reflect.call(loader, new String[]{"start", "openWorld", "openWorldLoadLevelStem", "method_54618", "method_57784", "m_306404_", "m_319376_"}, name, (Runnable) () -> {});
            } catch (NoSuchMethodException previous) {
                try {
                    Reflect.call(loader, new String[]{"start", "loadLevel", "openWorld", "method_41894", "m_233133_"}, menu, name);
                } catch (NoSuchMethodException srg) {
                    invokeLoadLevelBySignature(loader, menu, name);
                }
            }
            return;
        }
        try {
            Reflect.call(mc, new String[]{"startIntegratedServer", "loadWorld", "loadLevel", "method_29606", "method_29610", "func_238191_a_", "m_91200_"}, name);
        } catch (NoSuchMethodException classicLoader) {
            Reflect.call(mc, new String[]{"launchIntegratedServer", "func_71371_a"}, name, name, null);
        }
    }

    // 按类型查找 CreateWorldOpenFlows 字段，规避各代 SRG 字段名差异。
    private static Object createWorldOpenFlows(Object mc) {
        for (Class<?> c = mc.getClass(); c != null; c = c.getSuperclass()) {
            for (java.lang.reflect.Field f : c.getDeclaredFields()) {
                if (f.getType().getSimpleName().equals("CreateWorldOpenFlows")) {
                    f.setAccessible(true);
                    try { return f.get(mc); } catch (IllegalAccessException ignored) { return null; }
                }
            }
        }
        return null;
    }

    // 按 (Screen, String) 签名兜底调用 loadLevel，覆盖未知 SRG 方法名。
    private static void invokeLoadLevelBySignature(Object loader, Object menu, String name) throws ReflectiveOperationException {
        for (java.lang.reflect.Method m : loader.getClass().getMethods()) {
            Class<?>[] p = m.getParameterTypes();
            if (p.length == 2 && p[1] == String.class && menu != null && p[0].isInstance(menu)) {
                m.invoke(loader, menu, name);
                return;
            }
        }
        throw new NoSuchMethodException("CreateWorldOpenFlows.loadLevel(Screen,String)");
    }

    static boolean titleScreen(Object mc) throws ReflectiveOperationException {
        Object screen = screen(mc);
        if (screen == null) return false;
        String name = screen.getClass().getSimpleName();
        return Arrays.asList("TitleScreen", "GuiMainMenu", "MainMenuScreen", "class_442").contains(name);
    }

    static boolean playable(Object mc) throws ReflectiveOperationException {
        if (world(mc) == null || player(mc) == null || connection(mc) == null) return false;
        Object current = screen(mc);
        if (current == null) return true;
        String screen = current.getClass().getSimpleName();
        return !Arrays.asList("DownloadingTerrainScreen", "ReceivingLevelScreen", "LevelLoadingScreen",
                "TerrainDownloadScreen", "GuiDownloadTerrain", "class_434", "class_3928").contains(screen);
    }

    static Map<String, Object> state(Object mc, long ticks) throws ReflectiveOperationException {
        Map<String, Object> state = new LinkedHashMap<>();
        Object player = player(mc);
        Object screen = screen(mc);
        state.put("ticks", ticks);
        state.put("world", world(mc) != null);
        state.put("player", playerName(player));
        state.put("screen", screen == null ? null : screen.getClass().getSimpleName());
        state.put("screenClass", screen == null ? null : screen.getClass().getName());
        if (player == null) return state;
        state.put("position", position(player));
        observe(state, "dimension", () -> dimension(mc, player));
        observe(state, "chat", () -> chat(mc));
        observe(state, "mode", () -> {
            Object interaction = Reflect.field(mc, "interactionManager", "gameMode", "playerController", "field_1761", "f_91072_", "field_71442_b");
            Object mode;
            try {
                mode = Reflect.get(interaction, "getCurrentGameMode", "getPlayerMode", "getCurrentGameType", "method_2920", "m_105295_", "func_178889_l");
            } catch (NoSuchMethodException classic) {
                mode = Reflect.field(interaction, "currentGameType", "field_78779_k");
            }
            return Reflect.get(mode, "getName", "method_8381", "m_46405_", "func_77149_b");
        });
        observe(state, "boundviz", GameClient::boundaries);
        observe(state, "area", () -> {
            try {
                Object data = Reflect.get(Reflect.type("areahint.log.AreaChangeTracker"), "getCurrentAreaData");
                return data == null ? null : Reflect.get(data, "getName");
            } catch (ClassNotFoundException classic) {
                // 使用经典客户端已同步的数据和实际坐标查询，与渲染器读到的标题独立记录。
                Object editor = Reflect.field(Reflect.type("areahint.classic.ClassicEditor"), "CLIENT");
                List<Double> pos = position(player);
                return Reflect.call(editor, new String[]{"areaNameAt"}, pos.get(0), pos.get(1), pos.get(2));
            }
        });
        observe(state, "title", () -> title(mc));
        observe(state, "easyadd", () -> String.valueOf(Reflect.get(easyAdd(), "getCurrentState")));
        observe(state, "points", () -> ((Collection<?>) Reflect.get(easyAdd(), "getRecordedPoints")).size());
        return state;
    }

    private interface Observation { Object read() throws ReflectiveOperationException; }

    private static void observe(Map<String, Object> state, String key, Observation read) {
        try {
            state.put(key, read.read());
        } catch (ReflectiveOperationException unavailable) {
            // 某版本没有这个状态字段时，保留原因供断言报告，不填入默认值。
            state.put(key + "Unavailable", unavailable.toString());
        }
    }

    private static Object easyAdd() throws ReflectiveOperationException {
        return Reflect.get(Reflect.type("areahint.easyadd.EasyAddManager"), "getInstance");
    }

    private static Object dimension(Object mc, Object player) throws ReflectiveOperationException {
        try {
            Object key = Reflect.get(world(mc), "getRegistryKey", "dimension", "method_27983", "m_46472_", "func_234923_W_");
            return String.valueOf(Reflect.get(key, "getValue", "location", "identifier", "method_29177", "m_135782_", "func_240901_a_"));
        } catch (NoSuchMethodException legacyWorld) {
            Object id = Reflect.field(player, "dimension", "field_71093_bK");
            if (id.equals(0)) return "minecraft:overworld";
            if (id.equals(-1)) return "minecraft:the_nether";
            if (id.equals(1)) return "minecraft:the_end";
            return String.valueOf(id);
        }
    }

    private static Object hud(Object mc) throws ReflectiveOperationException {
        Object gui = Reflect.field(mc, "inGameHud", "gui", "ingameGUI", "field_1705", "f_91065_", "field_71456_v");
        try {
            return Reflect.field(gui, "hud");
        } catch (NoSuchFieldException before262) {
            return gui;
        }
    }

    private static List<String> chat(Object mc) throws ReflectiveOperationException {
        Object chatHud = Reflect.get(hud(mc), "getChatHud", "getChat", "getChatGUI", "method_1743", "m_93076_", "func_146158_b");
        List<?> lines = (List<?>) Reflect.field(chatHud, "messages", "allMessages", "chatLines", "field_2061", "f_93760_", "field_146252_h");
        List<String> result = new ArrayList<>();
        for (Object line : lines.subList(0, Math.min(100, lines.size()))) {
            Object message;
            try {
                message = Reflect.get(line, "content", "getText", "getChatComponent", "comp_893", "f_240363_", "method_1412", "func_151461_a");
            } catch (NoSuchMethodException asField) {
                message = Reflect.field(line, "content", "comp_893", "f_240363_", "field_74541_b");
            }
            result.add(Reflect.text(message));
        }
        Collections.reverse(result);
        return result;
    }

    private static Object boundaries() throws ReflectiveOperationException {
        try {
            Object manager = Reflect.get(Reflect.type("areahint.boundviz.BoundVizManager"), "getInstance");
            return Reflect.get(manager, "isEnabled");
        } catch (ClassNotFoundException classic) {
            return Reflect.field(Reflect.type("areahint.classic.LegacyEditorClient", "areahint.classic.fml.ClientEditor"), "bounds", "boundaries");
        }
    }

    private static Object title(Object mc) throws ReflectiveOperationException {
        try {
            Object manager = Reflect.get(Reflect.type("areahint.AreashintClient"), "getRenderManager");
            Object render = Reflect.field(manager, "currentRender");
            return Reflect.field(render, "currentText");
        } catch (ClassNotFoundException classic) {
            try {
                return Reflect.field(Reflect.type("areahint.classic.LegacyPersonal", "areahint.classic.fml.ClientPresentation"), "title");
            } catch (ClassNotFoundException olderRelease) {
                return Reflect.text(Reflect.field(hud(mc), "title", "displayedTitle", "field_2016", "f_93001_", "field_175201_x"));
            }
        }
    }
}
