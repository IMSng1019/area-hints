package areahint.classic;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.client.resources.I18n;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.GL11;

/** 1.7–1.12 的 GuiScreen 共用同一坐标网格、域名选择器和属性表单。 */
public final class LegacyEditorScreen extends GuiScreen implements ClassicCanvas.Painter {
    private enum Page { GRID, AREAS, PROPERTIES, CONFIRM_DELETE }
    private static final String[] KEYS = {"name", "surfacename", "color", "level", "base-name", "min", "max", "subtitle", "subtitlecolor", "description"};
    private static final String[] LABELS = {"vizedit.ui.name", "vizedit.ui.surface", "vizedit.ui.color", "vizedit.ui.level",
            "vizedit.ui.parent", "vizedit.ui.min", "vizedit.ui.max", "vizedit.properties.subtitle", "vizedit.properties.subtitle_color", "vizedit.properties.description"};
    private final ClassicEditor model = ClassicEditor.CLIENT;
    private final ClassicCanvas canvas;
    private final List<GuiTextField> fields = new ArrayList<>();
    private final String[] initial = new String[KEYS.length];
    private Page page;
    private int firstRow, dragX, dragY;
    private boolean invalid;
    private boolean drawing;

    LegacyEditorScreen(boolean select) {
        page = select ? Page.AREAS : Page.GRID;
        canvas = new ClassicCanvas(LegacyClientEvents.player().posX, LegacyClientEvents.player().posZ);
        if (vertices().size() > 0) canvas.fit(vertices());
    }

    private JsonArray vertices() { return model.draft().getAsJsonArray("vertices"); }

    @Override
    public void initGui() {
        if (page == Page.PROPERTIES) buildFields();
    }

    private void buildFields() {
        fields.clear();
        for (int i = 0; i < KEYS.length; i++) {
            GuiTextField field = LegacyClientEvents.field(i, fieldX(i), fieldY(i), width / 2 - 14);
            field.setMaxStringLength(i==9 ? 32767 : 256);
            JsonElement value;
            if (i == 5 || i == 6) {
                JsonElement altitude = model.draft().get("altitude");
                value = altitude != null && altitude.isJsonObject() ? altitude.getAsJsonObject().get(KEYS[i]) : null;
            } else value = model.draft().get(KEYS[i]);
            initial[i] = value == null || value.isJsonNull() ? "" : value.getAsString();
            if (i==9) initial[i] = model.description().replace("\n","/n");
            field.setText(initial[i]);
            fields.add(field);
        }
        fields.get(0).setFocused(true);
    }

    private int fieldX(int i) { return 7 + (i % 2) * (width / 2); }
    private int fieldY(int i) { return 32 + (i / 2) * Math.min(33, Math.max(24, (height - 59) / 5)); }

    private boolean applyFields() {
        try {
            int level = Integer.parseInt(value(3));
            if (level < 1 || value(0).isEmpty() || (changed(2) && !value(2).matches("#[a-fA-F0-9]{6}|FLASH_(BW|RAINBOW)_(ALL|CHAR)")))
                throw new IllegalArgumentException();
            JsonObject altitude = new JsonObject();
            for (int i = 5; i <= 6; i++) {
                if (!value(i).isEmpty()) {
                    double height = Double.parseDouble(value(i));
                    if (!Double.isFinite(height)) throw new IllegalArgumentException();
                    altitude.addProperty(KEYS[i], height);
                }
            }
            if (altitude.has("min") && altitude.has("max") && altitude.get("min").getAsDouble() > altitude.get("max").getAsDouble())
                throw new IllegalArgumentException();
            JsonObject draft = model.draft();
            if (changed(0)) draft.addProperty("name", value(0));
            if (changed(2)) draft.addProperty("color", value(2));
            if (changed(3)) draft.addProperty("level", level);
            if (changed(5) || changed(6)) draft.add("altitude", altitude);
            for (int i : new int[]{1, 4, 7, 8}) {
                if (!changed(i)) continue;
                if (value(i).isEmpty()) draft.remove(KEYS[i]);
                else draft.addProperty(KEYS[i], value(i));
            }
            if (changed(9)) model.setDescription(value(9).replace("/n","\n"));
            invalid = false;
            return true;
        } catch (IllegalArgumentException e) {
            invalid = true;
            return false;
        }
    }

