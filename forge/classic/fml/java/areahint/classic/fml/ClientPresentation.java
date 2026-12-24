package areahint.classic.fml;

import areahint.classic.ClassicClientSettings;
import areahint.classic.ClassicEditor;
import areahint.classic.ClassicHud;
import areahint.classic.ClassicLocalWorld;
import areahint.classic.ClassicMenu;
import areahint.classic.ClassicSounds;
import areahint.titleeditor.TitleSound;
import areahint.classic.ClassicClientLog;
import net.minecraft.client.util.InputMappings;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.client.MainWindow;
import net.minecraft.client.Minecraft;
import net.minecraft.client.audio.ISound;
import net.minecraft.client.audio.SimpleSound;
import net.minecraft.client.audio.SoundHandler;
import net.minecraft.resources.IResource;
import net.minecraft.util.SoundCategory;
import net.minecraft.client.gui.screen.ControlsScreen;
import net.minecraft.client.gui.screen.ReadBookScreen;
import net.minecraft.client.resources.I18n;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.ListNBT;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.SoundEvent;
import net.minecraft.util.text.ITextComponent;
import net.minecraft.util.text.StringTextComponent;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import net.minecraftforge.registries.ForgeRegistries;
import java.io.IOException;

/** 客户端按个人设置绘制服务端提供的提示，并在只读书本中展示域名描述。 */
final class ClientPresentation {
    static final ClassicHud HUD=new ClassicHud();
    static final ClassicLocalWorld LOCAL=new ClassicLocalWorld();
    static final areahint.classic.ClassicApiClient API = new areahint.classic.ClassicApiClient();
    static final areahint.classic.ClassicWorldCache CACHE=new areahint.classic.ClassicWorldCache();
    private static String title="";
    private static long started, waitSince;
    private static boolean local, policy, enabled, debug;
    private static String fallbackTitle,fallbackColor,fallbackSignature;
    private static InputMappings.Input binding;
    static ReadBookScreen description;

    static void setupAudio() {
        Minecraft mc=Minecraft.getInstance();
        HUD.audio(new TitleSound(mc.gameDir.toPath().resolve("areas-hint"),(namespace,path) -> {
            IResource file=mc.getResourceManager().getResource(new ResourceLocation(namespace,path));
            return ClassicSounds.stream(file,file.getInputStream());
        },(id,volume,pitch) -> {
            ResourceLocation key=new ResourceLocation(id);
            SoundHandler handler=mc.getSoundHandler();
            if (handler.getAccessor(key)==null) return null;
            // 仅回收这个事件实例，保留同一时刻播放的同名游戏音效。
            ISound event=new SimpleSound(key,SoundCategory.PLAYERS,volume,pitch,false,0,
                    ISound.AttenuationType.NONE,0,0,0,true);
            handler.play(event);
            return () -> handler.stop(event);
        }),() -> mc.gameSettings.getSoundLevel(SoundCategory.MASTER)*mc.gameSettings.getSoundLevel(SoundCategory.PLAYERS));
    }

    static String label(String key) {
        String text=ClassicClientSettings.translate(key);
        return text==null ? I18n.format(key) : text;
    }

    static void clear() {
        HUD.clearDisplay();
        ClassicClientLog.reset();
        title=""; started=0;
    }

    static void reset() {
        clear();
        CACHE.reset();
        LOCAL.reset();
        local=policy=enabled=false;
        Minecraft mc=Minecraft.getInstance();
        if (mc.gameSettings!=null) ClassicClientSettings.followLanguage(mc.gameSettings.language);
        waitSince=System.nanoTime();
        fallbackTitle=fallbackColor=fallbackSignature=null;
        description=null;
    }

