package areahint.classic;

import areahint.classic.xaero.ClassicXaero;
import cpw.mods.fml.client.registry.ClientRegistry;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.eventhandler.EventPriority;
import cpw.mods.fml.common.gameevent.TickEvent;
import cpw.mods.fml.common.FMLCommonHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.resources.I18n;
import net.minecraft.client.settings.GameSettings;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.entity.Entity;
import net.minecraft.network.NetworkManager;
import net.minecraft.util.ChatComponentText;
import net.minecraftforge.client.event.GuiScreenEvent;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import net.minecraftforge.client.event.RenderWorldLastEvent;
import net.minecraftforge.common.MinecraftForge;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

/** 仅在物理客户端注册 1.7.10 的录点按键、屏幕和世界渲染回调。 */
public final class LegacyClientEvents {
    private static final KeyBinding RECORD = new KeyBinding("key.areahint.unified.record", Keyboard.KEY_X, "key.categories.misc");
    private static final KeyBinding QUERY = new KeyBinding("key.areahint.description.query", Keyboard.KEY_NONE, "key.categories.misc");
    private int held;
    private boolean previous;
    private NetworkManager lastConnection;

    static void register() {
        ClientRegistry.registerKeyBinding(RECORD);
        ClientRegistry.registerKeyBinding(QUERY);
        LegacyPersonal.load(Minecraft.getMinecraft().mcDataDir);
        LegacyClientEvents listener = new LegacyClientEvents();
        MinecraftForge.EVENT_BUS.register(listener);
        FMLCommonHandler.instance().bus().register(listener);
    }

    static Entity player() { return Minecraft.getMinecraft().thePlayer; }
    static FontRenderer font() { return Minecraft.getMinecraft().fontRendererObj; }
    static String keyName() { return GameSettings.getKeyDisplayString(RECORD.getKeyCode()); }

    static GuiTextField field(int id, int x, int y, int width) {
        return new GuiTextField(font(), x, y, width, 16);
    }

    static void status(String key, String... suffix) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.thePlayer != null) mc.thePlayer.addChatMessage(new ChatComponentText(
                LegacyPersonal.tr(key) + (suffix.length > 0 ? suffix[0] : "")));
    }

    static void literal(String text) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.thePlayer != null) mc.thePlayer.addChatMessage(new net.minecraft.util.ChatComponentText(text));
    }

    static void command(String text) {
        if (Minecraft.getMinecraft().thePlayer != null) Minecraft.getMinecraft().thePlayer.sendChatMessage(text);
    }

    static void sound(String id,float volume,float pitch) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.thePlayer == null) return;
        mc.thePlayer.playSound(id,volume,pitch);
    }

    static boolean soundExists(String id) {
        return Minecraft.getMinecraft().getSoundHandler().getSound(new net.minecraft.util.ResourceLocation(id))!=null;
    }

    static Iterable<String> soundIds() {
        return LegacySoundIds.resourcePacks();
    }

    static void book(String title,String body) {
        Minecraft mc = Minecraft.getMinecraft();
        net.minecraft.item.ItemStack stack = new net.minecraft.item.ItemStack(net.minecraft.init.Items.written_book);
        net.minecraft.nbt.NBTTagCompound tag = new net.minecraft.nbt.NBTTagCompound();
        tag.setString("title",title.substring(0, Math.min(32,title.length())));
        tag.setString("author","Areas Hint");
        net.minecraft.nbt.NBTTagList pages = new net.minecraft.nbt.NBTTagList();
        for (String page : LegacyBooks.pages(body)) {
            pages.appendTag(new net.minecraft.nbt.NBTTagString(page));
        }
        tag.setTag("pages",pages);
        stack.setTagCompound(tag);
        mc.displayGuiScreen(new net.minecraft.client.gui.GuiScreenBook(mc.thePlayer,stack,false));
    }

    @SubscribeEvent
    public void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getMinecraft();
        NetworkManager connection = mc.getNetHandler() == null ? null : mc.getNetHandler().getNetworkManager();
        LegacyEditorClient.tick(connection, player());
        if (QUERY.isPressed() && mc.currentScreen == null && player() != null && LegacyPeers.connected(connection))
            mc.thePlayer.sendChatMessage("/areahint description");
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
            mc.thePlayer.sendChatMessage("/areahint editviz");
        } else if (player() != null && mc.currentScreen == null && LegacyPeers.connected(connection)) {
            if (down && ++held == 10) mc.displayGuiScreen(new LegacyMenuScreen());
            if (!down && held > 0 && held < 10) LegacyChannel.submit("record:" + ClassicAreas.dimension(player().dimension));
        }
        if (!down || mc.currentScreen != null) held = 0;
        previous = down;
    }

    @SubscribeEvent
    public void world(RenderWorldLastEvent event) {
        LegacyEditorClient.render(Minecraft.getMinecraft().renderViewEntity, event.partialTicks);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void screen(GuiScreenEvent.DrawScreenEvent.Post event) {
        Minecraft mc = Minecraft.getMinecraft();
        if (!ClassicXaero.isWorldMap(mc.currentScreen)) return;
        ScaledResolution size = new ScaledResolution(mc, mc.displayWidth, mc.displayHeight);
        ClassicXaero.world(mc.currentScreen, size.getScaledWidth(), size.getScaledHeight(), size.getScaleFactor(),
                event.mouseX,event.mouseY,LegacyPersonal.MAP_TEXT);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void hud(RenderGameOverlayEvent.Post event) {
        if (event.type != RenderGameOverlayEvent.ElementType.ALL || player() == null) return;
        Minecraft mc = Minecraft.getMinecraft();
        Entity player = mc.renderViewEntity;
        if (player == null || mc.gameSettings.hideGUI || mc.currentScreen != null) return;
        float partial = event.partialTicks;
        ScaledResolution size = event.resolution;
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
