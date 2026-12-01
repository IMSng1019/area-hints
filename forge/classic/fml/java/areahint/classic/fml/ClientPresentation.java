package areahint.classic.fml;

import areahint.classic.ClassicClientSettings;
import areahint.classic.ClassicEditor;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.client.MainWindow;
import net.minecraft.client.Minecraft;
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
    private static String title = "", subtitle = "";
    private static String titleColor, subtitleColor;
    private static long started;
    static ReadBookScreen description;

    static String label(String key) {
        if (ClassicClientSettings.get().isLanguageLocked()) {
            String text = areahint.classic.ClassicLanguage.lookup(ClassicClientSettings.get().getLanguage(),key);
            if (text != null) return text;
        }
        return I18n.format(key);
    }

    static void clear() { title=""; subtitle=""; started=0; }

    static void hint(String value) {
        JsonObject data = new JsonParser().parse(value).getAsJsonObject();
        String name = data.has("name") && data.get("name").isJsonPrimitive() ? data.get("name").getAsString() : null;
        title = plain(ClassicClientSettings.title(data.get("title").getAsString(),name,ClassicEditor.CLIENT.areas()));
        subtitle = plain(data.get("subtitle").getAsString());
        titleColor = field(data,"color");
        subtitleColor = field(data,"subtitlecolor");
        started = System.nanoTime();
        Minecraft mc = Minecraft.getInstance();
        String sound = ClassicClientSettings.get().getSoundEvent();
        if (mc.player != null && sound != null && !"none".equals(sound)) {
            SoundEvent event = ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation(sound));
            if (event != null) mc.player.playSound(event,ClassicClientSettings.get().getSoundLevel(),ClassicClientSettings.get().getSoundPitch());
        }
    }

    static void render(Minecraft mc, RenderGameOverlayEvent.Post event, MainWindow window, boolean recording) {
        int w = window.getScaledWidth(), h = window.getScaledHeight();
        if (recording) {
            int count = ClassicEditor.CLIENT.draft().getAsJsonArray("vertices").size();
            ClientPlatform.hud(mc,event,label("commandui.easyadd.record.count").replace("{0}",String.valueOf(count)),
                    w/2,h-58,1,0xffffffff);
        }
        double tick = (System.nanoTime()-started)/50_000_000d;
        if (!ClassicClientSettings.get().isEnabled() || title.isEmpty() || tick > 70) return;
        int alpha = (int)(255*Math.max(0,Math.min(1,Math.min(tick/10,(70-tick)/10))));
        if (alpha < 4) return;
        int color = (alpha << 24) | 0xffffff;
        draw(mc,event,title,w/2,h/2-13,false,color,titleColor);
        if (!subtitle.isEmpty()) draw(mc,event,subtitle,w/2,h/2+12,true,color,subtitleColor);
    }

    private static String field(JsonObject data,String key) {
        return data.has(key) && data.get(key).isJsonPrimitive() ? data.get(key).getAsString() : "#ffffff";
    }
    private static String plain(String text) { return text.replaceAll("(?i)§[0-9a-fk-or]",""); }

    private static void draw(Minecraft mc,RenderGameOverlayEvent.Post event,String text,int x,int y,
                             boolean secondary,int color,String colorSpec) {
        float scale = ClassicClientSettings.scale(secondary);
        long time = System.currentTimeMillis();
        for (String line : ClassicClientSettings.lines(text)) {
            if ("CPU".equals(ClassicClientSettings.get().getHintRender())) {
                areahint.classic.ClassicCpuTitle.draw(secondary ? 1 : 0,line,x,y,scale,color,colorSpec,time);
            } else if (colorSpec.endsWith("_CHAR")) {
                float left = x - mc.fontRenderer.getStringWidth(line)*scale/2;
                int index = 0;
                for (int i=0;i<line.length();) {
                    int end = i+Character.charCount(line.codePointAt(i));
                    String glyph = line.substring(i,end);
                    i=end;
                    float advance = mc.fontRenderer.getStringWidth(glyph)*scale;
                    int rgb = ClassicClientSettings.rgb(colorSpec,time,index++);
                    ClientPlatform.hud(mc,event,glyph,Math.round(left+advance/2),y,scale,(color&0xff000000)|rgb);
                    left+=advance;
                }
            } else {
                int rgb = ClassicClientSettings.rgb(colorSpec,time,0);
                ClientPlatform.hud(mc,event,line,x,y,scale,(color&0xff000000)|rgb);
            }
            y += Math.ceil(scale*11);
        }
    }

    static void configure(String value) {
        Minecraft mc = Minecraft.getInstance();
        String[] args = value.trim().split("\\s+");
        if ("replacebutton".equals(args[0])) {
            mc.displayGuiScreen(new ControlsScreen(mc.currentScreen,mc.gameSettings));
            return;
        }
        try {
            if ("replacesoundevent".equals(args[0])) {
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
            mc.ingameGUI.getChatGUI().printChatMessage(new StringTextComponent(args[0] + " = " + result));
            if ("frequency".equals(args[0])) sendFrequency();
        } catch (IllegalArgumentException | IOException invalid) {
            ClientEditor.notify("vizedit.error.invalid");
        }
    }

    static void sendFrequency() {
        if (ClassicEditor.CLIENT.dimension() != null) EditorChannel.toServer("frequency",ClassicEditor.CLIENT.dimension(),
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