    static void policy(String value) {
        JsonObject data=new JsonParser().parse(value).getAsJsonObject();
        Minecraft mc=Minecraft.getInstance();
        CACHE.policy(mc.gameDir,mc.getCurrentServerData()==null ? null : mc.getCurrentServerData().serverIP,
                mc.isIntegratedServerRunning(),ClientPlatform.dimension(mc),data);
        policy=true; local=false;
        fallbackTitle=field(data,"title");
        fallbackColor=field(data,"color");
        fallbackSignature=field(data,"signature");
        enabled=data.get("enabled").getAsBoolean();
        if (!enabled) clear();
    }

    static void applySettings() {
        Minecraft mc=Minecraft.getInstance();
        if (mc.gameSettings!=null) ClassicClientSettings.followLanguage(mc.gameSettings.language);
        if (policy && !local && enabled!=ClassicClientSettings.get().isEnabled() && mc.player!=null)
            mc.player.sendChatMessage(ClassicClientSettings.get().isEnabled() ? "/areahint on" : "/areahint off");
        int code=ClassicClientSettings.get().getRecordKey();
        binding=code>=-100 && code<=-2 ? InputMappings.Type.MOUSE.getOrMakeInput(code+100)
                : InputMappings.Type.KEYSYM.getOrMakeInput(code);
        ClientEditor.RECORD.bind(binding);
        net.minecraft.client.settings.KeyBinding.resetKeyBindingArrayAndHash();
        ClientEditor.boundaries=ClassicClientSettings.get().isBoundVizEnabled();
        if (!ClassicClientSettings.get().isEnabled()) clear();
        sendFrequency();
    }

    static void setEnabled(boolean value) {
        try { ClassicClientSettings.enabled(value); }
        catch (IOException e) { ClientEditor.notify("vizedit.error.storage"); }
        if (!value) clear();
    }

    static void setBounds(boolean value) {
        try { ClassicClientSettings.bounds(value); }
        catch (IOException e) { ClientEditor.notify("vizedit.error.storage"); }
        ClientEditor.boundaries=ClassicClientSettings.get().isBoundVizEnabled();
    }

    static void tick(Minecraft mc,String dimension) {
        if (mc.player==null || dimension==null) return;
        InputMappings.Input nativeKey=ClientEditor.RECORD.getKey();
        if (binding!=nativeKey) {
            binding=nativeKey;
            int code=binding.getKeyCode();
            if (binding.getType()==InputMappings.Type.MOUSE) code-=100;
            try { ClassicClientSettings.recordKey(code); }
            catch (IOException e) { ClientEditor.notify("vizedit.error.storage"); }
        }
        ClassicEditor model=ClassicEditor.CLIENT;
        long now=System.nanoTime();
        if (local && ClientPlatform.peer(mc)) {
            ClientEditor.leavePersonal();
            local=false;
            LOCAL.reset();
        }
        if (!local && !policy && model.dimension()==null && now-waitSince>500_000_000L
                && !mc.isIntegratedServerRunning() && !ClientPlatform.peer(mc) && mc.getCurrentServerData()!=null) {
            waitSince=now;
            try {
                LOCAL.load(model,mc.gameDir,mc.getCurrentServerData().serverIP,mc.player.getUniqueID(),dimension);
                local=true;
                fallbackTitle=LOCAL.title(); fallbackColor=LOCAL.color();
            } catch (IOException | RuntimeException e) {
                org.apache.logging.log4j.LogManager.getLogger("areas_hint").warn("读取本地域名失败",e);
            }
        }
        API.tick(mc.player.getUniqueID(),mc.player,dimension,local ? LOCAL.title() : fallbackTitle,local,
                ClientPlatform.x(mc),ClientPlatform.y(mc),ClientPlatform.z(mc),local ? LOCAL.color() : fallbackColor,
                local ? LOCAL.signature() : fallbackSignature,mc.player.getHealth() <= 0);
        HUD.pause(mc.isGamePaused(),now);
        if (!(local || policy && enabled) || !ClassicClientSettings.get().isEnabled()
                || !dimension.equals(model.dimension()) || !HUD.due(now)) return;
        String name=model.areaNameAt(ClientPlatform.x(mc),ClientPlatform.y(mc),ClientPlatform.z(mc));
        if (HUD.update(model,name,fallbackTitle,fallbackColor,now)) playSound(mc);
        title=HUD.title(); started=HUD.started();
        if (debug) {
            String report="[AREA_DETECTION] "+dimension+"  "+title+"  ("+(int)Math.floor(ClientPlatform.x(mc))+", "+(int)Math.floor(ClientPlatform.y(mc))+", "+(int)Math.floor(ClientPlatform.z(mc))+")";
            mc.ingameGUI.getChatGUI().printChatMessage(new StringTextComponent(report));
            org.apache.logging.log4j.LogManager.getLogger("areas_hint").debug(report);
        }
    }

