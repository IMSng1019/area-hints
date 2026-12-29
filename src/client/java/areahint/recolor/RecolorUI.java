package areahint.recolor;

import areahint.util.ChatColorPicker;
import areahint.util.TextEventCompat;

import areahint.data.AreaData;
import areahint.i18n.I18nManager;
import net.minecraft.client.MinecraftClient;
import net.minecraft.text.MutableText;
import net.minecraft.text.Style;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

import java.util.List;

/**
 * Recolor用户界面系统
 * 使用聊天消息和可点击组件实现交互
 */
public class RecolorUI {

    /**
     * 显示域名选择界面
     */
    public static void showAreaSelectionScreen(List<AreaData> areas) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player == null) return;

        client.player.sendMessage(Text.of(I18nManager.translate("message.title.area.color.modify")), false);
        client.player.sendMessage(Text.of(I18nManager.translate("message.prompt.area.color.modify")), false);
        client.player.sendMessage(Text.of(""), false);

        for (AreaData area : areas) {
            String displayName = areahint.util.AreaDataConverter.getDisplayName(area);
            String currentColor = area.getColor() != null ? area.getColor() : "#FFFFFF";

            // 创建域名选择按钮
            MutableText areaButton = Text.literal(
                String.format(I18nManager.translate("message.button.color.level"), displayName, area.getLevel(), currentColor)
            ).setStyle(Style.EMPTY
                .withClickEvent(TextEventCompat.runCommand(
                    "/areahint recolor select \"" + area.getName() + "\""))
                .withHoverEvent(TextEventCompat.showText(
                    Text.of(I18nManager.translate("addhint.prompt.general") + displayName + I18nManager.translate("message.message.color.modify"))))
                .withColor(Formatting.GOLD));

            client.player.sendMessage(areaButton, false);
        }

        // 显示取消按钮
        MutableText cancelButton = Text.literal(I18nManager.translate("command.error.cancel"))
            .setStyle(Style.EMPTY
                .withClickEvent(TextEventCompat.runCommand("/areahint recolor cancel"))
                .withHoverEvent(TextEventCompat.showText(Text.of(I18nManager.translate("gui.message.cancel_2"))))
                .withColor(Formatting.RED));

        client.player.sendMessage(Text.of(""), false);
        client.player.sendMessage(cancelButton, false);
    }

    /**
     * 显示颜色选择界面
     */
    public static void showColorSelectionScreen(String areaName, String currentColor) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player == null) return;

        client.player.sendMessage(Text.of(I18nManager.translate("gui.title.color")), false);
        client.player.sendMessage(Text.of(I18nManager.translate("gui.message.area.name_2") + areaName), false);
        client.player.sendMessage(Text.of(I18nManager.translate("message.message.color_3") + currentColor), false);
        client.player.sendMessage(Text.of(I18nManager.translate("gui.prompt.color")), false);
        client.player.sendMessage(Text.of(""), false);

        ChatColorPicker.show(client, "/areahint recolor ",
            name -> I18nManager.translate("addhint.prompt.general") + name + I18nManager.translate("gui.message.color"));

        // 取消按钮
        MutableText cancelButton = Text.literal(I18nManager.translate("command.error.cancel"))
            .setStyle(Style.EMPTY
                .withClickEvent(TextEventCompat.runCommand("/areahint recolor cancel"))
                .withHoverEvent(TextEventCompat.showText(Text.of(I18nManager.translate("gui.message.cancel_2"))))
                .withColor(Formatting.RED));

        client.player.sendMessage(Text.of(""), false);
        client.player.sendMessage(cancelButton, false);
    }

    /**
     * 显示确认界面
     */
    public static void showConfirmScreen(String areaName, String oldColor, String newColor) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player == null) return;

        client.player.sendMessage(Text.of(I18nManager.translate("gui.title.color.confirm.modify")), false);
        client.player.sendMessage(Text.of(I18nManager.translate("gui.message.area.color.confirm")), false);
        client.player.sendMessage(Text.of(""), false);
        client.player.sendMessage(Text.of(I18nManager.translate("gui.message.area.name_2") + areaName), false);
        client.player.sendMessage(Text.of(I18nManager.translate("gui.message.color_3") + oldColor), false);
        client.player.sendMessage(Text.of(I18nManager.translate("gui.message.color_6") + newColor), false);
        client.player.sendMessage(Text.of(""), false);

        // 显示确认和取消按钮
        MutableText confirmButton = Text.literal(I18nManager.translate("gui.button.general_2"))
            .setStyle(Style.EMPTY
                .withClickEvent(TextEventCompat.runCommand("/areahint recolor confirm"))
                .withHoverEvent(TextEventCompat.showText(Text.of(I18nManager.translate("gui.message.color.confirm.modify"))))
                .withColor(Formatting.GREEN));

        MutableText cancelButton = Text.literal(I18nManager.translate("gui.error.general"))
            .setStyle(Style.EMPTY
                .withClickEvent(TextEventCompat.runCommand("/areahint recolor cancel"))
                .withHoverEvent(TextEventCompat.showText(Text.of(I18nManager.translate("gui.message.cancel.modify"))))
                .withColor(Formatting.RED));

        MutableText buttonRow = Text.empty()
            .append(confirmButton)
            .append(Text.of("  "))
            .append(cancelButton);

        client.player.sendMessage(buttonRow, false);
        client.player.sendMessage(Text.of(I18nManager.translate("gui.prompt.confirm")), false);
    }

    /**
     * 显示错误消息
     */
    public static void showError(String message) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player != null) {
            client.player.sendMessage(Text.of(I18nManager.translate("easyadd.error.general_2") + message), false);
        }
    }

    /**
     * 显示成功消息
     */
    public static void showSuccess(String message) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player != null) {
            client.player.sendMessage(Text.of("§a" + message), false);
        }
    }
}
