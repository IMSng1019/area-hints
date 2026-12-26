package areahint.classic;

import areahint.data.ConfigData;
import areahint.titleeditor.TitleProject;
import areahint.titleeditor.TitleSound;
import com.google.gson.*;
import java.nio.file.Path;
import java.util.UUID;

/** 验证面板从实际按钮到服务端会话与配置文件的完整往返。 */
final class ClassicMenuTest {
    private static final String DIM = "minecraft:overworld";

    static void verify(Path game) throws java.io.IOException {
        UUID owner = UUID.randomUUID(), admin = UUID.randomUUID();
        ClassicAreas areas = ClassicAreas.open(game.resolve("config").toFile(), "menu-test");
        ClassicServerSettings.load(game.resolve("config").toFile(),"survival");
        ClassicEditor model = new ClassicEditor();
        model.load(DIM, "[]");
        model.select(null);
        model.draft().addProperty("name","北城 <A>");
        model.record(0,0); model.record(10,0); model.record(10,10);
        String id = areas.submitEdit(DIM,model.request(),owner,"owner",false);
        JsonObject list = request(areas,admin,true,"approval list");
        check(list.getAsJsonArray("requests").get(0).getAsJsonObject().get("id").getAsString().equals(id));
        check(request(areas,owner,false,"approval list").getAsJsonArray("requests").size()==1);
        check(request(areas,UUID.randomUUID(),false,"approval list").getAsJsonArray("requests").size()==0);
        check(request(areas,UUID.randomUUID(),false,"approval show "+id).has("error"));
        JsonObject detail = request(areas,admin,true,"approval show "+id);
        check(detail.getAsJsonObject("detail").getAsJsonArray("after").size()==1);
        check(!request(areas,admin,true,"approval approve "+id+" 0 通过").has("error"));
        check(request(areas,admin,true,"approval reject "+id+" 0").has("error"));
        check(request(areas,owner,false,"approval show "+id).getAsJsonObject("detail").getAsJsonArray("history").size()==1);
        check(request(areas,admin,true,"approval list").getAsJsonArray("requests").size()==1);
        request(areas,admin,true,"rename select 北城 <A>");
        check(ClassicCommands.chatInput(areas,DIM,admin,"正常的公开聊天")==null);
        request(areas,admin,true,"rename name 南城");
        request(areas,admin,true,"rename confirm");
        check(areas.area(DIM,"南城")!=null);
        check(request(areas,owner,false,"serverlanguage en_us").has("error"));
        request(areas,owner,false,"recolor select 南城");
        request(areas,owner,false,"recolor color #010203");
        String pending=request(areas,owner,false,"recolor confirm").getAsJsonArray("lines").get(0).getAsString();
        String revisionId=pending.substring(pending.lastIndexOf(' ')+1);
        request(areas,admin,true,"approval return "+revisionId+" 0 第一行\n第二行");
        check(!request(areas,owner,false,"approval edit "+revisionId+" 1").has("error"));
        request(areas,owner,false,"recolor select 南城");
        request(areas,owner,false,"recolor color #020304");
        request(areas,owner,false,"recolor confirm");
        JsonObject revised=request(areas,owner,false,"approval show "+revisionId).getAsJsonObject("detail");
        check(revised.get("revision").getAsInt()==2 && "pending".equals(revised.get("status").getAsString()));
        check("第一行\n第二行".equals(revised.getAsJsonArray("history").get(0).getAsJsonObject().get("comment").getAsString()));
        request(areas,admin,true,"approval return "+revisionId+" 2 再确认");
        check(!request(areas,owner,false,"approval resubmit "+revisionId+" 3 已复核").has("error"));
        check(!request(areas,admin,true,"approval approve "+revisionId+" 4").has("error"));
        walkScreens(game,areas,admin);
    }

