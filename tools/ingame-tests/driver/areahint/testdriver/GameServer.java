package areahint.testdriver;

import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.Executor;

/** 通过真实集成服务器执行管理命令，跨线程使用回执，客户端渲染线程继续处理后续 tick。 */
final class GameServer {
    private static final ConcurrentLinkedQueue<Runnable> classicTasks = new ConcurrentLinkedQueue<>();
    static volatile Thread classicThread;

    private GameServer() {}

    static CompletableFuture<Object> submit(Object server, Callable<Object> action) throws ReflectiveOperationException {
        if (server == null) throw new IllegalStateException("此操作需要当前测试实例的集成服务器");
        CompletableFuture<Object> result = new CompletableFuture<>();
        Runnable task = () -> {
            try {
                result.complete(action.call());
            } catch (Exception | LinkageError error) {
                result.completeExceptionally(error);
            }
        };
        if (server instanceof Executor) {
            ((Executor) server).execute(task);
        } else if (TestDriver.isClassic()) {
            classicTasks.add(task);
        } else {
            Reflect.call(server, new String[]{"execute", "addScheduledTask", "submit", "method_18859", "func_152344_a"}, task);
        }
        return result;
    }

    static void classicTick() {
        classicThread = Thread.currentThread();
        for (Runnable task; (task = classicTasks.poll()) != null;) task.run();
    }

    static Object command(Object server, String text) throws ReflectiveOperationException {
        if (text.isEmpty() || text.indexOf('\n') >= 0 || text.indexOf('\r') >= 0) {
            throw new IllegalArgumentException("服务端命令须为非空单行");
        }
        if (text.charAt(0) == '/') text = text.substring(1);
        Object manager = manager(server);
        try {
            Object source = Reflect.get(server, "getCommandSource", "createCommandSourceStack", "method_3739", "m_129893_", "func_195573_aM");
            return Reflect.call(manager, new String[]{"executeWithPrefix", "parseAndExecute", "performPrefixedCommand", "handleCommand", "execute", "method_44252", "method_9249", "m_230957_", "func_197059_a"}, source, text);
        } catch (NoSuchMethodException classic) {
            return Reflect.call(manager, new String[]{"executeCommand", "func_71556_a"}, server, text);
        }
    }

    private static Object manager(Object server) throws ReflectiveOperationException {
        return Reflect.get(server, "getCommandManager", "getCommands", "method_3734", "m_129892_", "func_71187_D", "func_195571_aL");
    }

    static Object commandPaths(Object dispatcherOrManager, boolean client, boolean classic) throws ReflectiveOperationException {
        Map<String, Object> result = new LinkedHashMap<>();
        Set<String> paths = new TreeSet<>();
        Object dispatcher;
        try {
            dispatcher = client ? dispatcherOrManager : Reflect.get(dispatcherOrManager, "getDispatcher", "method_9235", "m_82094_", "func_197054_a");
        } catch (NoSuchMethodException preBrigadier) {
            Map<?, ?> commands = (Map<?, ?>) Reflect.get(dispatcherOrManager, "getCommands", "getCommandMap", "func_71555_a");
            if (commands.containsKey("areahint")) {
                paths.add("areahint");
                // 命令注册表只暴露单一 ICommand；保留可观察的分派名，其余分支由场景实发验证。
                try {
                    for (Object name : (Collection<?>) Reflect.get(Reflect.type("areahint.classic.ClassicCommands"), "names")) {
                        paths.add("areahint " + name);
                    }
                } catch (ClassNotFoundException olderRelease) { /* 旧成品按注册根验收。 */ }
            }
            result.put("legacy", true);
            result.put("paths", paths);
            return result;
        }
        Object root = Reflect.get(dispatcher, "getRoot");
        Object area = Reflect.call(root, new String[]{"getChild"}, "areahint");
        if (area != null) {
            if (classic) {
                paths.add("areahint");
                // 1.14/1.16 的 Brigadier 为各指令注册字面量，再把剩余参数交给经典分派器。
                for (Object child : (Collection<?>) Reflect.get(area, "getChildren")) {
                    paths.add("areahint " + String.valueOf(Reflect.get(child, "getName")));
                }
                result.put("completeNames", true);
            } else {
                visit(area, "areahint", paths, Collections.newSetFromMap(new IdentityHashMap<Object, Boolean>()));
            }
        }
        result.put("legacy", classic);
        result.put("paths", paths);
        return result;
    }

    static Object commands(Object mc) throws ReflectiveOperationException {
        Object server = GameClient.server(mc);
        if (server != null) return submit(server, () -> commandPaths(manager(server), false, TestDriver.isClassic()));
        Object tree = Reflect.get(GameClient.connection(mc), "getCommandDispatcher", "getCommands", "method_2886", "m_105146_", "func_195515_i");
        return commandPaths(tree, true, TestDriver.isClassic());
    }

    private static void visit(Object node, String prefix, Set<String> paths, Set<Object> active) throws ReflectiveOperationException {
        if (!active.add(node)) return;
        if (Reflect.get(node, "getCommand") != null) paths.add(prefix);
        Object redirect = Reflect.get(node, "getRedirect");
        if (redirect != null) visit(redirect, prefix, paths, active);
        for (Object child : (Collection<?>) Reflect.get(node, "getChildren")) {
            String name = String.valueOf(Reflect.get(child, "getName"));
            if (child.getClass().getSimpleName().equals("ArgumentCommandNode")) name = "<" + name + ">";
            visit(child, prefix + " " + name, paths, active);
        }
        active.remove(node);
    }

    static Object role(Object server, String name, boolean operator) throws ReflectiveOperationException {
        Object list = Reflect.get(server, "getPlayerManager", "getPlayerList", "getConfigurationManager", "method_3760", "m_6846_", "func_71203_ab");
        Object player = Reflect.call(list, new String[]{"getPlayer", "getPlayerByName", "getPlayerByUsername",
                "method_14566", "m_11255_", "func_152612_a"}, name);
        if (player == null) throw new IllegalStateException("测试玩家还未加入服务器");
        command(server, (operator ? "op " : "deop ") + name);
        boolean actual;
        try {
            actual = (Boolean) Reflect.call(player, new String[]{"hasPermissionLevel", "hasPermissions", "method_5687", "m_20194_", "func_211513_k"}, 2);
        } catch (NoSuchMethodException olderOrNewer) {
            try {
                actual = (Boolean) Reflect.call(player, new String[]{"canCommandSenderUseCommand", "func_70003_b"}, 2, "gamemode");
            } catch (NoSuchMethodException permissionObjects) {
                Object permissions = Reflect.get(player, "permissions");
                Object gamemaster = Reflect.field(Reflect.type("net.minecraft.server.permissions.Permissions"), "COMMANDS_GAMEMASTER");
                actual = (Boolean) Reflect.call(permissions, new String[]{"hasPermission"}, gamemaster);
            }
        }
        if (actual != operator) {
            throw new IllegalStateException("当前世界的主机权限覆盖了 op/deop，所请求的身份未生效");
        }
        return actual;
    }
}
