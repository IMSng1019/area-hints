package areahint.easyadd;

import areahint.commandui.CommandWizardScreen;
import areahint.data.AreaData;
import areahint.i18n.I18nManager;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * EasyAdd 图形确认页，展示即将保存的域名 JSON 关键字段。
 */
public class EasyAddConfirmScreen extends CommandWizardScreen {
    private final List<String> summaryLines;
    private int firstLine;

    public EasyAddConfirmScreen(Screen parent, AreaData areaData) {
        super(EasyAddManager.getInstance().titleKey("confirm"), parent, () -> EasyAddManager.getInstance().cancelEasyAdd());
        this.summaryLines = buildSummary(areaData);
    }

    @Override
    protected void init() {
        int y = this.height - FOOTER_Y_OFFSET;
        int buttonWidth = 90;
        int totalWidth = buttonWidth * 2 + 4;
        int x = (this.width - totalWidth) / 2;
        this.addRenderableWidget(Button.builder(Component.literal(t("commandui.button.save")), button -> {
            // 发送失败时保留确认页和取消回调，允许玩家重试保存或主动放弃本次创建。
            if (!EasyAddManager.getInstance().confirmSave()) {
                return;
            }
            markFlowHandled();
            if (this.minecraft != null) {
                areahint.util.ClientScreenCompat.setScreen(this.minecraft, null);
            }
        }).bounds(x, y, buttonWidth, BUTTON_HEIGHT).build());
        this.addRenderableWidget(Button.builder(Component.literal(t("commandui.button.cancel")), button -> cancelAndCloseToGame())
            .bounds(x + buttonWidth + 4, y, buttonWidth, BUTTON_HEIGHT).build());
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        super.extractRenderState(context, mouseX, mouseY, delta);
        int contentWidth = Math.min(560, this.width - 40);
        int x = (this.width - contentWidth) / 2;
        int y = 34;
        drawTrimmed(context, Component.literal(I18nManager.translate("commandui.easyadd.confirm.prompt")),
            x, y, contentWidth, 0xFFFFFF);
        y += 18;

        int visible = visibleLines();
        firstLine = Math.min(firstLine, Math.max(0, summaryLines.size() - visible));
        for (int row = 0; row < visible && firstLine + row < summaryLines.size(); row++) {
            Component text = Component.literal(summaryLines.get(firstLine + row));
            drawTrimmed(context, text, x, y + row * 12, contentWidth, 0xAAAAAA);
            if (mouseX >= x && mouseX < x + contentWidth && mouseY >= y + row * 12 && mouseY < y + row * 12 + 12
                    && this.font.width(text) > contentWidth) {
                drawWrappedTooltip(context, text, mouseX, mouseY);
            }
        }
        if (visible < summaryLines.size()) {
            int track = visible * 12;
            int thumb = Math.max(4, track * visible / summaryLines.size());
            int top = y + (track - thumb) * firstLine / (summaryLines.size() - visible);
            context.fill(x + contentWidth + 2, y, x + contentWidth + 4, y + track, 0x66555555);
            context.fill(x + contentWidth + 2, top, x + contentWidth + 4, top + thumb, 0xFFAAAAAA);
        }
    }

    private int visibleLines() {
        return Math.max(1, (height - FOOTER_Y_OFFSET - 56) / 12);
    }

    // 边界随剪裁可能新增许多交点，所有顶点都可以滚动核对。
    private boolean scrollSummary(double amount) {
        int maximum = Math.max(0, summaryLines.size() - visibleLines());
        firstLine = Math.max(0, Math.min(maximum, firstLine - (int) Math.signum(amount) * 3));
        return maximum > 0;
    }

    @Override public boolean mouseScrolled(double x, double y, double horizontal, double vertical) { return scrollSummary(vertical); }

    private static List<String> buildSummary(AreaData areaData) {
        List<String> lines = new ArrayList<>();
        lines.add("name: " + nullText(areaData.getName()));
        lines.add("surfacename: " + nullText(areaData.getSurfacename()));
        lines.add("level: " + areaData.getLevel());
        lines.add("base-name: " + nullText(areaData.getBaseName()));
        lines.add("signature: " + nullText(areaData.getSignature()));
        lines.add("color: " + nullText(areaData.getColor()));
        lines.add("altitude: " + altitude(areaData.getAltitude()));
        lines.add("second-vertices: " + vertices(areaData.getSecondVertices()));
        List<AreaData.Vertex> fitted = areaData.getVertices();
        lines.add(I18nManager.translate("commandui.add.confirm.vertices", fitted.size()));
        for (int i = 0; i < fitted.size(); i++) {
            lines.add("[" + (i + 1) + "] " + vertex(fitted.get(i)));
        }
        return lines;
    }

    static String vertices(List<AreaData.Vertex> vertices) {
        if (vertices == null || vertices.isEmpty()) {
            return "[]";
        }
        List<String> values = new ArrayList<>();
        for (AreaData.Vertex vertex : vertices) {
            values.add(vertex(vertex));
        }
        return "[" + String.join(",", values) + "]";
    }

    private static String vertex(AreaData.Vertex point) {
        return "{x:" + trim(point.getX()) + ",z:" + trim(point.getZ()) + "}";
    }

    private static String altitude(AreaData.AltitudeData altitude) {
        if (altitude == null) {
            return "null";
        }
        return "{max:" + nullText(altitude.getMax()) + ",min:" + nullText(altitude.getMin()) + "}";
    }

    private static String nullText(Object value) {
        return value == null ? "null" : value.toString();
    }

    private static String trim(double value) {
        if (value == Math.rint(value)) {
            return String.valueOf((long) value);
        }
        return String.valueOf(value);
    }
}