    private static void walkScreens(Path game,ClassicAreas areas,UUID id) throws java.io.IOException {
        ClassicClientSettings.load(game.toFile());
        ClassicHud hud=new ClassicHud();
        TitleSound sound=new TitleSound(game.resolve("areas-hint"),(namespace,path) -> null,(event,level,pitch) -> null);
        hud.audio(sound,() -> 1);
        final ClassicMenuFlow[] screen=new ClassicMenuFlow[1];
        final boolean[] personal={false};
        final boolean[] inWorld={false};
        screen[0]=new ClassicMenuFlow(new ClassicMenuFlow.Host() {
            public boolean personal() { return personal[0]; }
            public boolean inWorld() { return inWorld[0]; }
            public String translate(String key) { return key; }
            public boolean request(String body) {
                screen[0].receive(ClassicMenuServer.handle(areas,DIM,id,"admin",true,body)); return true;
            }
            public void command(String command) { throw new AssertionError("图形流程跳回聊天栏 "+command); }
            public void close() {}
            public void applySettings() {}
            public ClassicHud hud() { return hud; }
            public Iterable<String> soundIds() { return java.util.Arrays.asList("minecraft:note.pling"); }
            public String keyName(int key) { return String.valueOf(key); }
            public void previewSound(String id,float pitch) {}
        });
        ClassicMenuFlow ui=screen[0];
        ui.start(null,null);
        click(ui,"commandui.button.settings");
        scenePreview(ui,inWorld);
        click(ui,"screen.areahint.config.font");
        ui.page.submit.accept(game.resolve("missing.ttf").toString());
        check(ui.status.equals("screen.areahint.config.font.invalid"));
        ui.back();
        double initial=ClassicClientSettings.get().getFrequency();
        String hideParentTitle = "screen.areahint.config.hide_parent_title_on_return";
        click(ui,hideParentTitle);
        click(ui,"screen.areahint.config.frequency"); ui.page.submit.accept("12.5");
        check(ClassicClientSettings.get().getFrequency()==initial);
        click(ui,"screen.areahint.config.cancel");
        check(!ClassicClientSettings.get().shouldHideParentTitleOnReturn());
        click(ui,"commandui.button.settings");
        click(ui,hideParentTitle);
        click(ui,"screen.areahint.config.frequency"); ui.page.submit.accept("12.5");
        titleEditor(ui,initial);
        click(ui,"screen.areahint.config.done");
        ClassicClientSettings.load(game.toFile());
        check(ClassicClientSettings.get().getFrequency()==12.5);
        check(ClassicClientSettings.get().shouldHideParentTitleOnReturn());
        check(ClassicClientSettings.get().getTitleProject().timing().holdMs()==5000);
        customTitleStyle(ui,sound);
        verifyDimensionNameSettings(game, ui);
        check(ClassicClientSettings.get().getTitleProject()==null);
        check(!ClassicClientSettings.get().shouldHideParentTitleOnReturn());
        click(ui,"commandui.button.commands");
        ClassicMenuFlow.Page beforeDenial=ui.page;
        ui.server("approval show "+UUID.randomUUID());
        check(ui.page==beforeDenial && !ui.status.isEmpty());
        ui.page.text="ａｄｄｄｅｓｃｒｉｐｔｉｏｎ";
        check(ui.page.visible().stream().anyMatch(row -> row.label.endsWith("/areahint adddescription")));
        ui.command("adddescription"); click(ui,"南城");
        check(ui.page.multiline);
        ClassicMenuLayout layout=new ClassicMenuLayout(ui,new ClassicMenuLayout.Paint() {
            public void box(int l,int t,int r,int b,int c) {}
            public void text(String v,int x,int y,int c) {}
            public int width(String text) { return text.length()*6; }
            public String trim(String text,int w) { return text.substring(0,Math.min(text.length(),Math.max(0,w/6))); }
        });
        String longText=String.join("",java.util.Collections.nCopies(120,"甲"))+"\n第二行 和空格";
        layout.draw(320,180,0,0);
        layout.editor.key(86,true,false,()->longText,s->{});
        check(ui.page.text.equals(longText));
        layout.editor.key(257,true,false,()->"",s->{});
        click(ui,"commandui.button.confirm"); click(ui,"commandui.button.confirm");
        check(longText.equals(areas.description(DIM,"南城",false)));
        check(ClassicCommands.chatInput(areas,DIM,id,"公开聊天") == null);
        ui.command("replacedescription"); click(ui,"南城");
        check(ui.page.multiline && longText.equals(ui.page.text));
        String area="{\"name\":\"南城 <C>\",\"level\":1,\"vertices\":[{\"x\":32,\"z\":0},{\"x\":40,\"z\":0},{\"x\":40,\"z\":10}],\"custom\":\""+String.join("",java.util.Collections.nCopies(120,"Z"))+"\"}";
        ui.command("add"); ui.page.submit.accept(area); click(ui,"commandui.button.confirm");
        check(areas.area(DIM,"南城 <C>")!=null);
        ui.command("recolor"); click(ui,"南城 <C>");
        check(ui.page.submit==null);
        click(ui,"vizedit.ui.color"); ui.page.submit.accept("#445566");
        click(ui,"commandui.button.confirm"); click(ui,"commandui.button.confirm");
        check(areas.area(DIM,"南城 <C>").get("color").getAsString().equals("#445566"));
        ui.start("help",null);
        check(ui.page.visible().stream().anyMatch(row->row.label.endsWith("/areahint tcp")));
        personal[0]=true;
        ui.start("help",null);
        check(ui.page.visible().stream().noneMatch(row->row.label.endsWith("/areahint tcp") || row.label.endsWith("/areahint serverlanguage")));
        check(ui.page.visible().stream().anyMatch(row->row.label.endsWith("/areahint editviz")));
        ui.start(null,java.util.Collections.singletonList("南城"));
        check(ui.page.visible().stream().noneMatch(row->"commandui.tcp.title".equals(row.label)));
    }

