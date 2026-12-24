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
    private static long retrySync;
    static boolean recording, boundaries;
    static String message = "";
    static boolean busy;
    private static long submitted;

    @SubscribeEvent
    public static void setup(FMLClientSetupEvent event) {
        net.minecraftforge.fml.ModLoadingContext.get().registerExtensionPoint(net.minecraftforge.fml.ExtensionPoint.CONFIGGUIFACTORY,
                () -> (mc,parent) -> new CommandMenu(parent,"settings",null));
        ClientRegistry.registerKeyBinding(RECORD);
        ClientRegistry.registerKeyBinding(DESCRIPTION);
        try { ClassicClientSettings.load(Minecraft.getInstance().gameDir); }
        catch (java.io.IOException e) { org.apache.logging.log4j.LogManager.getLogger("areas_hint").warn("读取个人配置失败",e); }
        ClientPresentation.setupAudio();
        ClientPresentation.applySettings();
        MinecraftForge.EVENT_BUS.register(new ClientEditor());
    }

    @SubscribeEvent
    public void reloadAudio(net.minecraftforge.client.event.sound.SoundLoadEvent event) {
        ClientPresentation.HUD.reloadSound();
    }

    @SubscribeEvent
    public void localChat(net.minecraftforge.client.event.ClientChatEvent event) {
        if (ClientPresentation.localCommand(event.getMessage()) || ClientPresentation.personalInput(event.getMessage())) event.setCanceled(true);
    }

    @SubscribeEvent
    public void localize(net.minecraftforge.client.event.ClientChatReceivedEvent event) {
        net.minecraft.util.text.ITextComponent original=event.getMessage();
        if (!(original instanceof net.minecraft.util.text.TranslationTextComponent)) return;
        net.minecraft.util.text.TranslationTextComponent message=(net.minecraft.util.text.TranslationTextComponent)original;
        String key=message.getKey();
        if (areahint.classic.ClassicLanguage.lookup("en_us",key)==null) return;
        String template=areahint.classic.ClassicClientSettings.translate(key);
        if (template==null) return;
        Object[] args=message.getFormatArgs().clone();
        for (int i=0;i<args.length;i++) if (args[i] instanceof net.minecraft.util.text.ITextComponent) args[i]=((net.minecraft.util.text.ITextComponent)args[i]).getString();
        net.minecraft.util.text.StringTextComponent text=new net.minecraft.util.text.StringTextComponent(areahint.classic.ClassicLanguage.format(template,args));
        text.setStyle(original.getStyle());
        for (Object sibling : original.getSiblings()) text.appendSibling((net.minecraft.util.text.ITextComponent)sibling);
        event.setMessage(text);
    }

    @SubscribeEvent
    public void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        updateWorld(mc);
        if (busy && System.nanoTime()-submitted > 30_000_000_000L) { busy = false; message = "vizedit.client.timeout"; }
        if (current!=null && (EDITOR.dimension()==null || ClientPresentation.local()) && ClientPlatform.peer(mc) && System.nanoTime()-retrySync>=0) {
            EditorChannel.toServer(EditorChannel.SYNC,current,"");
            retrySync=System.nanoTime()+5_000_000_000L;
        }
        ClientPresentation.tick(mc,current);
        while (DESCRIPTION.isPressed()) if (mc.currentScreen==null && !recording && current!=null && !ClientPresentation.localCommand("/areahint description"))
            EditorChannel.toServer("book",current,"");
        boolean pressed = false;
        while (RECORD.isPressed()) pressed = true;
        if (mc.player != null && current != null && current.equals(EDITOR.dimension()) && mc.currentScreen == null) {
            if (RECORD.isKeyDown()) {
                if (++held == 10) {
                    if (recording && ClassicEasyAdd.step() == ClassicEasyAdd.Step.RECORD) mc.displayGuiScreen(new EasyAddScreen());
                    else if (recording) mc.displayGuiScreen(new EditorScreen());
                    else mc.displayGuiScreen(new CommandMenu());
                }
            } else if ((pressed || held > 0) && held < 10) {
                if (recording) {
                    if (ClassicEasyAdd.isCrosshair()) {
                        int[] point = ClientPlatform.crosshair(mc);
                        if (point == null) notify("crosshairadd.miss");
                        else {
                            ClassicEasyAdd.recordBlock(EDITOR, point[0], point[1], point[2]);
                            notify("easyadd.message.coordinate.record");
                        }
                    } else {
                        if (ClassicEasyAdd.step() == ClassicEasyAdd.Step.RECORD)
                            ClassicEasyAdd.recordBlock(EDITOR,ClientPlatform.x(mc),ClientPlatform.y(mc),ClientPlatform.z(mc));
                        else EDITOR.record(ClientPlatform.x(mc),ClientPlatform.z(mc));
                        notify("easyadd.message.coordinate.record");
                    }
                } else if (ClientPresentation.local()) {
                    if (!ClientPresentation.LOCAL.record(ClientPlatform.x(mc),ClientPlatform.z(mc)))
                        ClientPresentation.localCommand("/areahint description");
                } else if (EditorChannel.toServer("record",current,"")) {
                    areahint.classic.ClassicRecording.point(ClientPlatform.x(mc),ClientPlatform.z(mc));
                }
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

    @SubscribeEvent
    public void mapRelease(GuiScreenEvent.MouseReleasedEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        double scale = ClientPlatform.window(mc).getGuiScaleFactor();
        java.util.List<String> hits = ClassicXaero.release(event.getGui(),event.getButton(),event.getMouseX()*scale,event.getMouseY()*scale);
        if (!hits.isEmpty()) {
            event.setCanceled(true);
            mc.displayGuiScreen(new CommandMenu(event.getGui(),hits));
        }
    }

    static void notifyRecording() {
        String key = ClientPlatform.recordName();
        String hint = ClientPresentation.label(ClassicEasyAdd.hintKey()).replace("{0}", key);
        Minecraft.getInstance().ingameGUI.getChatGUI().printChatMessage(new net.minecraft.util.text.StringTextComponent(hint));
    }

    private static void updateWorld(Minecraft mc) {
        String dim = mc.player == null || mc.world == null ? null : ClientPlatform.dimension(mc);
        if (java.util.Objects.equals(dim, current) && connection == mc.getConnection()) return;
        if (connection != mc.getConnection()) {
            boundaries = ClassicClientSettings.get().isBoundVizEnabled();
            areahint.classic.ClassicMenuFlow.clearPreview();
            ClientPresentation.HUD.clear();
        } else ClientPresentation.HUD.leaveDimension();
        connection = mc.getConnection();
        ClientPresentation.API.connection(connection);
        current = dim;
        recording = false;
        ClassicEasyAdd.reset();
        areahint.classic.ClassicRecording.end();
        busy = false;
        ClientPresentation.reset();
        message = "";
        download.clear();
        EDITOR.reset();
        if (mc.currentScreen instanceof BaseEditorScreen || mc.currentScreen instanceof BaseEasyAddScreen
                || mc.currentScreen instanceof CommandMenu) mc.displayGuiScreen(null);
        retrySync=System.nanoTime();
    }

    static void receive(net.minecraft.network.NetworkManager source,EditorChannel.Part part) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.getConnection()==null || mc.getConnection().getNetworkManager()!=source) return;
        updateWorld(mc);
        if (!part.dimension.equals(current)) return;
        String value = download.read(part);
        if (value == null) return;
        // 首个真实模组包即结束本地会话，绝不把个人草稿送到服务器。
        if (ClientPresentation.local()) {
            leavePersonal();
            ClientPresentation.reset();
        }
        switch (part.action) {
            case "menu":
                mc.displayGuiScreen(new CommandMenu());
                break;
            case "menu_text":
                mc.displayGuiScreen(new CommandMenu(value));
                break;
            case "menu_reply":
                if (mc.currentScreen instanceof CommandMenu) ((CommandMenu)mc.currentScreen).receive(value);
                break;
            case "hint": ClientPresentation.hint(value); break;
            case "policy": ClientPresentation.policy(value); break;
            case "enabled": ClientPresentation.setEnabled(Boolean.parseBoolean(value)); break;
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
                try {
                    EDITOR.load(current, value);
                } catch (RuntimeException invalid) {
                    notify("vizedit.client.invalid_data");
                    break;
                }
                ClientPresentation.CACHE.areas(current,value);
                if (first) ClientPresentation.sendFrequency();
                break;
            case "descriptions":
                EDITOR.loadDescriptions(value);
                ClientPresentation.CACHE.descriptions(current,value);
                break;
            case "submitted": case EditorChannel.SAVED:
                recording = busy = false;
                ClassicEasyAdd.reset();
                EDITOR.select(null);
                message = "";
                if (mc.currentScreen instanceof BaseEditorScreen || mc.currentScreen instanceof BaseEasyAddScreen) mc.displayGuiScreen(null);
                notify("submitted".equals(part.action) ? "vizedit.message.submitted" : "vizedit.message.saved");
                if ("submitted".equals(part.action)) mc.ingameGUI.getChatGUI().printChatMessage(new net.minecraft.util.text.StringTextComponent(value));
                break;
            case EditorChannel.ERROR:
                busy = false;
                editError(value);
                break;
            case "boundviz":
                ClientPresentation.setBounds(!boundaries);
                notify(boundaries ? "boundviz.message.boundary.visualization_2" : "boundviz.message.boundary.visualization");
                break;
            case "easyadd": case "vizedit":
                if (current.equals(EDITOR.dimension())) open("easyadd".equals(part.action));
                break;
            default: break;
        }
    }

    private static void easyArgs(String value) {
        String[] words = value.trim().split("\\s+");
        easy("crosshairadd".equals(words[0]), java.util.Arrays.copyOfRange(words,1,words.length));
    }

    static void easy(String... args) { easy(false, args); }

    static void easy(boolean crosshair, String... args) {
        Minecraft mc = Minecraft.getInstance();
        try {
            if (busy) return;
            String action = ClassicEasyAdd.apply(EDITOR,args,ClientPlatform.y(mc),crosshair);
            message = "";
            recording = "record".equals(action);
            if (recording || "cancel".equals(action)) {
                mc.displayGuiScreen(null);
                if (recording) notifyRecording();
            } else if ("save".equals(action)) {
                submit(ClassicEasyAdd.request(EDITOR));
            } else mc.displayGuiScreen(new EasyAddScreen());
        } catch (IllegalArgumentException invalid) {
            editError(invalid.getMessage());
        }
    }

    private static void editError(String key) {
        message = key;
        notify(key);
        if (ClassicEasyAdd.reselectMissingParent(EDITOR, key)) {
            recording = false;
            Minecraft.getInstance().displayGuiScreen(new EasyAddScreen());
            return;
        }
        if (!ClassicEasyAdd.needsAdjustment(key)) return;
        if (ClassicEasyAdd.step() == ClassicEasyAdd.Step.REVIEW) easy("continue");
        if (ClassicEasyAdd.step() == ClassicEasyAdd.Step.RECORD) notify("easyadd.record.adjust");
    }

    static boolean submit(String request) {
        if (busy) return false;
        if (ClientPresentation.local()) {
            Minecraft mc=Minecraft.getInstance();
            if (!canEditPersonal(mc)) {
                leavePersonal();
                notify("vizedit.client.invalid_session");
                return false;
            }
            try {
                ClientPresentation.LOCAL.save(EDITOR,request,mc.player.getGameProfile().getName(),
                        ClassicEasyAdd.step()==ClassicEasyAdd.Step.REVIEW);
                recording=false;
                ClassicEasyAdd.reset();
                EDITOR.select(null);
                mc.displayGuiScreen(null);
                notify("vizedit.message.saved");
                return true;
            } catch (java.io.IOException | RuntimeException invalid) {
                editError(areahint.classic.ClassicLocalWorld.error(invalid));
                return false;
            }
        }
        busy = EditorChannel.toServer(ClassicEasyAdd.step()==ClassicEasyAdd.Step.REVIEW ? "easy_save" : EditorChannel.SAVE,current,request);
        submitted = System.nanoTime();
        message = busy ? "vizedit.ui.busy" : "vizedit.error.size";
        return busy;
    }

    static void leavePersonal() {
        // 旧连接的录点和界面不能在另一个服务端确认。
        EDITOR.reset();
        ClassicEasyAdd.reset();
        areahint.classic.ClassicRecording.end();
        recording=busy=false;
        Minecraft mc=Minecraft.getInstance();
        if (mc.currentScreen instanceof BaseEditorScreen || mc.currentScreen instanceof BaseEasyAddScreen
                || mc.currentScreen instanceof CommandMenu) mc.displayGuiScreen(null);
    }

    static boolean canEditPersonal(Minecraft mc) {
        return mc.player!=null && mc.getConnection()!=null && mc.getConnection()==connection && current!=null
                && current.equals(ClientPlatform.dimension(mc)) && !ClientPlatform.peer(mc);
    }

    static void open(boolean create) {
        if (create) { easy(); return; }
        ClassicEasyAdd.reset();
        areahint.classic.ClassicRecording.end();
        if (!recording && !areahint.classic.ClassicMenuFlow.restoreRevision(EDITOR)) {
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
                    public int height() { return Minecraft.getInstance().fontRenderer.FONT_HEIGHT; }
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
        double y = mc.player.lastTickPosY + (ClientPlatform.y(mc) - mc.player.lastTickPosY) * t;
        double z = mc.player.lastTickPosZ + (ClientPlatform.z(mc) - mc.player.lastTickPosZ) * t;
        float yaw = mc.player.prevRotationYaw + (mc.player.rotationYaw - mc.player.prevRotationYaw) * t;
        ClassicXaero.minimap(window.getScaledWidth(), window.getScaledHeight(), (int) window.getGuiScaleFactor(), x, y, z, yaw,
                new ClassicXaero.Text() {
                    public int width(String value) { return mc.fontRenderer.getStringWidth(value); }
                    public int height() { return mc.fontRenderer.FONT_HEIGHT; }
                    public String translate(String key) { return ClientPresentation.label(key); }
                    public void draw(String text, int left, int top, int color) { ClientPlatform.hudText(event, text, left, top, 1, color); }
                });
    }

    @SubscribeEvent
    public void world(RenderWorldLastEvent event) {
        JsonObject preview=areahint.classic.ClassicMenuFlow.previewAt(current);
        if (!boundaries && !recording && areahint.classic.ClassicRecording.operation()==null && preview==null) return;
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
            if (preview!=null) outline(preview,ClientPlatform.y(mc));
            if (recording) outline(EDITOR.draft(), ClientPlatform.y(mc));
            if (areahint.classic.ClassicRecording.operation() != null) outline(areahint.classic.ClassicRecording.overlay(), ClientPlatform.y(mc));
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