    static boolean local() { return local; }

    static boolean localCommand(String command) {
        if (!("/areahint".equals(command) || command.startsWith("/areahint "))) return false;
        Minecraft mc=Minecraft.getInstance();
        if ("/areahint api actions".equals(command.trim())) {
            mc.ingameGUI.getChatGUI().printChatMessage(new StringTextComponent(areahint.api.internal.QuickActions.report()));
            return true;
        }
        if ("/areahint fields".equals(command) || command.startsWith("/areahint fields ")) {
            areahint.classic.ClassicApiClient.fields("/areahint fields",command.substring("/areahint fields".length()).trim(),
                    line -> mc.ingameGUI.getChatGUI().printChatMessage(new StringTextComponent(line)));
            return true;
        }
        if (!local) {
            if (mc.player==null || mc.getCurrentServerData()==null || mc.isIntegratedServerRunning() || ClientPlatform.peer(mc)) return false;
            // 个人文件仍在加载时，不能把手输的域名或完整 JSON 发给远端。
            ClientEditor.notify("xaero.areahint.loading.title");
            return true;
        }
        String body=command.substring(9).trim();
        String[] words=body.split("\\s+");
        String name=body.isEmpty() ? "help" : words[0];
        if (!ClientEditor.canEditPersonal(mc)) { ClientEditor.notify("vizedit.client.invalid_session"); return true; }
        if (ClassicMenu.requiresServer(name)) { ClientEditor.notify("command.message.general_19"); return true; }
        if ("help".equals(name) || "settings".equals(name)) mc.displayGuiScreen(new CommandMenu(body.isEmpty() ? null : name));
        else if (areahint.classic.ClassicEasyAdd.isCommand(name)) {
            ClientEditor.easy("crosshairadd".equals(name), java.util.Arrays.copyOfRange(words,1,words.length));
        } else if ("editviz".equals(name) || "vizedit".equals(name)) {
            ClientEditor.open(false);
        } else if ("add".equals(name)) {
            if (words.length==1) mc.displayGuiScreen(new CommandMenu("add"));
            else try {
                LOCAL.add(ClassicEditor.CLIENT,body.substring(3).trim(),mc.player.getGameProfile().getName());
                ClientEditor.notify("vizedit.message.saved");
            } catch (IOException | RuntimeException invalid) { ClientEditor.notify(ClassicLocalWorld.error(invalid)); }
        } else if ("off".equals(name) || "on".equals(name)) {
            setEnabled("on".equals(name));
            ClientEditor.notify("on".equals(name) ? "command.button.area" : "command.error.area");
        } else if ("boundviz".equals(name)) {
            setBounds(!ClientEditor.boundaries);
            ClientEditor.notify(ClientEditor.boundaries ? "boundviz.message.boundary.visualization_2" : "boundviz.message.boundary.visualization");
        } else if ("description".equals(name)) {
            try { book(LOCAL.book(ClassicEditor.CLIENT,ClientPlatform.x(mc),ClientPlatform.y(mc),ClientPlatform.z(mc)).toString()); }
            catch (IOException e) { ClientEditor.notify("vizedit.error.storage"); }
        } else if ("reload".equals(name)) {
            try { ClassicClientSettings.load(mc.gameDir); applySettings(); }
            catch (IOException e) { ClientEditor.notify("vizedit.error.storage"); }
            clear(); local=false; waitSince=System.nanoTime()-31_000_000_000L;
            ClassicEditor.CLIENT.reset();
        } else if (ClassicClientSettings.supports(name) || "debug".equals(name) || "replacebutton".equals(name))
            configure(body);
        else try {
            return LOCAL.command(ClassicEditor.CLIENT,words,mc.player.getGameProfile().getName(),
                    line -> mc.ingameGUI.getChatGUI().printChatMessage(new StringTextComponent(line)));
        } catch (IOException | RuntimeException invalid) { ClientEditor.notify(ClassicLocalWorld.error(invalid)); }
        return true;
    }

