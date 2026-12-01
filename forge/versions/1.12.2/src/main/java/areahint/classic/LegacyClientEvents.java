package areahint.classic;

import areahint.classic.xaero.ClassicXaero;
import net.minecraftforge.fml.client.registry.ClientRegistry;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.eventhandler.EventPriority;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.resources.I18n;
import net.minecraft.client.settings.GameSettings;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.entity.Entity;
import net.minecraft.network.NetworkManager;
import net.minecraft.util.text.TextComponentString;
import net.minecraftforge.client.event.GuiScreenEvent;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import net.minecraftforge.client.event.RenderWorldLastEvent;
import net.minecraftforge.common.MinecraftForge;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

/** 仅在物理客户端注册 1.12.2 的录点按键、屏幕和世界渲染回调。 */
public final class LegacyClientEvents {
    private static final KeyBinding RECORD = new KeyBinding("key.areahint.unified.record", Keyboard.KEY_X, "key.categories.misc");
    private static final KeyBinding QUERY = new KeyBinding("key.areahint.description.query", Keyboard.KEY_NONE, "key.categories.misc");
    private int held;
    private boolean previous;
    private NetworkManager lastConnection;

    static void register() {
        ClientRegistry.registerKeyBinding(RECORD);
        ClientRegistry.registerKeyBinding(QUERY);
        LegacyPersonal.load(Minecraft.getMinecraft().gameDir);
        LegacyClientEvents listener = new LegacyClientEvents();
        MinecraftForge.EVENT_BUS.register(listener);
    }

    static Entity player() { return Minecraft.getMinecraft().player; }
    static FontRenderer font() { return Minecraft.getMinecraft().fontRenderer; }
    static String keyName() { return GameSettings.getKeyDisplayString(RECORD.getKeyCode()); }

    static GuiTextField field(int id, int x, int y, int width) {
        return new GuiTextField(id, font(), x, y, width, 16);
    }

    static void status(String key, String... suffix) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.player != null) mc.player.sendMessage(new TextComponentString(
                LegacyPersonal.tr(key) + (suffix.length > 0 ? suffix[0] : "")));
    }

    static void literal(String text) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.player != null) mc.player.sendMessage(new net.minecraft.util.text.TextComponentString(text));
    }

    static void command(String text) {
        if (Minecraft.getMinecraft().player != null) Minecraft.getMinecraft().player.sendChatMessage(text);
    }

    static void sound(String id,float volume,float pitch) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.player == null) return;
        net.minecraft.util.SoundEvent sound = net.minecraft.util.SoundEvent.REGISTRY.getObject(new net.minecraft.util.ResourceLocation(id));
        if (sound != null) mc.player.playSound(sound,volume,pitch);
    }

    static boolean soundExists(String id) {
        return Minecraft.getMinecraft().getSoundHandler().getAccessor(new net.minecraft.util.ResourceLocation(id))!=null;
    }

    static Iterable<String> soundIds() {
        java.util.List<String> ids=new java.util.ArrayList<>();
        for (net.minecraft.util.ResourceLocation id : net.minecraft.util.SoundEvent.REGISTRY.getKeys()) ids.add(id.toString());
        return ids;
    }

    static void book(String title,String body) {
        Minecraft mc = Minecraft.getMinecraft();
        net.minecraft.item.ItemStack stack = new net.minecraft.item.ItemStack(net.minecraft.init.Items.WRITTEN_BOOK);
        net.minecraft.nbt.NBTTagCompound tag = new net.minecraft.nbt.NBTTagCompound();
        tag.setString("title",title.substring(0, Math.min(32,title.length())));
        tag.setString("author","Areas Hint");
        net.minecraft.nbt.NBTTagList pages = new net.minecraft.nbt.NBTTagList();
        for (String page : LegacyBooks.pages(body)) {
            pages.appendTag(new net.minecraft.nbt.NBTTagString(new com.google.gson.JsonPrimitive(page).toString()));
        }
        tag.setTag("pages",pages);
        stack.setTagCompound(tag);
        mc.displayGuiScreen(new net.minecraft.client.gui.GuiScreenBook(mc.player,stack,false));
    }

    @SubscribeEvent
    public void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getMinecraft();
        NetworkManager connection = mc.getConnection() == null ? null : mc.getConnection().getNetworkManager();
        LegacyEditorClient.tick(connection, player());
        if (QUERY.isPressed() && mc.currentScreen == null && player() != null && LegacyPeers.connected(connection))
            mc.player.sendChatMessage("/areahint description");
        int code = RECORD.getKeyCode();
        boolean down = code > 0 ? Keyboard.isKeyDown(code) : code >= -100 && code < 0 && Mouse.isButtonDown(code + 100);
        if (connection != lastConnection) {
            held = 0;
            previous = down;
            lastConnection = connection;
        }
        if (player() != null && LegacyEditorClient.recording && mc.currentScreen == null) {
            if (down) {
                if (++held == 10) LegacyEditorClient.open(false);
            } else if (held > 0 && held < 10) LegacyEditorClient.recordHere(player());
        } else if (down && !previous && player() != null && ClassicXaero.isWorldMap(mc.currentScreen)) {
            mc.player.sendChatMessage("/areahint editviz");
        } else if (player() != null && mc.currentScreen == null && LegacyPeers.connected(connection)) {
            if (down && ++held == 10) mc.displayGuiScreen(new LegacyMenuScreen());
            if (!down && held > 0 && held < 10) LegacyChannel.submit("record:" + ClassicAreas.dimension(player().dimension));
        }
        if (!down || mc.currentScreen != null) held = 0;
        previous = down;
    }

    @SubscribeEvent
    public void world(RenderWorldLastEvent event) {
        LegacyEditorClient.render(Minecraft.getMinecraft().getRenderViewEntity(), event.getPartialTicks());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void screen(GuiScreenEvent.DrawScreenEvent.Post event) {
        Minecraft mc = Minecraft.getMinecraft();
        if (!ClassicXaero.isWorldMap(mc.currentScreen)) return;
        ScaledResolution size = new ScaledResolution(mc);
        ClassicXaero.world(mc.currentScreen, size.getScaledWidth(), size.getScaledHeight(), size.getScaleFactor(),
                event.getMouseX(),event.getMouseY(),LegacyPersonal.MAP_TEXT);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void hud(RenderGameOverlayEvent.Post event) {
        if (event.getType() != RenderGameOverlayEvent.ElementType.ALL || player() == null) return;
        Minecraft mc = Minecraft.getMinecraft();
        Entity player = mc.getRenderViewEntity();
        if (player == null || mc.gameSettings.hideGUI || mc.currentScreen != null) return;
        float partial = event.getPartialTicks();
        ScaledResolution size = event.getResolution();
        LegacyPersonal.hud(size.getScaledWidth(),size.getScaledHeight(),partial);
        ClassicXaero.minimap(size.getScaledWidth(), size.getScaledHeight(), size.getScaleFactor(),
                player.lastTickPosX + (player.posX - player.lastTickPosX) * partial,
                player.lastTickPosZ + (player.posZ - player.lastTickPosZ) * partial,
                player.prevRotationYaw + (player.rotationYaw - player.prevRotationYaw) * partial, partial);
        if (LegacyEditorClient.recording && !mc.gameSettings.hideGUI) {
            String hint = I18n.format("commandui.easyadd.record.action_hint").replace("{0}", keyName());
            font().drawStringWithShadow(hint, 5, size.getScaledHeight() - 58, 0xffffffff);
        }
    }
}
