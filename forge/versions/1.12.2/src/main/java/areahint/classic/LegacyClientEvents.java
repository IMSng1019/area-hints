package areahint.classic;

import areahint.classic.xaero.ClassicXaero;
import net.minecraftforge.fml.client.registry.ClientRegistry;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.eventhandler.EventPriority;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import net.minecraft.client.Minecraft;
import net.minecraft.util.SoundCategory;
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
    private static final KeyBinding RECORD = new KeyBinding("key.areahint.unified.record", Keyboard.KEY_X, "key.category.areahint.general");
    private static final KeyBinding QUERY = new KeyBinding("key.areahint.description.query", Keyboard.KEY_NONE, "key.category.areahint.general");
    private static net.minecraft.client.gui.GuiScreenBook description;
    private static int lastKeyCode;
    private boolean queryDown;
    private boolean suppressBookKey;
    private int held;

    static int fromConfigKey(int key) { return LegacyKeys.fromConfig(key); }
    static int toConfigKey(int key) { return LegacyKeys.toConfig(key); }
    static void applyKey() {
        lastKeyCode=fromConfigKey(ClassicClientSettings.get().getRecordKey());
        RECORD.setKeyCode(lastKeyCode);
        KeyBinding.resetKeyBindingArrayAndHash();
    }

    private static boolean down(KeyBinding key) {
        int code=key.getKeyCode();
        return code>0 && code<Keyboard.KEYBOARD_SIZE ? Keyboard.isKeyDown(code)
                : code>=-100 && code<0 && Mouse.isButtonDown(code+100);
    }
    private boolean previous;
    private NetworkManager lastConnection;

    static void register() {
        ClientRegistry.registerKeyBinding(RECORD);
        ClientRegistry.registerKeyBinding(QUERY);
        net.minecraftforge.client.ClientCommandHandler.instance.registerCommand(FIELD_COMMAND);
        LegacyPersonal.load(Minecraft.getMinecraft().gameDir);
        LegacyClientEvents listener = new LegacyClientEvents();
        MinecraftForge.EVENT_BUS.register(listener);
    }

    static net.minecraft.entity.player.EntityPlayer player() { return Minecraft.getMinecraft().player; }
    static NetworkManager connection(Minecraft mc) {
        return mc.getConnection()==null ? null : mc.getConnection().getNetworkManager();
    }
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

    private static final net.minecraft.command.CommandBase LOCAL_COMMAND=new net.minecraft.command.CommandBase() {
        @Override public String getName() { return "areahint"; }
        @Override public String getUsage(net.minecraft.command.ICommandSender sender) { return "/areahint help"; }
        @Override public int getRequiredPermissionLevel() { return 0; }
        @Override public void execute(net.minecraft.server.MinecraftServer server, net.minecraft.command.ICommandSender sender,String[] args) {
            if (!LegacyPersonal.localCommand(args)) Minecraft.getMinecraft().player.sendChatMessage("/areahint "+String.join(" ",args));
        }
    };
    private static final net.minecraft.command.CommandBase FIELD_COMMAND=new net.minecraft.command.CommandBase() {
        @Override public String getName() { return "areahintfields"; }
        @Override public String getUsage(net.minecraft.command.ICommandSender sender) { return "/areahintfields [1…]"; }
        @Override public int getRequiredPermissionLevel() { return 0; }
        @Override public void execute(net.minecraft.server.MinecraftServer server, net.minecraft.command.ICommandSender sender,String[] args) {
            ClassicApiClient.fields("/areahintfields",String.join(" ",args),LegacyClientEvents::literal);
        }
    };

    private static boolean localBound;
    static void localCommandBinding(boolean active) {
        if (localBound==active) return;
        localBound=active;
        java.util.Map commands=net.minecraftforge.client.ClientCommandHandler.instance.getCommands();
        if (active) {
            if (!commands.containsKey("areahint")) commands.put("areahint",LOCAL_COMMAND);
        } else if (commands.get("areahint")==LOCAL_COMMAND) commands.remove("areahint");
    }

    static void command(String text) {
        if (text.startsWith("/areahint ") && LegacyPersonal.localCommand(text.substring(10).trim().split("\\s+"))) return;
        if (Minecraft.getMinecraft().player != null) Minecraft.getMinecraft().player.sendChatMessage(text);
    }

    @SubscribeEvent
    public void reloadAudio(net.minecraftforge.client.event.sound.SoundLoadEvent event) {
        LegacyPersonal.HUD.reloadSound();
    }

    static float titleOutput() {
        Minecraft mc=Minecraft.getMinecraft();
        return mc.gameSettings.getSoundLevel(SoundCategory.MASTER)*mc.gameSettings.getSoundLevel(SoundCategory.PLAYERS);
    }

    // 回退至原版播放器时保留独立实例，暂停和定位不影响其他来源的同名声音。
    static net.minecraft.client.audio.ISound titleSound(String id,float level,float tone) {
        return new net.minecraft.client.audio.PositionedSound(new net.minecraft.util.ResourceLocation(id),net.minecraft.util.SoundCategory.PLAYERS) {
            {
                volume=level;
                pitch=tone;
                attenuationType=AttenuationType.NONE;
            }
        };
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
        description=new net.minecraft.client.gui.GuiScreenBook(mc.player,stack,false);
        mc.displayGuiScreen(description);
    }

    @SubscribeEvent
    public void localize(net.minecraftforge.client.event.ClientChatReceivedEvent event) {
        net.minecraft.util.text.ITextComponent original=event.getMessage();
        if (!(original instanceof net.minecraft.util.text.TextComponentTranslation)) return;
        net.minecraft.util.text.TextComponentTranslation message=(net.minecraft.util.text.TextComponentTranslation)original;
        String key=message.getKey();
        if (areahint.classic.ClassicLanguage.lookup("en_us",key)==null) return;
        String template=areahint.classic.ClassicClientSettings.translate(key);
        if (template==null) return;
        Object[] args=message.getFormatArgs().clone();
        for (int i=0;i<args.length;i++) if (args[i] instanceof net.minecraft.util.text.ITextComponent) args[i]=((net.minecraft.util.text.ITextComponent)args[i]).getUnformattedText();
        net.minecraft.util.text.TextComponentString text=new net.minecraft.util.text.TextComponentString(areahint.classic.ClassicLanguage.format(template,args));
        text.setStyle(original.getStyle());
        for (Object sibling : original.getSiblings()) text.appendSibling((net.minecraft.util.text.ITextComponent)sibling);
        event.setMessage(text);
    }

    @SubscribeEvent
    public void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getMinecraft();
        NetworkManager connection = connection(mc);
        LegacyEditorClient.tick(connection, player());
        boolean peer=LegacyPeers.connected(connection);
        String host=mc.getCurrentServerData()==null ? null : mc.getCurrentServerData().serverIP;
        LegacyPersonal.tick(peer,host,player());
        if (RECORD.getKeyCode()!=lastKeyCode) {
            lastKeyCode=RECORD.getKeyCode();
            try { ClassicClientSettings.recordKey(toConfigKey(lastKeyCode)); }
            catch (java.io.IOException e) { status("vizedit.error.storage"); }
        }
        boolean down=down(RECORD);
        boolean tapped=false;
        while (RECORD.isPressed()) tapped=true;
        boolean query=down(QUERY);
        boolean queryPressed=QUERY.isPressed();
        if (description!=null && mc.currentScreen==description && (down && !previous || query && !queryDown)) {
            mc.displayGuiScreen(null);
            suppressBookKey=true;
        }
        if (description!=mc.currentScreen) description=null;
        queryDown=query;
        if (suppressBookKey) {
            previous=down; held=0;
            if (!down && !query) suppressBookKey=false;
            return;
        }
        if (queryPressed && mc.currentScreen==null && player()!=null && !LegacyEditorClient.recording) command("/areahint description");
        if (connection != lastConnection) {
            held = 0;
            previous = down;
            lastConnection = connection;
        }
        if (player() != null && LegacyEditorClient.recording && mc.currentScreen == null) {
            if (down) {
                if (++held == 10) LegacyEditorClient.recordingPanel();
            } else if ((tapped || held > 0) && held < 10) LegacyEditorClient.recordHere(player());
        } else if (down && !previous && player() != null && ClassicXaero.isWorldMap(mc.currentScreen)) {
            command("/areahint editviz");
        } else if (player()!=null && mc.currentScreen==null && !peer) {
            if (down && ++held==10) mc.displayGuiScreen(new LegacyMenuScreen());
            if (!down && (held>0 || tapped) && held<10) LegacyPersonal.recordOrDescribe();
        } else if (player() != null && mc.currentScreen == null && peer) {
            if (down && ++held == 10) mc.displayGuiScreen(new LegacyMenuScreen());
            if (!down && (held > 0 || tapped) && held < 10 && LegacyChannel.submit("record:" + ClassicAreas.dimension(player().dimension)))
                ClassicRecording.point(player().posX,player().posZ);
        }
        if (!down || mc.currentScreen != null) held = 0;
        previous = down;
    }

    @SubscribeEvent
    public void mapRelease(GuiScreenEvent.MouseInputEvent.Pre event) {
        if (Mouse.getEventButton() < 0 || Mouse.getEventButtonState()) return;
        Minecraft mc = Minecraft.getMinecraft();
        java.util.List<String> hits = ClassicXaero.release(mc.currentScreen,Mouse.getEventButton(),Mouse.getEventX(),Mouse.getEventY());
        if (!hits.isEmpty()) {
            event.setCanceled(true);
            mc.displayGuiScreen(new LegacyMenuScreen(mc.currentScreen,hits));
        }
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
                player.lastTickPosY + (player.posY - player.lastTickPosY) * partial,
                player.lastTickPosZ + (player.posZ - player.lastTickPosZ) * partial,
                player.prevRotationYaw + (player.rotationYaw - player.prevRotationYaw) * partial, LegacyPersonal.MAP_TEXT);
        LegacyEditorClient.recordingHud(size.getScaledWidth(),size.getScaledHeight());
    }
}
