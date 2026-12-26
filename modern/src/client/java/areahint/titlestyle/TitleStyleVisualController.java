package areahint.titlestyle;

import areahint.commandui.CommandUiActions;
import areahint.commandui.WizardOptionScreen;
import areahint.config.ClientConfig;
import areahint.i18n.I18nManager;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

/**
 * titlestyle 指令图形流程控制器，只把按钮选择转换为现有 /areahint titlestyle 指令。
 */
public final class TitleStyleVisualController {
    private TitleStyleVisualController() {
    }

    public static void openFromCommandUi(Screen parent) {
        setScreen(new WizardOptionScreen(parent,
            "commandui.titlestyle.title",
            "commandui.titlestyle.prompt",
            currentStyleDetail(),
            styleOptions(parent),
            () -> CommandUiActions.runCommand("areahint titlestyle cancel")));
    }

    private static List<WizardOptionScreen.OptionSpec> styleOptions(Screen parent) {
        List<WizardOptionScreen.OptionSpec> options = new java.util.ArrayList<>();
        // 旧格式生效时仍允许从这里回到保留的自定义排版。
        if (ClientConfig.getTitleProject() != null && ClientConfig.getTitleProject().hasCustomLayout()) {
            options.add(new WizardOptionScreen.OptionSpec("screen.areahint.config.value.custom", "", -1,
                    () -> setScreen(areahint.gui.TitleEditorScreen.layers(parent, ClientConfig.copy()))));
        }
        options.addAll(List.of(
            option("commandui.titlestyle.full", "full"),
            option("commandui.titlestyle.simple", "simple"),
            option("commandui.titlestyle.mixed", "mixed")
        ));
        return options;
    }

    private static WizardOptionScreen.OptionSpec option(String labelKey, String style) {
        return new WizardOptionScreen.OptionSpec(labelKey, "", -1, () -> runStyle(style));
    }

    private static void runStyle(String style) {
        // 先启动旧状态机再提交选择，保留服务端权限检查和现有保存、重载提示。
        closeToGame();
        CommandUiActions.runCommand("areahint titlestyle");
        CommandUiActions.runCommand("areahint titlestyle select " + style);
    }

    private static String currentStyleDetail() {
        return format("commandui.titlestyle.detail", ClientConfig.isCustomTitleStyle()
                ? I18nManager.translate("screen.areahint.config.value.custom") : styleDisplayName(ClientConfig.getTitleStyle()));
    }

    private static String styleDisplayName(String style) {
        String key = "commandui.titlestyle." + style;
        return I18nManager.hasKey(key) ? I18nManager.translate(key) : style;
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