    // 模组列表和游戏内设置共享同一个 HUD 实例，只有加载世界后才能使用实景和冻结帧。
    private static void scenePreview(ClassicMenuFlow ui,boolean[] inWorld) {
        java.util.Map<String,int[]> labels=new java.util.HashMap<>();
        ClassicMenuLayout layout=new ClassicMenuLayout(ui,new ClassicMenuLayout.Paint() {
            public void box(int l,int t,int r,int b,int c) {}
            public void text(String text,int x,int y,int color) { labels.put(text,new int[]{x,y}); }
            public int width(String text) { return text.length()*2; }
            public String trim(String text,int width) { return text; }
        });
        String prefix="areahint.title_editor.";
        click(ui,prefix+"title");
        java.util.function.Consumer<String> press=name -> {
            labels.clear();
            layout.draw(640,360,0,0);
            int[] point=labels.get(prefix+name);
            if (point==null || !layout.click(point[0],point[1])) throw new AssertionError(name);
            layout.titleEditor().release();
        };
        press.accept("expand");
        press.accept("background");
        press.accept("scene_live");
        if (layout.titleEditor().showsGameScene()) throw new AssertionError("主菜单误启用游戏实景");
        press.accept("scene_freeze");
        layout.draw(640,360,0,0);
        check(labels.containsKey(prefix+"scene_unavailable"));
        inWorld[0]=true;
        press.accept("scene_live");
        check(layout.titleEditor().showsGameScene());
        inWorld[0]=false;
        layout.draw(640,360,0,0);
        check(!layout.titleEditor().showsGameScene());
        ui.back();
    }