    static boolean personalInput(String message) {
        Minecraft mc=Minecraft.getInstance();
        if (!local || message.startsWith("/") || !ClientEditor.canEditPersonal(mc)) return false;
        try {
            return LOCAL.chat(ClassicEditor.CLIENT,message,mc.player.getGameProfile().getName(),
                    line -> mc.ingameGUI.getChatGUI().printChatMessage(new StringTextComponent(line)));
        } catch (IOException | RuntimeException invalid) {
            ClientEditor.notify(ClassicLocalWorld.error(invalid));
            return true;
        }
    }

    static void hint(String value) {
        if (policy || !ClassicClientSettings.get().isEnabled()) return;
        JsonObject data=new JsonParser().parse(value).getAsJsonObject();
        String name=field(data,"name");
        long now=System.nanoTime();
        if (ClassicEditor.CLIENT.dimension()!=null) {
            if (HUD.update(ClassicEditor.CLIENT,name,plain(field(data,"title")),field(data,"color"),now)) playSound(Minecraft.getInstance());
        } else {
            HUD.fromPacket(plain(field(data,"title")),field(data,"color"),plain(field(data,"subtitle")),field(data,"subtitlecolor"),now);
            playSound(Minecraft.getInstance());
        }
        title=HUD.title(); started=HUD.started();
    }

