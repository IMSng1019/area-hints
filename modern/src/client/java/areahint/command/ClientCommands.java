package areahint.command;

import areahint.api.internal.Extensions;
import areahint.api.v1.AreasHintApi;
import areahint.api.v1.FieldEditor;
import areahint.commandui.WizardSelectionListScreen;
import java.util.ArrayList;
import areahint.AreashintClient;
import areahint.commandui.AddCommandVisualController;
import areahint.commandui.CommandPanelScreen;
import areahint.dimensional.ClientDimensionalNameManager;
import areahint.easyadd.EasyAddVisualController;
import areahint.i18n.I18nManager;
import areahint.network.ClientNetworking;
import areahint.vizedit.LocalVizEdit;
import areahint.vizedit.VizEditChangeService;
import areahint.vizedit.VizEditClientManager;
import areahint.world.ClientWorldFolderManager;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.Set;

/** 在未安装域名模组的服务器上，由当前玩家的客户端处理个人域名指令。 */
public final class ClientCommands {
    private static final ArrayDeque<Runnable> pending = new ArrayDeque<>();
    private static final Set<String> localCommands = Set.of("help", "boundviz", "language", "on", "off",
        "add", "easyadd", "crosshairadd", "addarea", "editviz", "vizedit");

    private ClientCommands() { }