    private static void customTitleStyle(ClassicMenuFlow ui,TitleSound sound) throws java.io.IOException {
        ConfigData settings = ClassicClientSettings.get().copy();
        TitleProject project = settings.getTitleProject();
        project.styles.get(0).layers.add(new TitleProject.Layer(TitleProject.Source.TOP));
        project.styles.get(0).layers.get(1).format.font = "Subtitle.ttf";
        project.styles.get(0).audio.add(new areahint.titleeditor.TitleAudio.Track());
        settings.setTitleProject(project);
        ClassicClientSettings.save(settings);
        click(ui,"commandui.button.settings");
        click(ui,"screen.areahint.config.sound_event   screen.areahint.config.value.custom");
        click(ui,"screen.areahint.config.value.custom");
        check(ui.page.titleEditor != null && ui.page.titleEditor.panel.draft().project().hasCustomSound());
        ClassicMenuFlow.Page editor=ui.page;
        check(sound.assets().stream().filter(item -> item.note>=0).count()==25);
        sound.choose();
        check(ui.page.submit!=null && ui.page.title.equals("areahint.title_editor.asset_path"));
        ui.page.submit.accept("missing.wav");
        check(ui.status.equals("areahint.title_editor.asset_path"));
        ui.back();
        check(ui.page==editor && sound.assets().stream().filter(item -> item.note>=0).count()==25);
        ui.back();
        check(sound.assets().stream().noneMatch(item -> item.note>=0));
        click(ui,"commandui.common.none");
        click(ui,"screen.areahint.config.font   screen.areahint.config.value.custom");
        check(ui.page.titleEditor != null && ui.page.titleEditor.panel.draft().project().hasCustomFonts());
        ui.back();
        click(ui,"screen.areahint.config.title_style   screen.areahint.config.value.custom");
        click(ui,"screen.areahint.config.value.custom");
        check(ui.page.titleEditor != null);
        ui.back();
        click(ui,"commandui.titlestyle.simple");
        click(ui,"screen.areahint.config.done");
        ConfigData changed = ClassicClientSettings.get();
        check(!changed.customTitleSound() && changed.getTitleProject().hasCustomSound());
        check(!changed.isCustomTitleStyle() && changed.getTitleProject().hasCustomLayout());
        // 简洁主行仍保留独立副字幕的局部字体，只有主动切换公共字体才旁路该引用。
        check(changed.isCustomTitleFont() && changed.getTitleProject().hasCustomFonts());
        ConfigData common = changed.copy();
        common.useLegacyTitleFont(true);
        check(!common.isCustomTitleFont() && common.getTitleProject().hasCustomFonts());
        common.useLegacyTitleFont(false);
        check(common.isCustomTitleFont() && "Subtitle.ttf".equals(
                common.getTitleProject().effectiveStyle(0).layers.get(1).format.font));
        check(changed.getTitleProject().timing().holdMs()==5000);
        // 旧指令窗口也保留恢复自定义方案的入口。
        ui.command("titlestyle");
        click(ui,"screen.areahint.config.value.custom");
        check(ui.page.titleEditor.panel.draft().project().legacyLayout);
        ui.back();
        ui.back();
        ui.command("replacesoundevent");
        click(ui,"screen.areahint.config.value.custom");
        check(ui.page.titleEditor.panel.draft().project().legacySound);
        ui.back();
        ui.back();
        // 保留已旁路的复杂方案，预设、自动副字号和可视化输入的倍率都能独立切回。
        ConfigData scaled = ClassicClientSettings.change(changed,new String[]{"titlesize","select","custom:1.25"});
        scaled = ClassicClientSettings.change(scaled,new String[]{"replacesubtitlesize","select","custom:0.75"});
        scaled = ClassicClientSettings.change(scaled,new String[]{"soundlevel","0.35"});
        check("custom:1.25".equals(scaled.getTitleSize()) && "custom:0.75".equals(scaled.getSubtitleSize()));
        check(scaled.getSoundLevel()==.35f && scaled.getTitleProject().legacySound && scaled.getTitleProject().legacyLayout);
        scaled = ClassicClientSettings.change(scaled,new String[]{"replacesubtitlesize","select","auto"});
        check("auto".equals(scaled.getSubtitleSize()) && "custom:1.25".equals(scaled.getTitleSize()));
        check(changed.titleProjectJson().equals(scaled.titleProjectJson()));
    }

