package areahint.classic;

import com.google.gson.*;
import java.io.File;
import java.io.IOException;
import java.util.Arrays;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiControls;
import net.minecraft.client.gui.GuiScreenBook;
import net.minecraft.client.resources.I18n;
import net.minecraft.entity.Entity;
import org.lwjgl.opengl.GL11;

/** 已安装客户端的标题、音效、原版书本与个人设置。 */
final class LegacyPersonal {
    static final areahint.classic.xaero.ClassicXaero.Text MAP_TEXT = new areahint.classic.xaero.ClassicXaero.Text() {
        public int width(String text) { return LegacyClientEvents.font().getStringWidth(text); }
        public String translate(String key) {
            if (ClassicClientSettings.get().isLanguageLocked()) {
                String text = ClassicLanguage.lookup(ClassicClientSettings.get().getLanguage(),key);
                if (text!=null) return text;
            }
            return I18n.format(key,"%s");
        }
        public void draw(String text,int x,int y,int color) { LegacyClientEvents.font().drawStringWithShadow(text,x,y,color); }
    };
    private static String title = "", subtitle = "";
    private static boolean debug;
    private static long started;
    private static long sampled;
    private static String lastKey;
    private static String fallbackTitle = "", fallbackSubtitle = "";
    private static String titleColor, subtitleColor;
    private static boolean enabled;

    static void reset() {
        sampled=0; lastKey=null; title=""; subtitle=""; enabled=false;
    }

    static void load(File gameDir) {
        try { ClassicClientSettings.load(gameDir); }
        catch (IOException e) { org.apache.logging.log4j.LogManager.getLogger("areas_hint").warn("读取个人设置失败",e); }
    }

