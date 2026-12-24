package areahint.classic;

import com.google.gson.*;
import areahint.titleeditor.TitleSound;
import java.io.File;
import java.io.IOException;
import java.util.Arrays;
import net.minecraft.client.Minecraft;
import net.minecraft.client.audio.ISound;
import net.minecraft.client.audio.SoundHandler;
import net.minecraft.client.resources.IResource;
import net.minecraft.util.ResourceLocation;
import net.minecraft.client.gui.GuiControls;
import net.minecraft.client.gui.GuiScreenBook;
import net.minecraft.client.resources.I18n;
import net.minecraft.entity.Entity;
import org.lwjgl.opengl.GL11;

/** 已安装客户端的标题、音效、原版书本与个人设置。 */
final class LegacyPersonal {
    static final ClassicApiClient API = new ClassicApiClient();
    static final areahint.classic.xaero.ClassicXaero.Text MAP_TEXT = new areahint.classic.xaero.ClassicXaero.Text() {
        public int width(String text) { return LegacyClientEvents.font().getStringWidth(text); }
        public int height() { return LegacyClientEvents.font().FONT_HEIGHT; }
        public String translate(String key) { return tr(key); }
        public void draw(String text,int x,int y,int color) { LegacyClientEvents.font().drawStringWithShadow(text,x,y,color); }
    };
    static final ClassicHud HUD = new ClassicHud();
    static final ClassicLocalWorld LOCAL = new ClassicLocalWorld();
    static final ClassicWorldCache CACHE=new ClassicWorldCache();
    private static File game;
    private static boolean enabled, local, debug;
    private static String title = "", fallbackTitle, fallbackColor, fallbackSignature;
    private static long started, entered;

    static boolean isPrivateServer(net.minecraft.server.MinecraftServer server) {
        return server instanceof net.minecraft.server.integrated.IntegratedServer
                && !((net.minecraft.server.integrated.IntegratedServer)server).getPublic();
    }

    static void reset() {
        enabled = local = false;
        CACHE.reset();
        LOCAL.reset();
        entered=System.nanoTime();
        Minecraft mc=Minecraft.getMinecraft();
        if (mc.gameSettings!=null) ClassicClientSettings.followLanguage(mc.gameSettings.language);
        fallbackTitle = fallbackColor = fallbackSignature = null;
        clear();
    }

    private static void clear() {
        HUD.clearDisplay();
        ClassicClientLog.reset();
        title=""; started=0;
    }

    static void load(File gameDir) {
        game=gameDir;
        HUD.audio(new TitleSound(gameDir.toPath().resolve("areas-hint"),(namespace,path) -> {
            IResource file=Minecraft.getMinecraft().getResourceManager().getResource(new ResourceLocation(namespace,path));
            return ClassicSounds.stream(file,file.getInputStream());
        },(id,volume,pitch) -> {
            if (!LegacyClientEvents.soundExists(id)) return null;
            SoundHandler handler=Minecraft.getMinecraft().getSoundHandler();
            ISound event=LegacyClientEvents.titleSound(id,volume,pitch);
            handler.playSound(event);
            return () -> handler.stopSound(event);
        }),LegacyClientEvents::titleOutput);
        try { ClassicClientSettings.load(gameDir); }
        catch (IOException e) { org.apache.logging.log4j.LogManager.getLogger("areas_hint").warn("读取个人设置失败",e); }
        applySettings();
    }

    static void applySettings() {
        Minecraft mc=Minecraft.getMinecraft();
        if (mc.gameSettings!=null) ClassicClientSettings.followLanguage(mc.gameSettings.language);
        if (ClassicEditor.CLIENT.dimension()!=null && !local && enabled!=ClassicClientSettings.get().isEnabled() && LegacyClientEvents.player()!=null)
            LegacyClientEvents.command(ClassicClientSettings.get().isEnabled() ? "/areahint on" : "/areahint off");
        LegacyClientEvents.applyKey();
        LegacyEditorClient.bounds=ClassicClientSettings.get().isBoundVizEnabled();
        if (!ClassicClientSettings.get().isEnabled()) clear();
    }

    static void setBounds(boolean value) {
        try { ClassicClientSettings.bounds(value); }
        catch (IOException e) { LegacyClientEvents.status("vizedit.error.storage"); }
        LegacyEditorClient.bounds=ClassicClientSettings.get().isBoundVizEnabled();
    }