    private static String plain(String text) { return text==null ? "" : text.replaceAll("(?i)§[0-9a-fk-or]",""); }
    private static String field(JsonObject data,String key) {
        return data.has(key) && data.get(key).isJsonPrimitive() ? data.get(key).getAsString() : null;
    }
    private static void playSound(Minecraft mc) {
        if (HUD.customSound()) return;
        String sound=ClassicClientSettings.get().getSoundEvent();
        if (mc.player!=null && !"none".equals(sound)) {
            SoundEvent event=ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation(sound));
            if (event!=null) mc.player.playSound(event,ClassicClientSettings.get().getSoundLevel(),ClassicClientSettings.get().getSoundPitch());
        }
    }

    static void render(Minecraft mc, RenderGameOverlayEvent.Post event, MainWindow window, boolean recording) {
        int w = window.getScaledWidth(), h = window.getScaledHeight();
        if (recording) {
            int count = ClassicEditor.CLIENT.draft().getAsJsonArray("vertices").size();
            ClientPlatform.hud(mc,event,label("commandui.easyadd.record.count").replace("{0}",String.valueOf(count)),
                    w/2,h-58,1,0xffffffff);
        }
        if (ClassicClientSettings.get().isEnabled()) {
            FONT.event=event;
            long now=System.nanoTime();
            HUD.pause(mc.isGamePaused(),now);
            try { HUD.render(FONT,w,h,now,"CPU".equals(ClassicClientSettings.get().getHintRender())); }
            finally { FONT.event=null; }
        }
    }

    private static final GameFont FONT=new GameFont();
    private static final class GameFont implements ClassicHud.Painter {
        RenderGameOverlayEvent.Post event;
        public int width(String value) { return Minecraft.getInstance().fontRenderer.getStringWidth(value); }
        public int fontHeight() { return Minecraft.getInstance().fontRenderer.FONT_HEIGHT; }
        public void text(String value,float x,float y,float scale,int color) { ClientPlatform.hudText(event,value,x,y,scale,color); }
        public void glyph(String value,float x,float y,float scale,int color,boolean shadow) {
            ClientPlatform.hudText(event,value,x,y,scale,color,shadow);
        }
        public void box(float x,float y,float w,float h,int color) { ClientPlatform.hudBox(event,x,y,w,h,color); }
    }

    static void configure(String value) {
        Minecraft mc = Minecraft.getInstance();
        String[] args = value.trim().split("\\s+");
        if (args.length==1 && (ClassicClientSettings.supports(args[0]) || "replacebutton".equals(args[0]))) {
            mc.displayGuiScreen(new CommandMenu(args[0]));
            return;
        }
        if ("debug".equals(args[0])) {
            if (args.length==1) debug=!debug;
            else if ("on".equals(args[1]) || "off".equals(args[1])) debug="on".equals(args[1]);
            ClientEditor.notify(debug ? "debug.hint.general" : "debug.hint.general_2");
            return;
        }
        if ("replacebutton".equals(args[0])) {
            if (mc.currentScreen instanceof CommandMenu) ((CommandMenu)mc.currentScreen).keyDecision(args[1]);
            return;
        }
        try {
            if ("replacesoundevent".equals(args[0])) {
                if (args.length>=3 && "select".equals(args[1]) && !ForgeRegistries.SOUND_EVENTS.containsKey(new ResourceLocation(args[2])))
                    throw new IllegalArgumentException(args[2]);
                java.util.List<String> ids = new java.util.ArrayList<>();
                for (ResourceLocation id : ForgeRegistries.SOUND_EVENTS.getKeys()) ids.add(id.toString());
                java.util.List<String> choices = areahint.classic.ClassicSounds.browse(args,ids);
                if (choices != null) {
                    for (String line : choices) {
                        StringTextComponent text = new StringTextComponent(line);
                        if (line.startsWith("/areahint ")) text.setStyle(text.getStyle().setClickEvent(new net.minecraft.util.text.event.ClickEvent(
                                net.minecraft.util.text.event.ClickEvent.Action.SUGGEST_COMMAND,line)));
                        mc.ingameGUI.getChatGUI().printChatMessage(text);
                    }
                    return;
                }
            }
            String result = ClassicClientSettings.apply(args);
            if ("language".equals(args[0])) applySettings();
            mc.ingameGUI.getChatGUI().printChatMessage(new StringTextComponent(args[0] + " = " + result));
            if ("frequency".equals(args[0])) sendFrequency();
        } catch (IllegalArgumentException | IOException invalid) {
            ClientEditor.notify("vizedit.error.invalid");
        }
    }

    static void sendFrequency() {
        if (!local && ClassicEditor.CLIENT.dimension() != null && ClientPlatform.peer(Minecraft.getInstance())) EditorChannel.toServer("frequency",ClassicEditor.CLIENT.dimension(),
                String.valueOf(ClassicClientSettings.get().getFrequency()));
    }

    static void book(String value) {
        JsonObject packet = new JsonParser().parse(value).getAsJsonObject();
        ItemStack stack = new ItemStack(Items.WRITTEN_BOOK);
        String name = packet.get("title").getAsString();
        String body = packet.get("text").getAsString();
        stack.getOrCreateTag().putString("title",name.substring(0,Math.min(32,name.length())));
        stack.getOrCreateTag().putString("author","Areas Hint");
        ListNBT pages = new ListNBT();
        if (body.trim().isEmpty()) body = label("description.book.no_description");
        int offset = 0;
        while (offset < body.length()) {
            int end = Math.min(body.length(),offset+240);
            if (end < body.length() && Character.isHighSurrogate(body.charAt(end-1))) end--;
            pages.add(ClientPlatform.page(ITextComponent.Serializer.toJson(new StringTextComponent(body.substring(offset,end)))));
            offset = end;
        }
        stack.getOrCreateTag().put("pages",pages);
        description = new ReadBookScreen(new ReadBookScreen.WrittenBookInfo(stack));
        Minecraft.getInstance().displayGuiScreen(description);
    }
}