    private static void titleEditor(ClassicMenuFlow ui,double frequency) {
        // 无图形环境按面板实际绘制的文字定位控件，确认应用不会提交外层草稿。
        java.util.Map<String,int[]> buttons = new java.util.HashMap<>();
        ClassicMenuLayout layout = new ClassicMenuLayout(ui,new ClassicMenuLayout.Paint() {
            public void box(int l,int t,int r,int b,int c) {}
            public void text(String v,int x,int y,int c) { buttons.put(v,new int[]{x,y}); }
            public int width(String text) { return text.length()*2; }
            public String trim(String text,int width) { return text; }
        });
        for (String action : new String[]{"cancel","apply"}) {
            String prefix = "areahint.title_editor.";
            click(ui,prefix+"title");
            buttons.clear();
            layout.draw(640,360,0,0);
            check(layout.titleEditor()!=null && !layout.titleEditor().useLive());
            int[] hold = buttons.get("60");
            check(hold!=null && layout.click(hold[0],hold[1]));
            for (char digit : "100".toCharArray()) check(layout.titleEditor().type(digit));
            check(layout.titleEditor().draft().timing().holdMs()==5000);
            check(ClassicClientSettings.get().getTitleProject()==null);
            int[] target = buttons.get(prefix+action);
            check(target!=null && layout.click(target[0],target[1]));
            if ("cancel".equals(action)) {
                check(layout.titleEditor()!=null);
                buttons.clear();
                layout.draw(640,360,0,0);
                int[] back=buttons.get(prefix+"project_back");
                check(back!=null && layout.click(back[0],back[1]));
                check(layout.titleEditor().draft().timing().holdMs()==5000);
                check(layout.titleEditor().key(256,System.nanoTime()/1_000_000L));
                buttons.clear();
                layout.draw(640,360,0,0);
                int[] discard=buttons.get(prefix+"project_discard");
                check(discard!=null && layout.click(discard[0],discard[1]));
            }
            check(layout.titleEditor()==null);
            check(ClassicClientSettings.get().getFrequency()==frequency);
            check(!ClassicClientSettings.get().shouldHideParentTitleOnReturn());
        }
        check(ClassicClientSettings.get().getTitleProject().timing().holdMs()==5000);
        // 在同一设置草稿中先另存、取消，然后重新打开并应用，旧版 Gson 和真实菜单都必须保留工程身份。
        String prefix="areahint.title_editor.";
        click(ui,prefix+"title");
        check(layout.titleEditor().key(83,0,true,false));
        for (char c : "旧版 1".toCharArray()) check(layout.titleEditor().type(c));
        check(layout.titleEditor().key(257,0));
        buttons.clear();
        layout.draw(640,360,0,0);
        check(buttons.keySet().stream().anyMatch(label -> label.startsWith("旧版 1")));
        check(layout.titleEditor().key(256,0));
        check(!layout.titleEditor().key(256,0));
        ui.back();
        check(ClassicClientSettings.get().getTitleProjectId().isEmpty());
        click(ui,prefix+"title");
        java.util.function.Consumer<String> press=command -> {
            buttons.clear();
            layout.draw(640,360,0,0);
            int[] button=buttons.get(prefix+command);
            check(button!=null && layout.click(button[0],button[1]));
        };
        press.accept("projects");
        press.accept("project_open");
        press.accept("apply");
        check(layout.titleEditor()==null);
        String applied=ClassicClientSettings.get().getTitleProjectId();
        check(!applied.isEmpty());
        // 从文件页导出，再用旧版路径输入框导回同名包，输入框返回后不能销毁原有编辑器。
        click(ui,prefix+"title");
        ClassicMenuFlow.Page editor=ui.page;
        press.accept("projects");
        press.accept("project_export");
        press.accept("project_export");
        press.accept("import_audio");
        check(ui.page.submit!=null && ui.page.title.equals(prefix+"asset_path"));
        Path exported=ClassicClientSettings.configDir().resolve("title-exports/旧版 1.areahints");
        check(java.nio.file.Files.isRegularFile(exported));
        ui.page.submit.accept("\"" + exported.toAbsolutePath() + "\"");
        check(ui.page==editor && layout.titleEditor().draft().switched());
        ConfigData imported=ClassicClientSettings.get().copy();
        layout.titleEditor().mergeInto(imported);
        check(imported.getTitleProjectId().isEmpty() && imported.getTitleProjectName().startsWith("旧版 1"));
        press.accept("cancel");
        press.accept("project_discard");
        check(applied.equals(ClassicClientSettings.get().getTitleProjectId()));
    }

