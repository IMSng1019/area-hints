package areahint.util;

import areahint.i18n.I18nManager;
import areahint.render.FlashColorHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;

import java.util.function.UnaryOperator;

// 聊天按钮与可视化向导共用预设，点击时传递原始色号或模式名。
public final class ChatColorPicker {
    private ChatColorPicker() {
    }

    public static void show(Minecraft client, String commandRoot, UnaryOperator<String> hoverText) {
        showRows(client, commandRoot, hoverText, false);
        client.player.sendSystemMessage(Component.empty());
        client.player.sendSystemMessage(Component.literal(I18nManager.translate("gui.message.general_4")));
        showRows(client, commandRoot, hoverText, true);
    }

    private static void showRows(Minecraft client, String commandRoot, UnaryOperator<String> hoverText,
                                 boolean animated) {
        // 动态色的名称较长，每行只排两个按钮。
        int columns = animated ? 2 : 4;
        MutableComponent row = Component.empty();
        int count = 0;
        for (ColorUtil.Preset preset : ColorUtil.PRESETS) {
            if (ColorUtil.isFlashColor(preset.value()) != animated) continue;
            if (count > 0) row.append(Component.literal("  "));
            String name = I18nManager.translate("commandui.easyadd.color." + preset.key());
            Style action = Style.EMPTY
                .withClickEvent(TextEventCompat.runCommand(commandRoot + "color " + preset.value()))
                .withHoverEvent(TextEventCompat.showText(Component.literal(hoverText.apply(name))));
            row.append(button("[" + name + "]", preset, action));
            if (++count == columns) {
                client.player.sendSystemMessage(row);
                row = Component.empty();
                count = 0;
            }
        }
        if (count > 0) client.player.sendSystemMessage(row);
    }

    private static MutableComponent button(String label, ColorUtil.Preset preset, Style action) {
        // 聊天消息只发送一次，整体模式取明亮的一帧，单字模式展示同一帧内各字的颜色。
        String value = preset.value();
        if (!FlashColorHelper.isPerCharMode(value)) {
            int rgb = ColorUtil.isFlashColor(value) ? FlashColorHelper.getWholeColor(value, 1500L) : preset.rgb();
            return Component.literal(label).setStyle(action.withColor(TextColor.fromRgb(rgb)));
        }
        MutableComponent button = Component.empty();
        int[] codePoints = label.codePoints().toArray();
        for (int i = 0; i < codePoints.length; i++) {
            int rgb = FlashColorHelper.getCharColor(value, 500L, i);
            button.append(Component.literal(Character.toString(codePoints[i]))
                .setStyle(action.withColor(TextColor.fromRgb(rgb))));
        }
        return button;
    }
}