    private String value(int i) { return fields.get(i).getText().trim(); }
    private boolean changed(int i) { return !initial[i].equals(value(i)); }
    private static String tr(String key) { return LegacyPersonal.tr(key); }

    void properties() {
        page = Page.PROPERTIES;
        buildFields();
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        drawBackground(0);
        text(tr("vizedit.ui.title"), 7, 5, 0xfff6f6ef);
        int wheel = Mouse.getDWheel();
        if (page == Page.GRID) {
            if (wheel != 0) canvas.zoom(wheel, mouseX, mouseY);
            canvas.draw(this, 5, 57, width - 5, height - 25, model.areas(), vertices());
            row(15, mouseX, mouseY, "vizedit.ui.new", "vizedit.ui.search", "vizedit.ui.properties", "vizedit.ui.delete");
            row(35, mouseX, mouseY, canvas.toolKey(), "vizedit.ui.undo", "vizedit.ui.redo");
            if (!canvas.errorKey().isEmpty()) text(tr(canvas.errorKey()), 8, height - 36, 0xffffad63);
            row(height - 22, mouseX, mouseY, "commandui.easyadd.record.title", "vizedit.ui.save", "vizedit.ui.close");
        } else if (page == Page.AREAS) {
            firstRow = Math.max(0, Math.min(Math.max(0, model.areas().size() - rows()), firstRow - Integer.signum(wheel)));
            row(15, mouseX, mouseY, "vizedit.ui.new", "vizedit.ui.back");
            for (int i = 0; i < rows() && firstRow + i < model.areas().size(); i++) {
                JsonObject area = model.areas().get(firstRow + i);
                button(6, 37 + i * 19, width - 12, area.get("name").getAsString(), mouseX, mouseY);
            }
        } else if (page==Page.CONFIRM_DELETE) {
            text(tr("vizedit.ui.operation.delete") + "  " + model.draft().get("name").getAsString(), 8, 35, 0xffffae73);
            row(height-22,mouseX,mouseY,"vizedit.ui.confirm","vizedit.ui.back");
        } else {
            for (int i = 0; i < fields.size(); i++) {
                text(tr(LABELS[i]), fieldX(i), fieldY(i) - 10, 0xffeeeeee);
                fields.get(i).drawTextBox();
            }
            row(height - 22, mouseX, mouseY, "vizedit.ui.confirm", "vizedit.ui.back");
        }
        if (invalid || LegacyEditorClient.busy) {
            String label = tr(invalid ? "vizedit.client.invalid_fields" : "vizedit.ui.busy");
            text(label, 7, height - 34, 0xffffff70);
        }
    }

    private int rows() { return Math.max(1, (height - 40) / 19); }

    private void row(int y, int mx, int my, String... labels) {
        int step = (width - 10) / labels.length;
        for (int i = 0; i < labels.length; i++) button(5 + i * step, y, step - 2, tr(labels[i]), mx, my);
    }

    private void button(int x, int y, int w, String label, int mx, int my) {
        boolean over = mx >= x && mx < x + w && my >= y && my < y + 18;
        fill(x, y, x + w, y + 18, over ? 0xff62777d : 0xff414e55);
        String clipped = LegacyClientEvents.font().trimStringToWidth(label, Math.max(w - 6, 1));
        text(clipped, x + (w - LegacyClientEvents.font().getStringWidth(clipped)) / 2, y + 5, 0xffffffff);
    }

    private int slot(int x, int n) { return x < 5 || x >= width - 5 ? -1 : Math.min(n - 1, (x - 5) / Math.max(1, (width - 10) / n)); }