    static void setEnabled(boolean value) {
        try { ClassicClientSettings.enabled(value); }
        catch (IOException e) { LegacyClientEvents.status("vizedit.error.storage"); }
        if (!value) clear();
    }

    static boolean message(String action, String data) {
        switch (action) {
            case "menu":
                Minecraft.getMinecraft().displayGuiScreen(new LegacyMenuScreen());
                return true;
            case "policy":
                JsonObject hint = new JsonParser().parse(data).getAsJsonObject();
                Minecraft worldClient=Minecraft.getMinecraft();
                CACHE.policy(game,worldClient.getCurrentServerData()==null ? null : worldClient.getCurrentServerData().serverIP,
                        worldClient.isIntegratedServerRunning(),ClassicAreas.dimension(LegacyClientEvents.player().dimension),hint);
                enabled = hint.get("enabled").getAsBoolean();
                fallbackTitle = text(hint,"title").replaceAll("(?i)§[0-9a-fk-or]","");
                fallbackColor = text(hint,"color");
                fallbackSignature = text(hint,"signature");
                local = false;
                if (!enabled) clear();
                return true;
            case "clear": clear(); return true;
            case "enabled": setEnabled(Boolean.parseBoolean(data)); return true;
            case "book":
                JsonObject book = new JsonParser().parse(data).getAsJsonObject();
                String body = text(book,"body");
                LegacyClientEvents.book(text(book,"title"), body.isEmpty() ? tr("description.book.no_description") : body);
                return true;
            case "setting":
                String[] args = args(data);
                if (args.length == 0) return true;
                if (args.length==1 && (ClassicClientSettings.supports(args[0]) || "replacebutton".equals(args[0]))) {
                    Minecraft.getMinecraft().displayGuiScreen(new LegacyMenuScreen(args[0]));
                    return true;
                }
                if ("replacesoundevent".equals(args[0])) {
                    if (args.length < 2 || "category".equals(args[1]) || "instrument".equals(args[1])) {
                        java.util.List<String> choices=ClassicSounds.browse(args,LegacyClientEvents.soundIds());
                        if (choices!=null) {
                            Minecraft.getMinecraft().displayGuiScreen(new LegacyMenuScreen(choices));
                            return true;
                        }
                    } else if ("select".equals(args[1]) && (args.length<3 || !LegacyClientEvents.soundExists(args[2]))) {
                        LegacyClientEvents.status("command.error.general_2",args.length<3 ? "" : args[2]);
                        return true;
                    }
                }
                if ("replacebutton".equals(args[0])) {
                    Minecraft mc = Minecraft.getMinecraft();
                    if (mc.currentScreen instanceof LegacyMenuScreen) ((LegacyMenuScreen)mc.currentScreen).keyDecision(args[1]);
                } else if ("debug".equals(args[0])) {
                    if (args.length==1) debug=!debug;
                    else if (!"status".equals(args[1])) debug="on".equals(args[1]);
                    LegacyClientEvents.status(debug ? "debug.hint.general" : "debug.hint.general_2");
                } else {
                    if (args.length==1 && ClassicMenu.options(args[0],ClassicEditor.CLIENT).size()>1) {
                        Minecraft.getMinecraft().displayGuiScreen(new LegacyMenuScreen(ClassicMenu.options(args[0],ClassicEditor.CLIENT)));
                        return true;
                    }
                    try {
                        String value = ClassicClientSettings.apply(args);
                        if ("language".equals(args[0])) applySettings();
                        LegacyClientEvents.literal(args[0] + " = " + value);
                    } catch (IOException | IllegalArgumentException e) {
                        LegacyClientEvents.status("command.error.general_2"," " + e.getMessage());
                    }
                }
                return true;
            case "easy":
                LegacyEditorClient.easy(args(data));
                return true;
            default: return false;
        }
    }

    private static String[] args(String data) {
        JsonArray json = new JsonParser().parse(data).getAsJsonArray();
        String[] args = new String[json.size()];
        for (int i=0;i<args.length;i++) args[i] = json.get(i).getAsString();
        return args;
    }

