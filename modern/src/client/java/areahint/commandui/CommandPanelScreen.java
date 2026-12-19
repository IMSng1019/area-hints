package areahint.commandui;

import areahint.api.internal.QuickActionLayout;
import areahint.api.internal.QuickActions;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

/**
 * 指令可视化主面板，只保留入口按钮，完整指令列表放在命令面板中。
 */
public class CommandPanelScreen extends CommandUiScreen {
    private boolean approvalVisible;
    private boolean approvalOperator;
    private int quickPage;
    private final QuickActions.Panel quickPanel = new QuickActions.Panel();
    private List<QuickActions.Entry> actions = List.of();
    private QuickActionLayout layout;

    public CommandPanelScreen() {
        super("commandui.title", null);
    }

    @Override
    protected void init() {
        this.approvalVisible = areahint.approval.ApprovalClientManager.canOpenPanel();
        this.approvalOperator = areahint.approval.ApprovalClientManager.isOperator();
        int builtIn = this.approvalVisible ? 6 : 5;
        actions = quickPanel.rebuild();
        layout = new QuickActionLayout(this.width, this.height, builtIn, actions.size(), quickPage);
        quickPage = layout.page;
        int buttonWidth = layout.width, x = layout.x, gap = layout.gap, startY = layout.startY;

        addEntryButton(x, startY, buttonWidth, "commandui.button.boundviz", "boundviz");
        this.addRenderableWidget(Button.builder(Component.literal(t("commandui.button.commands")),
            button -> areahint.util.ClientScreenCompat.setScreen(Minecraft.getInstance(), new CommandListScreen(this)))
            .bounds(x, startY + gap, buttonWidth, BUTTON_HEIGHT).build());
        addEntryButton(x, startY + gap * 2, buttonWidth, "commandui.button.language", "language");
        this.addRenderableWidget(Button.builder(Component.literal(t("commandui.button.settings")),
            button -> AreasHintSettingsBridge.open(this))
            .bounds(x, startY + gap * 3, buttonWidth, BUTTON_HEIGHT).build());
        addEntryButton(x, startY + gap * 4, buttonWidth, "commandui.button.help", "help");
        if (this.approvalVisible) {
            String label = this.approvalOperator
                ? "approval.ui.requests" : "approval.ui.replies";
            this.addRenderableWidget(Button.builder(Component.literal(t(label)),
                button -> areahint.approval.ApprovalClientManager.openList(this))
                .bounds(x, startY + gap * 5, buttonWidth, BUTTON_HEIGHT).build());
        }
        int actionY = layout.actionY, pages = layout.pages;
        for (int i = 0; i < layout.rows; i++) {
            var entry = actions.get(layout.first + i);
            var widget = Button.builder(Component.literal(entry.label), button -> entry.activate(this::onClose))
                .bounds(x, actionY + i * gap, buttonWidth, BUTTON_HEIGHT).build();
            widget.active = entry.enabled;
            this.addRenderableWidget(widget);
        }
        if (pages > 1) {
            addPageButton(x - 26, actionY, "<", (this.quickPage + pages - 1) % pages);
            addPageButton(x + buttonWidth + 6, actionY, ">", (this.quickPage + 1) % pages);
        }
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        super.extractRenderState(context, mouseX, mouseY, delta);
        int index = layout.hovered(mouseX, mouseY);
        if (index >= 0 && !actions.get(index).tooltip.isEmpty()) {
            drawWrappedTooltip(context, Component.literal(actions.get(index).tooltip), mouseX, mouseY);
        }
    }

    private void addPageButton(int x, int y, String text, int page) {
        this.addRenderableWidget(Button.builder(Component.literal(text), button -> {
            this.quickPage = page;
            this.rebuildWidgets();
        }).bounds(x, y, 20, BUTTON_HEIGHT).build());
    }

    @Override
    public void tick() {
        super.tick();
        boolean visible = areahint.approval.ApprovalClientManager.canOpenPanel();
        boolean operator = areahint.approval.ApprovalClientManager.isOperator();
        // 登录快照或身份变化只在入口显隐、申请与回复标签变化时重排，不随每条审批更新重建按钮。
        if (visible != this.approvalVisible || visible && operator != this.approvalOperator || quickPanel.tick()) {
            this.rebuildWidgets();
        }
    }

    private void addEntryButton(int x, int y, int width, String textKey, String commandId) {
        this.addRenderableWidget(Button.builder(Component.literal(t(textKey)), button -> openHandler(commandId))
            .bounds(x, y, width, BUTTON_HEIGHT).build());
    }

    private void openHandler(String commandId) {
        CommandVisualHandler handler = CommandVisualRegistry.getById(commandId);
        if (handler != null) {
            handler.open(this);
        }
    }
}