    @Override
    protected void mouseClicked(int x, int y, int button) {
        if (LegacyEditorClient.busy) return;
        dragX = x;
        dragY = y;
        if (page==Page.CONFIRM_DELETE) {
            if (button==0 && y>=height-22) {
                if (slot(x,2)==0) LegacyEditorClient.save(model.requestDelete());
                else page=Page.GRID;
            }
        } else if (page == Page.PROPERTIES) {
            for (GuiTextField field : fields) field.mouseClicked(x, y, button);
            if (button == 0 && y >= height - 22 && (slot(x, 2) == 1 || applyFields())) {
                invalid = false;
                page = Page.GRID;
            }
        } else if (page == Page.AREAS && button == 0) {
            if (y >= 15 && y <= 33) {
                if (slot(x, 2) == 0) {
                    model.select(null);
                    canvas.forgetHistory();
                }
                page = Page.GRID;
            } else if (y >= 37 && (y - 37) / 19 < rows()) {
                int i = firstRow + (y - 37) / 19;
                if (i < model.areas().size()) {
                    model.select(model.areas().get(i).get("name").getAsString());
                    canvas.forgetHistory();
                    canvas.fit(vertices());
                    page = Page.GRID;
                }
            }
        } else if (page == Page.GRID) {
            if (button == 0 && y >= 15 && y <= 33) {
                switch (slot(x, 4)) {
                    case 0: model.select(null); canvas.forgetHistory(); break;
                    case 1: page = Page.AREAS; break;
                    case 2: page = Page.PROPERTIES; buildFields(); break;
                    case 3:
                        if (!model.draft().get("name").getAsString().isEmpty()) page=Page.CONFIRM_DELETE;
                        break;
                    default: break;
                }
            } else if (button == 0 && y >= 35 && y <= 53) {
                switch (slot(x, 3)) {
                    case 0: canvas.nextTool(); break;
                    case 1: canvas.undo(vertices()); break;
                    case 2: canvas.redo(vertices()); break;
                    default: break;
                }
            } else if (button == 0 && y >= height - 22) {
                switch (slot(x, 3)) {
                    case 0: LegacyEditorClient.recordOutside(); break;
                    case 1:
                        if (model.draft().get("name").getAsString().trim().isEmpty()) {
                            page = Page.PROPERTIES;
                            buildFields();
                        } else if (vertices().size() < 3) {
                            LegacyClientEvents.status("easyadd.error.record");
                        } else LegacyEditorClient.save();
                        break;
                    case 2: LegacyEditorClient.close(); break;
                    default: break;
                }
            } else if ((button == 0 || button == 1) && !Keyboard.isKeyDown(Keyboard.KEY_SPACE)) {
                drawing = true;
                canvas.press(vertices(), x, y, button == 1);
            }
        }
    }

    @Override
    protected void mouseClickMove(int x, int y, int button, long elapsed) {
        if (page == Page.GRID && (button == 2 || Keyboard.isKeyDown(Keyboard.KEY_SPACE))) canvas.pan(x - dragX, y - dragY);
        else if (drawing) canvas.drag(x, y);
        dragX = x;
        dragY = y;
    }

    @Override
    protected void mouseReleased(int x, int y, int button) {
        if (drawing) canvas.release(vertices(), x, y);
        drawing = false;
    }

    @Override
    protected void keyTyped(char c, int key) {
        if (key == Keyboard.KEY_ESCAPE) {
            if (page == Page.GRID) LegacyEditorClient.close();
            else page = Page.GRID;
        } else if (page == Page.PROPERTIES) {
            for (GuiTextField field : fields) field.textboxKeyTyped(c, key);
        } else if (page == Page.GRID && isCtrlKeyDown()) {
            if (key == Keyboard.KEY_Z) canvas.undo(vertices());
            if (key == Keyboard.KEY_Y) canvas.redo(vertices());
        }
    }

    @Override public boolean doesGuiPauseGame() { return false; }
    @Override public void fill(int l, int t, int r, int b, int color) { drawRect(l, t, r, b, color); }
    @Override public void text(String s, int x, int y, int color) { LegacyClientEvents.font().drawStringWithShadow(s, x, y, color); }

    @Override
    public void line(int x, int y, int endX, int endY, int color) {
        GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_CURRENT_BIT);
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        GL11.glColor3f(((color >> 16) & 255) / 255f, ((color >> 8) & 255) / 255f, (color & 255) / 255f);
        GL11.glBegin(GL11.GL_LINES);
        GL11.glVertex2i(x, y);
        GL11.glVertex2i(endX, endY);
        GL11.glEnd();
        GL11.glPopAttrib();
    }
}