    private static String text(JsonObject object, String key) {
        return !object.has(key) || object.get(key).isJsonNull() ? "" : object.get(key).getAsString();
    }

    static String tr(String key) {
        String translated=ClassicClientSettings.translate(key);
        return translated==null ? I18n.format(key) : translated;
    }

    static void tick(boolean peer, String address, Entity player) {
        LegacyClientEvents.localCommandBinding(player!=null && !peer && !Minecraft.getMinecraft().isIntegratedServerRunning());
        if (player==null) return;
        String dimension=ClassicAreas.dimension(player.dimension);
        ClassicEditor model=ClassicEditor.CLIENT;
        if (!peer && !local && address!=null && !Minecraft.getMinecraft().isIntegratedServerRunning() && System.nanoTime()-entered>500_000_000L) {
            entered=System.nanoTime();
            try {
                LOCAL.load(model,game,address,player.getUniqueID(),dimension);
                local=true;
                fallbackTitle=LOCAL.title(); fallbackColor=LOCAL.color();
            } catch (IOException | RuntimeException invalid) {
                org.apache.logging.log4j.LogManager.getLogger("areas_hint").warn("读取本地域名失败",invalid);
            }
        } else if (peer && local) {
            leavePersonal();
        }
        API.tick(player.getUniqueID(),player,dimension,local ? LOCAL.title() : fallbackTitle,local,player.posX,player.posY,player.posZ,
                local ? LOCAL.color() : fallbackColor,local ? LOCAL.signature() : fallbackSignature,
                player instanceof net.minecraft.entity.EntityLivingBase && ((net.minecraft.entity.EntityLivingBase)player).getHealth() <= 0);
        if (!(local || enabled) || !ClassicClientSettings.get().isEnabled() || !dimension.equals(model.dimension())) return;
        long now=System.nanoTime();
        HUD.pause(Minecraft.getMinecraft().isGamePaused(),now);
        if (!HUD.due(now)) return;
        String area=model.areaNameAt(player.posX,player.posY,player.posZ);
        boolean changed=HUD.update(model,area,fallbackTitle,fallbackColor,now);
        title=HUD.title(); started=HUD.started();
        if (changed && !HUD.customSound()) {
            String sound=ClassicClientSettings.get().getSoundEvent();
            if (!"none".equals(sound)) LegacyClientEvents.sound(sound,ClassicClientSettings.get().getSoundLevel(),ClassicClientSettings.get().getSoundPitch());
        }
        if (debug) {
            String report="[AREA_DETECTION] "+dimension+"  "+title+"  ("+(int)Math.floor(player.posX)+", "+(int)Math.floor(player.posY)+", "+(int)Math.floor(player.posZ)+")";
            LegacyClientEvents.literal(report);
            org.apache.logging.log4j.LogManager.getLogger("areas_hint").debug(report);
        }
    }

    static boolean local() { return local; }

    static void leavePersonal() {
        local=false;
        LOCAL.reset();
        LegacyEditorClient.leavePersonal();
        clear();
    }