    static boolean message(String action, String data) {
        switch (action) {
            case "menu":
                Minecraft.getMinecraft().displayGuiScreen(new LegacyMenuScreen());
                return true;
            case "policy":
                JsonObject hint = new JsonParser().parse(data).getAsJsonObject();
                enabled = hint.get("enabled").getAsBoolean();
                fallbackTitle = text(hint,"title");
                fallbackSubtitle = text(hint,"subtitle");
                if (!enabled) { title=""; subtitle=""; lastKey=null; }
                return true;
            case "clear": title = ""; subtitle = ""; return true;
            case "book":
                JsonObject book = new JsonParser().parse(data).getAsJsonObject();
                String body = text(book,"body");
                LegacyClientEvents.book(text(book,"title"), body.isEmpty() ? tr("description.book.no_description") : body);
                return true;
            case "setting":
                String[] args = args(data);
                if (args.length == 0) return true;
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
                    mc.displayGuiScreen(new GuiControls(mc.currentScreen,mc.gameSettings));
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
                        LegacyClientEvents.literal(args[0] + " = " + value);
                    } catch (IOException | IllegalArgumentException e) {
                        LegacyClientEvents.status("command.error.general_2"," " + e.getMessage());
                    }
                }
                return true;
            case "easy":
                try {
                    String result = ClassicEasyAdd.apply(ClassicEditor.CLIENT,args(data),LegacyClientEvents.player().posY);
                    if ("record".equals(result)) LegacyEditorClient.recordOutside();
                    else if ("save".equals(result)) LegacyEditorClient.save();
                    else if ("cancel".equals(result)) { LegacyEditorClient.recording = false; LegacyEditorClient.close(); }
                    else if ("properties".equals(result)) {
                        LegacyEditorClient.open(false);
                        ((LegacyEditorScreen) Minecraft.getMinecraft().currentScreen).properties();
                    } else LegacyEditorClient.open(false);
                } catch (IllegalArgumentException e) { LegacyClientEvents.status("vizedit.client.invalid_fields"); }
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
        if (ClassicClientSettings.get().isLanguageLocked()) {
            String translated = LegacyMessages.translate(ClassicClientSettings.get().getLanguage(),key);
            if (translated != null) return translated;
        }
        return I18n.format(key);
    }

    static void hud(int width,int height,float partial) {
        long now = System.nanoTime();
        Entity player = LegacyClientEvents.player();
        if (enabled && player!=null && ClassicEditor.CLIENT.dimension()!=null && now - sampled >= 1e9/ClassicClientSettings.get().getFrequency()) {
            sampled = now;
            double x=player.lastTickPosX+(player.posX-player.lastTickPosX)*partial;
            double y=player.lastTickPosY+(player.posY-player.lastTickPosY)*partial;
            double z=player.lastTickPosZ+(player.posZ-player.lastTickPosZ)*partial;
            ClassicAreas.Hint hint = ClassicEditor.CLIENT.hintAt(x,y,z);
            String display = hint == null ? fallbackTitle : hint.title;
            String sub = hint == null ? fallbackSubtitle : hint.subtitle;
            String key = display+"\u0000"+sub+"\u0000"+ClassicClientSettings.get().getTitleStyle();
            if (!key.equals(lastKey)) {
                String areaName = ClassicEditor.CLIENT.areaNameAt(x,y,z);
                title = ClassicClientSettings.title(display,areaName,ClassicEditor.CLIENT.areas());
                titleColor = null;
                subtitleColor = null;
                for (JsonObject record : ClassicEditor.CLIENT.areas()) {
                    if (areaName != null && areaName.equals(ClassicArea.string(record,"name"))) {
                        titleColor = ClassicArea.string(record,"color");
                        subtitleColor = ClassicArea.string(record,"subtitlecolor");
                        break;
                    }
                }
                if (title==null) title="";
                subtitle = sub==null ? "" : sub;
                lastKey=key; started=now;
                String sound=ClassicClientSettings.get().getSoundEvent();
                if (!title.isEmpty() && !"none".equals(sound)) LegacyClientEvents.sound(sound,ClassicClientSettings.get().getSoundLevel(),ClassicClientSettings.get().getSoundPitch());
            }
        }
        if (debug && LegacyClientEvents.player() != null) {
            Entity p = LegacyClientEvents.player();
            LegacyClientEvents.font().drawStringWithShadow("Areas Hint  X " + (int)p.posX + "  Y " + (int)p.posY + "  Z " + (int)p.posZ,5,5,0xffffffff);
        }
        long elapsed = System.nanoTime()-started;
        if (title.isEmpty() || elapsed >= 4_250_000_000L) return;
        int alpha = (int)Math.min(255,Math.min(elapsed / 2_000_000L,(4_250_000_000L-elapsed)/3_000_000L));
        if (alpha < 5) return;
        int color = (alpha << 24) | 0xffffff;
        int y=draw(0,title,width/2,height/2-12,ClassicClientSettings.scale(false),color,titleColor);
        draw(1,subtitle,width/2,y+2,ClassicClientSettings.scale(true),color,subtitleColor);
    }

    private static int draw(int slot,String text,int x,int y,float scale,int color,String spec) {
        for (String line : ClassicClientSettings.lines(text)) {
            if (!line.isEmpty()) drawLine(slot,line,x,y,scale,color,spec);
            y += (int)Math.ceil(10*scale);
            slot += 2;
        }
        return y;
    }

    private static void drawLine(int slot,String line,int x,int y,float scale,int color,String spec) {
        long millis=System.currentTimeMillis();
        String plain = line.replaceAll("§[0-9a-fA-Fk-orK-OR]","");
        int rgb = spec == null ? color : (color & 0xff000000) | ClassicClientSettings.rgb(spec,millis,0);
        if ("CPU".equals(ClassicClientSettings.get().getHintRender())) {
            ClassicCpuTitle.draw(slot,plain,x,y,scale,rgb,spec,millis);
            return;
        }
        GL11.glPushMatrix();
        try {
            GL11.glTranslatef(x,y,0);
            GL11.glScalef(scale,scale,1);
            int dx=-LegacyClientEvents.font().getStringWidth(plain)/2;
            if (spec!=null && spec.endsWith("_CHAR")) {
                int ordinal=0;
                for (int i=0;i<plain.length();) {
                    int cp=plain.codePointAt(i);
                    String glyph=new String(Character.toChars(cp));
                    int tint=(color&0xff000000) | ClassicClientSettings.rgb(spec,millis,ordinal++);
                    LegacyClientEvents.font().drawStringWithShadow(glyph,dx,0,tint);
                    dx+=LegacyClientEvents.font().getStringWidth(glyph);
                    i+=Character.charCount(cp);
                }
            } else LegacyClientEvents.font().drawStringWithShadow(spec==null ? line : plain,dx,0,rgb);
        } finally { GL11.glPopMatrix(); }
    }
}
