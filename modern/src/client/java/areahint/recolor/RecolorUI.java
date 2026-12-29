package areahint.recolor;

import areahint.util.ChatColorPicker;
import areahint.util.TextEventCompat;

import areahint.data.AreaData;
import areahint.i18n.I18nManager;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;

/**
 * Recolor用户界面系统
 * 使用聊天消息和可点击组件实现交互
 */
public class RecolorUI {

    /**
     * 显示域名选择界面
     */
    public static void showAreaSelectionScreen(List<AreaData> areas) {
        Minecraft client = Minecraft.getInstance();
        if (client.player == null) return;

        client.player.sendSystemMessage(Component.nullToEmpty(I18nManager.translate("message.title.area.color.modify")));
        client.player.sendSystemMessage(Component.nullToEmpty(I18nManager.translate("message.prompt.area.color.modify")));
        client.player.sendSystemMessage(Component.nullToEmpty(""));

        for (AreaData area : areas) {
            String displayName = areahint.util.AreaDataConverter.getDisplayName(area);
            String currentColor = area.getColor() != null ? area.getColor() : "#FFFFFF";

            // 创建域名选择按钮
            MutableComponent areaButton = Component.literal(
                String.format(I18nManager.translate("message.button.color.level"), displayName, area.getLevel(), currentColor)
            ).setStyle(Style.EMPTY
                .withClickEvent(TextEventCompat.runCommand(
                    "/areahint recolor select \"" + area.getName() + "\""))
                .withHoverEvent(TextEventCompat.showText(
                    Component.nullToEmpty(I18nManager.translate("addhint.prompt.general") + displayName + I18nManager.translate("message.message.color.modify"))))
                .withColor(ChatFormatting.GOLD));

            client.player.sendSystemMessage(areaButton);
        }

        // 显示取消按钮
        MutableComponent cancelButton = Component.literal(I18nManager.translate("command.error.cancel"))
            .setStyle(Style.EMPTY
                .withClickEvent(TextEventCompat.runCommand("/areahint recolor cancel"))
                .withHoverEvent(TextEventCompat.showText(Component.nullToEmpty(I18nManager.translate("gui.message.cancel_2"))))
                .withColor(ChatFormatting.RED));

        client.player.sendSystemMessage(Component.nullToEmpty(""));
        client.player.sendSystemMessage(cancelButton);
    }

    /**
     * 显示颜色选择界面
     */
    public static void showColorSelectionScreen(String areaName, String currentColor) {
        Minecraft client = Minecraft.getInstance();
        if (client.player == null) return;

        client.player.sendSystemMessage(Component.nullToEmpty(I18nManager.translate("gui.title.color")));
        client.player.sendSystemMessage(Component.nullToEmpty(I18nManager.translate("gui.message.area.name_2") + areaName));
        client.player.sendSystemMessage(Component.nullToEmpty(I18nManager.translate("message.message.color_3") + currentColor));
        client.player.sendSystemMessage(Component.nullToEmpty(I18nManager.translate("gui.prompt.color")));
        client.player.sendSystemMessage(Component.nullToEmpty(""));

        ChatColorPicker.show(client, "/areahint recolor ",
            name -> I18nManager.translate("addhint.prompt.general") + name + I18nManager.translate("gui.message.color"));

        // 取消按钮
        MutableComponent cancelButton = Component.literal(I18nManager.translate("command.error.cancel"))
            .setStyle(Style.EMPTY
                .withClickEvent(TextEventCompat.runCommand("/areahint recolor cancel"))
                .withHoverEvent(TextEventCompat.showText(Component.nullToEmpty(I18nManager.translate("gui.message.cancel_2"))))
                .withColor(ChatFormatting.RED));

        client.player.sendSystemMessage(Component.nullToEmpty(""));
        client.player.sendSystemMessage(cancelButton);
    }

    /**
     * 显示确认界面
     */
    public static void showConfirmScreen(String areaName, String oldColor, String newColor) {
        Minecraft client = Minecraft.getInstance();
        if (client.player == null) return;

        client.player.sendSystemMessage(Component.nullToEmpty(I18nManager.translate("gui.title.color.confirm.modify")));
        client.player.sendSystemMessage(Component.nullToEmpty(I18nManager.translate("gui.message.area.color.confirm")));
        client.player.sendSystemMessage(Component.nullToEmpty(""));
        client.player.sendSystemMessage(Component.nullToEmpty(I18nManager.translate("gui.message.area.name_2") + areaName));
        client.player.sendSystemMessage(Component.nullToEmpty(I18nManager.translate("gui.message.color_3") + oldColor));
        client.player.sendSystemMessage(Component.nullToEmpty(I18nManager.translate("gui.message.color_6") + newColor));
        client.player.sendSystemMessage(Component.nullToEmpty(""));

        // 显示确认和取消按钮
        MutableComponent confirmButton = Component.literal(I18nManager.translate("gui.button.general_2"))
            .setStyle(Style.EMPTY
                .withClickEvent(TextEventCompat.runCommand("/areahint recolor confirm"))
                .withHoverEvent(TextEventCompat.showText(Component.nullToEmpty(I18nManager.translate("gui.message.color.confirm.modify"))))
                .withColor(ChatFormatting.GREEN));

        MutableComponent cancelButton = Component.literal(I18nManager.translate("gui.error.general"))
            .setStyle(Style.EMPTY
                .withClickEvent(TextEventCompat.runCommand("/areahint recolor cancel"))
                .withHoverEvent(TextEventCompat.showText(Component.nullToEmpty(I18nManager.translate("gui.message.cancel.modify"))))
                .withColor(ChatFormatting.RED));

        MutableComponent buttonRow = Component.empty()
            .append(confirmButton)
            .append(Component.nullToEmpty("  "))
            .append(cancelButton);

        client.player.sendSystemMessage(buttonRow);
        client.player.sendSystemMessage(Component.nullToEmpty(I18nManager.translate("gui.prompt.confirm")));
    }

    /**
     * 显示错误消息
     */
    public static void showError(String message) {
        Minecraft client = Minecraft.getInstance();
        if (client.player != null) {
            client.player.sendSystemMessage(Component.nullToEmpty(I18nManager.translate("easyadd.error.general_2") + message));
        }
    }

    /**
     * 显示成功消息
     */
    public static void showSuccess(String message) {
        Minecraft client = Minecraft.getInstance();
        if (client.player != null) {
            client.player.sendSystemMessage(Component.nullToEmpty("§a" + message));
        }
    }
}
