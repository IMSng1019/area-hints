package areahint.titlesize;

import areahint.commandui.CommandUiActions;
import areahint.commandui.CommandUiData;
import areahint.commandui.WizardOptionScreen;
import areahint.commandui.WizardTextInputScreen;
import areahint.config.ClientConfig;
import areahint.data.ConfigData;
import areahint.i18n.I18nManager;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

/**
 * titlesize 指令图形流程控制器，只把按钮选择转换为现有 /areahint titlesize 指令。
 */
public final class TitleSizeVisualController {
    private TitleSizeVisualController() {
    }

    public static void openFromCommandUi(Screen parent) {
        setScreen(new WizardOptionScreen(parent,
            "commandui.titlesize.title",
            "commandui.titlesize.prompt",
            currentSizeDetail(),
            CommandUiData.sizeOptions(TitleSizeVisualController::runSize, false, () -> customSize(parent, null)),
            () -> CommandUiActions.runCommand("areahint titlesize cancel")));
    }

    private static void customSize(Screen parent, String error) {
        String value = ConfigData.formatCustomSize(ConfigData.getSizeScale(ClientConfig.getTitleSize()));
        setScreen(new WizardTextInputScreen(parent, "commandui.titlesize.title",
                List.of(new WizardTextInputScreen.FieldSpec("commandui.replacesubtitlesize.custom.label",
                        "commandui.replacesubtitlesize.custom.placeholder", value.substring("custom:".length()), 16)),
                "commandui.common.size.custom.detail", I18nManager.translate("commandui.replacesubtitlesize.custom.detail",
                        ConfigData.CUSTOM_SIZE_MIN, ConfigData.CUSTOM_SIZE_MAX), error, values -> {
                    Float scale = ConfigData.getCustomSizeScale("custom:" + values.get(0).trim());
                    if (scale == null) customSize(parent, "areahint.title_editor.invalid");
                    else runSize(ConfigData.formatCustomSize(scale));
                }, null));
    }

    private static void runSize(String size) {
        // 先启动旧状态机再提交选择，保留服务端权限检查和现有保存、重载提示。
        closeToGame();
        CommandUiActions.runCommand("areahint titlesize");
        CommandUiActions.runCommand("areahint titlesize select " + size);
    }

    private static String currentSizeDetail() {
        return format("commandui.titlesize.detail", sizeDisplayName(ClientConfig.getTitleSize()));
    }

    private static String sizeDisplayName(String size) {
        if (ConfigData.isCustomSize(size)) return size.substring("custom:".length()) + "×";
        String key = "commandui.common.size." + size;
        return I18nManager.hasKey(key) ? I18nManager.translate(key) : size;
    }

    private static String format(String key, Object... args) {
        String template = I18nManager.translate(key);
        if (!template.contains("%")) {
            for (int i = 0; i < args.length; i++) {
                template = template.replace("{" + i + "}", String.valueOf(args[i]));
            }
            return template;
        }
        try {
            return String.format(template, args);
        } catch (IllegalArgumentException e) {
            for (int i = 0; i < args.length; i++) {
                template = template.replace("{" + i + "}", String.valueOf(args[i]));
            }
            return template;
        }
    }

    private static void setScreen(Screen screen) {
        Minecraft client = Minecraft.getInstance();
        if (client != null) {
            areahint.util.ClientScreenCompat.setScreen(client, screen);
        }
    }

    private static void closeToGame() {
        Minecraft client = Minecraft.getInstance();
        if (client != null) {
            areahint.util.ClientScreenCompat.setScreen(client, null);
        }
    }
}