    private static void verifyDimensionNameSettings(Path game, ClassicMenuFlow ui) throws java.io.IOException {
        String overworld = "北境 \"群山\" // 雪";
        click(ui, "commandui.button.settings");
        editDimension(ui, "overworld", "蛮荒大陆", overworld);
        editDimension(ui, "the_nether", "恶堕之域", "熔火谷");
        editDimension(ui, "the_end", "终末之地", "群星");
        click(ui, "screen.areahint.config.done");
        ClassicClientSettings.load(game.toFile());

        java.io.File configDir = game.resolve("config").toFile();
        ClassicAreas world = ClassicAreas.open(configDir, "自定维度", () -> true, true);
        check(overworld.equals(world.title(DIM, 0, 0, 0)));
        check("熔火谷".equals(world.title("minecraft:the_nether", 0, 0, 0)));
        check("群星".equals(world.title("minecraft:the_end", 0, 0, 0)));
        check("蛮荒大陆".equals(ClassicAreas.open(configDir, "专服", () -> false, false).title(DIM, 0, 0, 0)));
        check("蛮荒大陆".equals(ClassicAreas.openPersonal(game.resolve("远程个人域名")).title(DIM, 0, 0, 0)));

        click(ui, "commandui.button.settings");
        editDimension(ui, "overworld", overworld, "未保存");
        editDimension(ui, "the_nether", "熔火谷", "未保存");
        editDimension(ui, "the_end", "群星", "未保存");
        click(ui, "screen.areahint.config.cancel");
        click(ui, "commandui.button.settings");
        editDimension(ui, "overworld", overworld, overworld);
        click(ui, "screen.areahint.config.reset");
        editDimension(ui, "the_end", "终末之地", "终末之地");
        click(ui, "screen.areahint.config.done");
        check(overworld.equals(ClassicAreas.open(configDir, "自定维度", () -> true, true).title(DIM, 0, 0, 0)));
        check("蛮荒大陆".equals(ClassicAreas.open(configDir, "重置后", () -> true, true).title(DIM, 0, 0, 0)));
    }

    private static void editDimension(ClassicMenuFlow ui, String path, String expected, String value) {
        click(ui, "screen.areahint.config.dimension." + path);
        if (!expected.equals(ui.page.text)) throw new AssertionError(path + " 的预填名称为 " + ui.page.text);
        check(ui.page.limit == 50);
        ui.page.submit.accept(value);
    }

    private static void click(ClassicMenuFlow ui,String prefix) {
        for (ClassicMenuFlow.Entry row:ui.page.entries) if (row.action!=null && row.label.startsWith(prefix)) {
            row.action.run(); return;
        }
        throw new AssertionError("按钮缺失 "+prefix+" @ "+ui.page.title+" "+ui.status);
    }

    private static JsonObject request(ClassicAreas areas,UUID id,boolean admin,String command) {
        String wire = ClassicMenuServer.request("abc",command);
        return new JsonParser().parse(ClassicMenuServer.handle(areas,DIM,id,admin?"admin":"owner",admin,wire)).getAsJsonObject();
    }
    private static void check(boolean value) {
        if (!value) throw new AssertionError("classic GUI");
    }
}