    public static void register() {
        ClientSendMessageEvents.ALLOW_COMMAND.register(command -> !handleLocal(command));
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (!pending.isEmpty()) pending.removeFirst().run();
        });
    }

    public static boolean isLocalCommand(String name) {
        return localCommands.contains(name);
    }

    public static boolean handleLocal(String command) {
        String input = command.startsWith("/") ? command.substring(1) : command;
        String[] words = input.trim().split("\\s+", 3);
        if (!"areahint".equals(words[0])) return false;
        String name = words.length > 1 ? words[1] : "";
        // 只处理本地快捷操作诊断，保留服务端 /areahint api 的管理权限和原有输出。
        if ("api".equals(name) && words.length == 3 && "actions".equals(words[2])) {
            var game = Minecraft.getInstance();
            if (game.player != null) {
                String message = areahint.api.internal.QuickActions.report();
                game.player.sendSystemMessage(Component.literal(message));
            }
            return true;
        }
        if ("fields".equals(name)) {
            var game = Minecraft.getInstance();
            var session = game.getConnection();
            pending.addLast(() -> {
                if (session != null && game.getConnection() == session) showFieldEditors(game);
            });
            return true;
        }
        if (!ClientWorldFolderManager.handlesPersonalCommands()) return false;
        if (!ClientWorldFolderManager.isLocalEditing()) {
            message("vizedit.error.storage");
            return true;
        }
        if (!name.isEmpty() && !isLocalCommand(name)) {
            // 对个人域名的其他修改可以在编辑器中完成，含域名参数的指令留在客户端。
            message("help.command.vizedit");
            return true;
        }
        Minecraft client = Minecraft.getInstance();
        var world = client.level;
        var connection = client.getConnection();
        String arguments = words.length == 3 ? words[2] : "";
        // 等聊天框完成关闭后再开编辑页，切服或传送到其他维度时取消尚未执行的指令。
        pending.addLast(() -> {
            if (world != null && client.level == world && client.getConnection() == connection && ClientWorldFolderManager.isLocalEditing()) {
                execute(client, name, arguments);
            }
        });
        return true;
    }

    // 入口只交给玩家主动选择的联动编辑器，第三方仍须在服务端校验编辑权限。
    private static void showFieldEditors(Minecraft game) {
        var selected = AreasHintApi.client().current().value().flatMap(location -> location.leaf()).orElse(null);
        if (selected == null) {
            message("api.fields.no_area");
            return;
        }
        var items = new ArrayList<WizardSelectionListScreen.SelectionItem<FieldEditor>>();
        for (FieldEditor editor : Extensions.editors()) {
            try {
                items.add(new WizardSelectionListScreen.SelectionItem<>(editor, editor.label(), selected.name()));
            } catch (RuntimeException error) {
                AreashintClient.LOGGER.warn("读取扩展字段编辑器失败", error);
            }
        }
        if (items.isEmpty()) {
            message("api.fields.empty");
            return;
        }
        var screen = new WizardSelectionListScreen<FieldEditor>(null, "api.fields.title", "api.fields.prompt", items, editor -> {
            areahint.util.ClientScreenCompat.setScreen(game, null);
            var current = AreasHintApi.client().current().value().flatMap(location -> location.leaf()).orElse(null);
            if (current != selected) {
                message("api.fields.stale");
                return;
            }
            try {
                editor.open(current);
            } catch (RuntimeException error) {
                AreashintClient.LOGGER.warn("打开扩展字段编辑器失败", error);
                message("api.fields.error");
            }
        }, () -> {});
        areahint.util.ClientScreenCompat.setScreen(game, screen);
    }

    private static void execute(Minecraft client, String name, String arguments) {
        switch (name) {
            case "" -> { areahint.util.ClientScreenCompat.setScreen(client, new CommandPanelScreen()); }
            case "help" -> areahint.commandui.HelpVisualController.openFromCommandUi(null);
            case "language" -> areahint.language.LanguageVisualController.openFromCommandUi(null);
            case "boundviz" -> areahint.boundviz.BoundVizManager.getInstance().toggle();
            case "on", "off" -> ModToggleCommand.handleToggleCommand(name);
            case "editviz", "vizedit" -> VizEditClientManager.open(null);
            case "add" -> {
                if (arguments.isEmpty()) AddCommandVisualController.open(null);
                else createLocalArea(arguments);
            }
            case "easyadd", "crosshairadd", "addarea" -> {
                if (arguments.isEmpty()) EasyAddVisualController.openFromCommandUi(null, "areahint " + name);
                else runEasyAddStep(arguments);
            }
        }
    }

    private static void runEasyAddStep(String arguments) {
        String[] parts = arguments.split("\\s+", 2);
        String step = parts[0];
        String value = parts.length > 1 ? parts[1] : "";
        // 沿用服务端转发后的处理入口，个人域名和共享域名的向导步骤保持一致。
        if (value.isEmpty() && Set.of("cancel", "continue", "undo", "finish", "save").contains(step)) {
            ClientNetworking.handleEasyAddCommand("easyadd_" + step);
        } else if ("altitude".equals(step) && Set.of("auto", "custom", "unlimited").contains(value)) {
            ClientNetworking.handleEasyAddCommand("easyadd_altitude_" + value);
        } else if (("level".equals(step) && value.matches("[1-3]"))
                || (("base".equals(step) || "color".equals(step)) && !value.isEmpty())) {
            ClientNetworking.handleEasyAddCommand("easyadd_" + step + ":" + value);
        } else {
            message("vizedit.error.invalid");
        }
    }

    /** 导入 JSON 与录点向导分别使用各自的几何保存规则。 */
    public static boolean createLocalArea(String json) {
        try {
            JsonElement data = JsonParser.parseString(json);
            if (!data.isJsonObject()) {
                message("command.error.general_6");
                return false;
            }
            return writeLocalArea(data.getAsJsonObject(), false);
        } catch (JsonParseException failure) {
            message("command.error.general_6");
        } catch (VizEditChangeService.EditException failure) {
            message(failure.getMessage());
        }
        return false;
    }

    /** 保留快捷建域的具体几何错误，由录点向导决定退回录点或留在核对页。 */
    public static boolean createLocalEasyAdd(JsonObject submission) {
        return writeLocalArea(submission, true);
    }

    private static boolean writeLocalArea(JsonObject area, boolean easyAdd) {
        Minecraft client = Minecraft.getInstance();
        if (client.player == null || client.level == null || !ClientWorldFolderManager.isLocalEditing()) return false;
        String dimension = client.level.dimension().identifier().toString();
        var folder = ClientWorldFolderManager.getCurrentWorldFolder();
        String dimensionalName = ClientDimensionalNameManager.getDimensionalName(dimension);
        String author = areahint.util.ProfileCompat.name(client.player.getGameProfile());
        try {
            String file = easyAdd ? LocalVizEdit.createEasyAdd(folder, dimension, dimensionalName, area, author)
                : LocalVizEdit.create(folder, dimension, dimensionalName, area, author);
            ClientWorldFolderManager.reloadLocalAreas(file);
            message("easyadd.success.created", area.get("name").getAsString());
            return true;
        } catch (VizEditChangeService.EditException failure) {
            throw failure;
        } catch (IOException | RuntimeException failure) {
            AreashintClient.LOGGER.error("保存个人域名失败", failure);
            message("vizedit.error.storage");
            return false;
        }
    }

    private static void message(String key, Object... args) {
        Minecraft client = Minecraft.getInstance();
        if (client.player != null) {
            String message = I18nManager.translate(key, args);
            client.player.sendSystemMessage(Component.literal(message));
        }
    }
}
