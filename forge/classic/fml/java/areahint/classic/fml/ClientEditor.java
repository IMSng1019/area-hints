package areahint.classic.fml;

import areahint.classic.ClassicEditor;
import areahint.classic.ClassicEasyAdd;
import areahint.classic.ClassicClientSettings;
import areahint.classic.xaero.ClassicXaero;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MainWindow;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.util.text.TranslationTextComponent;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.GuiScreenEvent;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import net.minecraftforge.client.event.RenderWorldLastEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.fml.client.registry.ClientRegistry;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL11;

/** 仅在物理客户端订阅键盘、地图与世界渲染事件，跨维度或断线时清理草稿。 */
@Mod.EventBusSubscriber(modid = "areas_hint", value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class ClientEditor {
    static final ClassicEditor EDITOR = ClassicEditor.CLIENT;
    static final KeyBinding RECORD = new KeyBinding("key.areahint.unified.record", GLFW.GLFW_KEY_X, "key.category.areahint.general");
    static final KeyBinding DESCRIPTION = new KeyBinding("key.areahint.description.query", GLFW.GLFW_KEY_UNKNOWN, "key.category.areahint.general");
    private static final EditorChannel.Assembly download = new EditorChannel.Assembly();
    private static String current;
    private static Object connection;
    static boolean recording, boundaries;
    static String message = "";

    @SubscribeEvent
    public static void setup(FMLClientSetupEvent event) {
        ClientRegistry.registerKeyBinding(RECORD);
        ClientRegistry.registerKeyBinding(DESCRIPTION);
        try { ClassicClientSettings.load(Minecraft.getInstance().gameDir); }
        catch (java.io.IOException e) { org.apache.logging.log4j.LogManager.getLogger("areas_hint").warn("读取个人配置失败",e); }
        MinecraftForge.EVENT_BUS.register(new ClientEditor());
    }

    @SubscribeEvent
    public void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        updateWorld(mc);
        while (DESCRIPTION.isPressed()) if (mc.currentScreen == null && current != null) EditorChannel.toServer("book",current,"");
        boolean pressed = false;
        while (RECORD.isPressed()) pressed = true;
        if (mc.player != null && current != null && current.equals(EDITOR.dimension()) && mc.currentScreen == null) {
            if (RECORD.isKeyDown()) {
                if (++held == 10) {
                    if (recording) mc.displayGuiScreen(new EditorScreen());
                    else mc.displayGuiScreen(new CommandMenu());
                }
            } else if ((pressed || held > 0) && held < 10) {
                if (recording) {
                    EDITOR.record(ClientPlatform.x(mc), ClientPlatform.z(mc));
                    ClassicEasyAdd.recordHeight(ClientPlatform.y(mc));
                    notify("easyadd.message.coordinate.record");
                } else EditorChannel.toServer("record",current,"");
            }
        }
        if (!RECORD.isKeyDown() || mc.currentScreen != null) held = 0;
    }

    private int held;

    @SubscribeEvent
    public void mapKey(GuiScreenEvent.KeyboardKeyPressedEvent.Pre event) {
        if (current != null && current.equals(EDITOR.dimension()) && ClassicXaero.isWorldMap(event.getGui())
                && RECORD.matchesKey(event.getKeyCode(),event.getScanCode())) {
            open(false);
            event.setCanceled(true);
        } else if (event.getGui() == ClientPresentation.description && (RECORD.matchesKey(event.getKeyCode(),event.getScanCode())
                || DESCRIPTION.matchesKey(event.getKeyCode(),event.getScanCode()))) {
            Minecraft.getInstance().displayGuiScreen(null);
            ClientPresentation.description=null;
            event.setCanceled(true);
        }
    }

    static void notifyRecording() {
        String key = ClientPlatform.recordName();
        String hint = ClientPresentation.label("commandui.easyadd.record.action_hint").replace("{0}", key);
        Minecraft.getInstance().ingameGUI.getChatGUI().printChatMessage(new net.minecraft.util.text.StringTextComponent(hint));
    }

    private static void updateWorld(Minecraft mc) {
        String dim = mc.player == null || mc.world == null ? null : ClientPlatform.dimension(mc);
        if (java.util.Objects.equals(dim, current) && connection == mc.getConnection()) return;
        if (connection != mc.getConnection()) boundaries = false;
        connection = mc.getConnection();
        current = dim;
        recording = false;
        ClassicEasyAdd.reset();
        ClientPresentation.clear();
        message = "";
        download.clear();
        EDITOR.reset();
        if (mc.currentScreen instanceof BaseEditorScreen) mc.displayGuiScreen(null);
        if (dim != null && connection != null) EditorChannel.toServer(EditorChannel.SYNC, dim, "");
    }

    static void receive(EditorChannel.Part part) {
        Minecraft mc = Minecraft.getInstance();
        updateWorld(mc);
        if (!part.dimension.equals(current)) return;
        String value = download.read(part);
        if (value == null) return;
        switch (part.action) {
            case "hint": ClientPresentation.hint(value); break;
            case "clear": ClientPresentation.clear(); break;
            case "book": ClientPresentation.book(value); break;
            case "debug":
                org.apache.logging.log4j.LogManager.getLogger("areas_hint").info("[debug] {}",value);
                mc.ingameGUI.getChatGUI().printChatMessage(new net.minecraft.util.text.StringTextComponent(value));
                break;
            case "notice": notify(value); break;
            case "config":
                ClientPresentation.configure(value);
                break;
            case "easyargs":
                easyArgs(value);
                break;
            case EditorChannel.SYNC:
                boolean first = !current.equals(EDITOR.dimension());
                EDITOR.load(current, value);
                if (first) ClientPresentation.sendFrequency();
                break;
            case "descriptions": EDITOR.loadDescriptions(value); break;
            case "submitted": case EditorChannel.SAVED:
                recording = false;
                message = "";
                if (mc.currentScreen instanceof BaseEditorScreen) mc.displayGuiScreen(null);
                notify("submitted".equals(part.action) ? "vizedit.message.submitted" : "vizedit.message.saved");
                if ("submitted".equals(part.action)) mc.ingameGUI.getChatGUI().printChatMessage(new net.minecraft.util.text.StringTextComponent(value));
                break;
            case EditorChannel.ERROR:
                message = value;
                notify(value);
                break;
            case "boundviz":
                boundaries = !boundaries;
                notify(boundaries ? "boundviz.message.boundary.visualization_2" : "boundviz.message.boundary.visualization");
                break;
            case "easyadd": case "vizedit":
                if (current.equals(EDITOR.dimension())) open("easyadd".equals(part.action));
                break;
            default: break;
        }
    }

    private static void easyArgs(String value) {
        Minecraft mc = Minecraft.getInstance();
        String[] words = value.trim().split("\\s+");
        try {
            String action = ClassicEasyAdd.apply(EDITOR,java.util.Arrays.copyOfRange(words,1,words.length),ClientPlatform.y(mc));
            recording = "record".equals(action);
            if (recording || "cancel".equals(action)) {
                mc.displayGuiScreen(null);
                if (recording) notifyRecording();
            } else if ("save".equals(action)) {
                if (!EditorChannel.toServer(EditorChannel.SAVE,current,EDITOR.request())) notify("vizedit.error.size");
            } else {
                EditorScreen screen = new EditorScreen();
                if ("properties".equals(action)) screen.showProperties();
                mc.displayGuiScreen(screen);
            }
        } catch (IllegalArgumentException invalid) { notify(invalid.getMessage()); }
    }

    private static void open(boolean create) {
        if (!recording) {
            String selected = !create && !EDITOR.areas().isEmpty() ? EDITOR.areas().get(0).get("name").getAsString() : null;
            EDITOR.select(selected);
        }
        recording = false;
        message = "";
        Minecraft.getInstance().displayGuiScreen(new EditorScreen());
    }

    static void notify(String key) {
        Minecraft.getInstance().ingameGUI.getChatGUI().printChatMessage(new net.minecraft.util.text.StringTextComponent(ClientPresentation.label(key)));
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void map(GuiScreenEvent.DrawScreenEvent.Post event) {
        MainWindow window = ClientPlatform.window(Minecraft.getInstance());
        ClassicXaero.world(event.getGui(), window.getScaledWidth(), window.getScaledHeight(), (int) window.getGuiScaleFactor(),
                event.getMouseX(),event.getMouseY(),new ClassicXaero.Text() {
                    public int width(String value) { return Minecraft.getInstance().fontRenderer.getStringWidth(value); }
                    public String translate(String key) { return ClientPresentation.label(key); }
                    public void draw(String text,int x,int y,int color) { ClientPlatform.mapText(event,text,x,y,color); }
                });
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void minimap(RenderGameOverlayEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (event.getType() != RenderGameOverlayEvent.ElementType.ALL || mc.player == null
                || mc.currentScreen != null || mc.gameSettings.hideGUI) return;
        float t = event.getPartialTicks();
        MainWindow window = ClientPlatform.window(mc);
        ClientPresentation.render(mc,event,window,recording);
        double x = mc.player.lastTickPosX + (ClientPlatform.x(mc) - mc.player.lastTickPosX) * t;
        double z = mc.player.lastTickPosZ + (ClientPlatform.z(mc) - mc.player.lastTickPosZ) * t;
        float yaw = mc.player.prevRotationYaw + (mc.player.rotationYaw - mc.player.prevRotationYaw) * t;
        ClassicXaero.minimap(window.getScaledWidth(), window.getScaledHeight(), (int) window.getGuiScaleFactor(), x, z, yaw, t);
    }

    @SubscribeEvent
    public void world(RenderWorldLastEvent event) {
        if (!boundaries && !recording) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || current == null || !current.equals(EDITOR.dimension())) return;
        GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_LINE_BIT | GL11.GL_CURRENT_BIT | GL11.GL_DEPTH_BUFFER_BIT);
        GL11.glPushMatrix();
        try {
            ClientPlatform.worldMatrix(mc, event);
            GL11.glDisable(GL11.GL_TEXTURE_2D);
            GL11.glDisable(GL11.GL_LIGHTING);
            GL11.glDepthMask(false);
            GL11.glLineWidth(2f);
            if (boundaries) for (JsonObject area : EDITOR.areas()) outline(area, ClientPlatform.y(mc));
            if (recording) outline(EDITOR.draft(), ClientPlatform.y(mc));
        } finally {
            GL11.glPopMatrix();
            GL11.glPopAttrib();
        }
    }

    private static void outline(JsonObject area, double y) {
        JsonArray vertices = area.getAsJsonArray("vertices");
        if (vertices == null || vertices.size() < 2) return;
        int color = 0x55ffff;
        if (area.has("color") && area.get("color").isJsonPrimitive()) {
            try { color = Integer.parseInt(area.get("color").getAsString().replace("#", ""), 16); }
            catch (NumberFormatException ignored) { /* 旧文件允许颜色缺省。 */ }
        }
        GL11.glColor3ub((byte)(color >> 16), (byte)(color >> 8), (byte)color);
        JsonObject altitude = area.has("altitude") && area.get("altitude").isJsonObject() ? area.getAsJsonObject("altitude") : null;
        double bottom = height(altitude, "min", 0);
        double top = height(altitude, "max", 256);
        GL11.glBegin(GL11.GL_LINES);
        try {
            for (int i = 0; i < vertices.size(); i++) {
                JsonObject a = vertices.get(i).getAsJsonObject();
                JsonObject b = vertices.get((i + 1) % vertices.size()).getAsJsonObject();
                double x = a.get("x").getAsDouble(), z = a.get("z").getAsDouble();
                double bx = b.get("x").getAsDouble(), bz = b.get("z").getAsDouble();
                GL11.glVertex3d(x,bottom,z); GL11.glVertex3d(bx,bottom,bz);
                GL11.glVertex3d(x,top,z); GL11.glVertex3d(bx,top,bz);
                GL11.glVertex3d(x,bottom,z); GL11.glVertex3d(x,top,z);
                double slice = Math.min(top, Math.max(bottom,y));
                GL11.glVertex3d(x,slice,z); GL11.glVertex3d(bx,slice,bz);
            }
        } finally { GL11.glEnd(); }
    }

    private static double height(JsonObject altitude, String key, double fallback) {
        return altitude == null || !altitude.has(key) || !altitude.get(key).isJsonPrimitive()
                ? fallback : altitude.get(key).getAsDouble();
    }
}