    static boolean localCommand(String[] args) {
        if (args.length > 0 && "fields".equals(args[0])) {
            ClassicApiClient.fields("/areahint fields",args.length == 1 ? "" : args[1],LegacyClientEvents::literal);
            return true;
        }
        if (!local) {
            Minecraft mc=Minecraft.getMinecraft();
            if (LegacyClientEvents.player()==null || mc.getCurrentServerData()==null || mc.isIntegratedServerRunning()
                    || LegacyPeers.connected(LegacyClientEvents.connection(mc))) return false;
            // 个人文件仍在加载时，不能把手输的域名或完整 JSON 发给远端。
            LegacyClientEvents.status("xaero.areahint.loading.title");
            return true;
        }
        if (!LegacyEditorClient.canEditPersonal()) { LegacyClientEvents.status("vizedit.client.invalid_session"); return true; }
        String name=args.length==0 ? "help" : args[0];
        if (ClassicMenu.requiresServer(name)) { LegacyClientEvents.status("command.message.general_19"); return true; }
        if ("help".equals(name) || "settings".equals(name)) {
            Minecraft.getMinecraft().displayGuiScreen(args.length==0 ? new LegacyMenuScreen() : new LegacyMenuScreen(name));
        } else if (ClassicEasyAdd.isCommand(name)) {
            LegacyEditorClient.easy("crosshairadd".equals(name), Arrays.copyOfRange(args,1,args.length));
        } else if ("editviz".equals(name) || "vizedit".equals(name)) {
            ClassicEasyAdd.reset();
            ClassicRecording.end();
            ClassicEditor.CLIENT.select(null);
            LegacyEditorClient.open(!ClassicEditor.CLIENT.areas().isEmpty());
        } else if ("add".equals(name)) {
            if (args.length==1) Minecraft.getMinecraft().displayGuiScreen(new LegacyMenuScreen("add"));
            else try {
                String json=String.join(" ",Arrays.copyOfRange(args,1,args.length));
                LOCAL.add(ClassicEditor.CLIENT,json,LegacyClientEvents.player().getGameProfile().getName());
                LegacyClientEvents.status("vizedit.message.saved");
            } catch (IOException | RuntimeException invalid) { LegacyClientEvents.status(ClassicLocalWorld.error(invalid)); }
        } else if ("on".equals(name) || "off".equals(name)) {
            setEnabled("on".equals(name));
            LegacyClientEvents.status("on".equals(name) ? "command.button.area" : "command.error.area");
        } else if ("boundviz".equals(name)) {
            setBounds(!LegacyEditorClient.bounds);
            LegacyClientEvents.status(LegacyEditorClient.bounds ? "boundviz.message.boundary.visualization_2" : "boundviz.message.boundary.visualization");
        } else if ("description".equals(name)) {
            Entity player=LegacyClientEvents.player();
            try {
                JsonObject book=LOCAL.book(ClassicEditor.CLIENT,player.posX,player.posY,player.posZ);
                String body=text(book,"text");
                LegacyClientEvents.book(text(book,"title"),body.isEmpty() ? tr("description.book.no_description") : body);
            } catch (IOException e) { LegacyClientEvents.status("vizedit.error.storage"); }
        } else if ("reload".equals(name)) {
            try { ClassicClientSettings.load(game); applySettings(); }
            catch (IOException e) { LegacyClientEvents.status("vizedit.error.storage"); }
            clear(); local=false;
        } else if (ClassicClientSettings.supports(name) || "replacebutton".equals(name) || "debug".equals(name)) {
            JsonArray words=new JsonArray();
            for (String word : args) words.add(new JsonPrimitive(word));
            message("setting",words.toString());
        } else if (ClassicCommands.names().contains(name)) {
            // 早期 Forge 无法拦截普通聊天，后续文本在原生表单中输入并保存到本机。
            Minecraft.getMinecraft().displayGuiScreen(new LegacyMenuScreen(String.join(" ",args)));
        } else return false;
        return true;
    }

    static void recordOrDescribe() {
        Entity player=LegacyClientEvents.player();
        if (local && LegacyEditorClient.canEditPersonal() && !LOCAL.record(player.posX,player.posZ)) localCommand(new String[]{"description"});
    }

    private static final ClassicHud.Painter FONT = new ClassicHud.Painter() {
        public int width(String value) { return LegacyClientEvents.font().getStringWidth(value); }
        public int fontHeight() { return LegacyClientEvents.font().FONT_HEIGHT; }
        public void box(float x,float y,float w,float h,int color) {
            net.minecraft.client.gui.Gui.drawRect(Math.round(x),Math.round(y),Math.round(x+w),Math.round(y+h),color);
        }
        public void text(String text,float x,float y,float scale,int color) {
            glyph(text,x,y,scale,color,true);
        }
        public void glyph(String text,float x,float y,float scale,int color,boolean shadow) {
            GL11.glPushMatrix();
            try {
                GL11.glTranslatef(x,y,0);
                GL11.glScalef(scale,scale,1);
                if (shadow) LegacyClientEvents.font().drawStringWithShadow(text,0,0,color);
                else LegacyClientEvents.font().drawString(text,0,0,color);
            } finally { GL11.glPopMatrix(); }
        }
    };

    static void hud(int width,int height,float partial) {
        long now=System.nanoTime();
        HUD.pause(Minecraft.getMinecraft().isGamePaused(),now);
        if (ClassicClientSettings.get().isEnabled()) HUD.render(FONT,width,height,now,"CPU".equals(ClassicClientSettings.get().getHintRender()));
    }
}
