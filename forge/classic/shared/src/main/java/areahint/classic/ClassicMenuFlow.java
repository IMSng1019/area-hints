package areahint.classic;

import areahint.api.internal.QuickActions;
import com.google.gson.*;
import java.text.Normalizer;
import java.util.*;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

/** 五个 Forge 界面共用导航、搜索、草稿和服务端响应，原版控件负责文本输入与绘制。 */
public final class ClassicMenuFlow {
    public interface Host {
        boolean personal();
        String translate(String key);
        boolean request(String body);
        void command(String command);
        void close();
        void applySettings();
        Iterable<String> soundIds();
        String keyName(int configKey);
        void previewSound(String id,float pitch);
        default java.nio.file.Path pickAsset(Runnable pastePath) { pastePath.run(); return null; }
        default boolean supportsFontDrop() { return false; }
        default boolean inWorld() { return false; }
        default void clipboard(areahint.titleeditor.TitleEditorPanel panel) {}
        default ClassicHud hud() { return null; }
    }
    public static final class Entry {
        public final String label, search;
        public final Runnable action;
        final boolean enabled;
        final String tooltip;
        Entry(String label,String search,Runnable action) {
            this(label,search,action,true,"");
        }
        Entry(String label,String search,Runnable action,boolean enabled,String tooltip) {
            this.label=label; this.search=normalize(label+" "+search); this.action=action;
            this.enabled=enabled; this.tooltip=tooltip;
        }
    }
    public static final class Page {
        public final String title;
        public final List<Entry> entries = new ArrayList<>();
        public String text = "";
        public boolean searchable, multiline;
        public int offset, limit=128;
        Entry fontRow;
        areahint.font.TitleFont fontPreview;
        ClassicTitleEditor titleEditor;
        public Consumer<String> submit;
        public IntConsumer key;
        private final Consumer<Page> builder;
        private QuickActions.Panel quickPanel;
        Page(String title,Consumer<Page> builder) { this.title=title; this.builder=builder; }
        void action(String label,Runnable run) { entries.add(new Entry(label,"",run)); }
        void info(String text) { entries.add(new Entry(text,"",null)); }
        private void refresh() { entries.clear(); builder.accept(this); }
        public List<Entry> visible() {
            String query=normalize(text);
            if (!searchable || query.isEmpty()) return entries;
            List<Entry> result=new ArrayList<>();
            for (Entry entry : entries) {
                boolean match=true;
                for (String term : query.split(" ")) if (!entry.search.contains(term) && !subsequence(entry.search,term)) { match=false; break; }
                if (match) result.add(entry);
            }
            return result;
        }
    }

    final Host host;
    private final Deque<Page> history=new ArrayDeque<>();
    public Page page;
    public String status="";
    public int version;
    private String ticket;
    private long sent;
    private Consumer<JsonObject> awaiting;
    private boolean operator, urban, approval;
    private final ClassicMenuSettings settings;
    private final ClassicMenuReviews reviews;
    private String pendingMeta;
    private static String previewId;
    private static String previewDimension;
    private static JsonObject previewArea;

    public ClassicMenuFlow(Host host) {
        this.host=host;
        settings=new ClassicMenuSettings(this);
        reviews=new ClassicMenuReviews(this);
    }
    /** 预览穿越维度时保留入口；换服、断开时由适配层清除。 */
    public static void clearPreview() { previewId=null; previewArea=null; previewDimension=null; ClassicMenuReviews.clearRevision(); }
    public static boolean restoreRevision(ClassicEditor editor) { return ClassicMenuReviews.restoreRevision(editor); }
    public static JsonObject previewAt(String dim) { return dim!=null && dim.equals(previewDimension)?previewArea:null; }
    public void start(String opening,List<String> hits) {
        if (hits!=null && !hits.isEmpty()) { mapHits(hits); policy(); return; }
        if (opening!=null && opening.startsWith("{")) {
            description(new JsonParser().parse(opening).getAsJsonObject());
            return;
        }
        if (opening!=null && opening.startsWith("approval show ")) {
            home();
            reviews.detail(opening.substring("approval show ".length()));
            return;
        }
        if (opening!=null && !opening.isEmpty()) {
            // 本地聊天指令可从中间步骤打开表单，例如已指定要改色的域名。
            int split=opening.indexOf(' ');
            if (split>0 && ClassicCommands.names().contains(opening.substring(0,split))) server(opening);
            else command(opening);
            return;
        }
        if (ClassicRecording.operation()!=null) {
            String op=ClassicRecording.operation();
            server(op+" resume");
            return;
        }
        home();
        if (previewId!=null) { String id=previewId; clearPreview(); reviews.detail(id); return; }
        policy();
    }
    private void policy() {
        pendingMeta=UUID.randomUUID().toString();
        host.request(ClassicMenuServer.request(pendingMeta,"panel"));
    }
    private void home() {
        open(t("commandui.title"),p -> {
            p.action(t("commandui.button.boundviz"),() -> command("boundviz"));
            p.action(t("commandui.button.commands"),() -> commands(false));
            p.action(t("commandui.button.language"),() -> command("language"));
            p.action(t("commandui.button.settings"),settings::open);
            p.action(t("commandui.button.help"),() -> commands(true));
            if (approval) p.action(t(operator ? "approval.ui.requests" : "approval.ui.replies"),reviews::list);
            if (p.quickPanel==null) p.quickPanel=new QuickActions.Panel();
            for (QuickActions.Entry entry : p.quickPanel.rebuild()) {
                p.entries.add(new Entry(entry.label,"",() -> entry.activate(host::close),entry.enabled,entry.tooltip));
            }
        });
    }
    public void choices(List<String> commands) {
        open(t("commandui.commands.title"),p -> {
            p.searchable=true;
            for (String cmd:commands) if (cmd.startsWith("/areahint "))
                p.action(cmd.substring(10),() -> game(cmd.substring(10)));
        });
    }
    String t(String key) { return host.translate(key); }
    private String title(String op) {
        String key=ClassicMenu.label(op), label=t(key);
        return key.equals(label) ? op : label;
    }
    void open(String title,Consumer<Page> content) {
        if (page!=null) history.push(page);
        replace(title,content);
    }
    void replace(String title,Consumer<Page> content) {
        status="";
        page=new Page(title,content);
        page.refresh();
        version++;
    }
    void refresh() { if (page!=null) { page.refresh(); version++; } }
    void returnTo(Page destination) {
        while (page!=destination && !history.isEmpty()) page=history.pop();
        status=""; refresh();
    }
    boolean contains(Page destination) { return destination!=null && (page==destination || history.contains(destination)); }
    public void closeTitleEditor() {
        // 原版路径输入框打开时编辑器在历史页，切换世界关闭菜单也要释放它。
        ClassicTitleEditor editor=page==null ? null : page.titleEditor;
        if (editor==null) for (Page parent:history) {
            if (parent.titleEditor!=null) { editor=parent.titleEditor; break; }
        }
        if (editor==null) return;
        editor.panel.closeAudio();
        ClassicFontTexture.release(true);
        ClassicClientSettings.titleFonts.releaseLayers();
    }
    public void back() {
        if (page!=null && page.titleEditor!=null) closeTitleEditor();
        ticket=null; awaiting=null; status="";
        if (history.isEmpty()) { host.close(); return; }
        page=history.pop(); refresh();
    }
    void input(String title,String value,int max,Consumer<String> save) {
        open(title,p -> {
            if (p.submit==null) p.text=value;
            p.limit=max; p.submit=save;
            p.action(t("commandui.button.confirm"),() -> save.accept(p.text));
        });
    }
    void multiline(String title,String value,int max,Consumer<String> save) {
        input(title,value,max,save);
        page.multiline=true;
    }
    private void description(JsonObject data) {
        String op=data.get("operation").getAsString(), name=data.get("target").getAsString();
        multiline(title(op)+"   "+name,ClassicMenuServer.value(data,"body"),32767,body -> {
            if (body.trim().isEmpty()) { showError("description.server.error.empty"); return; }
            server(op+" text "+body);
        });
    }
    void confirm(String title,String name,Runnable run) {
        open(title,p -> {
            if (!name.isEmpty()) p.info(name);
            p.action(t("commandui.button.confirm"),run);
            p.action(t("commandui.button.cancel"),this::back);
        });
    }
    void showError(String key) { status=t(key); version++; }
    void textPage(String title,String body) { open(title,p -> p.info(body)); }

    private void commands(boolean help) {
        open(t(help ? "commandui.help.title":"commandui.commands.title"),p -> {
            p.searchable=true;
            for (String cmd : ClassicMenu.commands("")) {
                if (host.personal() && ClassicMenu.requiresServer(cmd)) continue;
                if ("applyurbanarea".equals(cmd) && !urban || "approval".equals(cmd) && !approval) continue;
                String label=title(cmd);
                String info=t("help.command."+("editviz".equals(cmd)?"vizedit":cmd));
                String shown=label.equals(cmd) ? "/areahint "+cmd : label+"   /areahint "+cmd;
                p.entries.add(new Entry(shown,info+" "+category(cmd),help ? () -> open(label,detail -> {
                    detail.info("/areahint "+cmd);
                    if (!info.startsWith("help.command.")) detail.info(info);
                    detail.action(t("commandui.button.start"),() -> command(cmd));
                }) : () -> command(cmd)));
            }
        });
    }
    private String category(String op) {
        String category;
        if (op.contains("dimension") || op.startsWith("firstdim")) category="dimension";
        else if (ClassicGeometryCommands.isGeometry(op)) category="geometry";
        else if (op.contains("signature") || op.contains("description") || op.contains("subtitle") && !op.endsWith("size")) category="text";
        else if (Arrays.asList("tcp","udp","settp").contains(op)) category="teleport";
        else if (Arrays.asList("serverlanguage","debug","reload").contains(op)) category="system";
        else if (ClassicClientSettings.supports(op) && !op.equals("language") || op.equals("boundviz")) category="display";
        else if (Arrays.asList("help","on","off","language","check","replacebutton").contains(op)) category="general";
        else category="area_edit";
        return t("commandui.category."+category);
    }

    public void command(String op) {
        if ("settings".equals(op)) { settings.open(); return; }
        if ("help".equals(op)) { commands(true); return; }
        if ("approval".equals(op)) { reviews.list(); return; }
        if (ClassicClientSettings.supports(op) || "replacebutton".equals(op)) { settings.standalone(op); return; }
        if ("add".equals(op)) {
            multiline(title(op),"",65532,value -> confirm(title(op),value,() -> server("add "+value)));
        } else if ("firstdimname".equals(op)) input(title(op),"",256,value -> server(op+" "+value));
        else if ("firstdimname_skip".equals(op)) confirm(title(op),"/areahint "+op,() -> server(op));
        else if (ClassicCommands.names().contains(op)) server(op);
        else if ("tcp".equals(op) || "udp".equals(op)) {
            open(title(op),p -> {
                p.searchable=true;
                for (JsonObject area:ClassicEditor.CLIENT.areas()) {
                    String name=ClassicMenuServer.value(area,"name");
                    p.action(name,() -> confirm(title(op),name,() -> game(op+" "+name)));
                }
                if (p.entries.isEmpty()) p.info(t("commandui.common.no_areas"));
            });
        } else if ("serverlanguage".equals(op) || "debug".equals(op)) {
            open(title(op),p -> {
                for (String line:ClassicMenu.options(op,ClassicEditor.CLIENT)) {
                    String choice=line.substring("/areahint ".length());
                    p.action(choice.substring(op.length()+1),() -> game(choice));
                }
            });
        } else if (ClassicEasyAdd.isCommand(op) || "editviz".equals(op) || "description".equals(op)) game(op);
        else confirm(title(op),"/areahint "+op,() -> game(op));
    }

    public void keyDecision(String decision) { settings.keyDecision(decision); }
    public void dropFont(List<java.nio.file.Path> paths) {
        if (page != null && page.titleEditor != null) page.titleEditor.panel.importFiles(paths);
        else settings.dropFont(paths);
    }
    void game(String cmd) {
        host.close();
        host.command("/areahint "+cmd);
    }
    void mapHits(List<String> hits) {
        if (hits.size()==1) { mapArea(hits.get(0)); return; }
        open(t("commandui.commands.title"),p -> {
            p.searchable=true;
            for (String hit:hits) p.action(hit,() -> mapArea(hit));
        });
    }
    private void mapArea(String name) {
        String display=name;
        for (JsonObject area:ClassicEditor.CLIENT.areas()) if (name.equals(ClassicMenuServer.value(area,"name"))) {
            display=new ClassicArea(area).displayName; break;
        }
        final String surface=display;
        open(name,p -> {
            for (String op:ClassicMenu.commands("")) {
                if (host.personal() && ClassicMenu.requiresServer(op)) continue;
                if ("check".equals(op)) p.action(title(op),() -> server("check \""+surface+"\""));
                else if ("tcp".equals(op) || "udp".equals(op)) p.action(title(op),() -> confirm(title(op),name,() -> game(op+" "+name)));
                else if (ClassicCommands.names().contains(op) && !op.contains("dimensional") && !op.startsWith("firstdim") && !"approval".equals(op)) {
                    boolean qualified="replaceareagamemode".equals(op) || "applyurbanarea".equals(op);
                    if (!"applyurbanarea".equals(op) || urban) p.action(title(op),() -> {
                        String cmd=op+" select "+(qualified ? ClassicEditor.CLIENT.dimension()+" " : "")+name;
                        if ("applyurbanarea".equals(op)) confirm(title(op),name,() -> server(cmd));
                        else server(cmd);
                    });
                }
            }
        });
    }

    void request(String cmd,Consumer<JsonObject> handler) {
        if (awaiting!=null) return;
        String nonce=UUID.randomUUID().toString();
        awaiting=handler; ticket=nonce; sent=System.nanoTime(); status=t("approval.ui.busy"); version++;
        if (!host.request(ClassicMenuServer.request(nonce,cmd))) {
            awaiting=null; ticket=null; showError("vizedit.client.unavailable");
        }
    }
    public void tick() {
        // 只在主页轮询快捷操作，子页输入、滚动和录点流程不受影响。
        if (page!=null && page.quickPanel!=null && page.quickPanel.tick()) refresh();
        if (awaiting!=null && System.nanoTime()-sent>20_000_000_000L) {
            awaiting=null; ticket=null; showError("vizedit.client.unavailable");
        }
    }
    public void receive(String wire) {
        try {
            JsonObject data=new JsonParser().parse(wire).getAsJsonObject();
            String id=ClassicMenuServer.value(data,"ticket");
            if (id.equals(pendingMeta)) {
                pendingMeta=null;
                if (!data.has("error")) {
                    operator=data.get("operator").getAsBoolean();
                    urban=data.get("urban").getAsBoolean(); approval=data.get("approval").getAsBoolean();
                    if (page!=null && page.submit==null && page.key==null) refresh();
                }
                return;
            }
            if (!id.equals(ticket) || awaiting==null) return;
            Consumer<JsonObject> action=awaiting;
            awaiting=null; ticket=null; status=""; version++;
            if (data.has("error")) { showError(data.get("error").getAsString()); return; }
            operator=data.get("operator").getAsBoolean(); urban=data.get("urban").getAsBoolean();
            action.accept(data);
        } catch (RuntimeException e) { awaiting=null; ticket=null; showError("vizedit.client.invalid_data"); }
    }
    void server(String cmd) {
        String op=cmd.split(" ",2)[0];
        if (page==null) open(title(op),p -> {});
        request(cmd,data -> {
            if (cmd.equals(op+" continue") && ClassicGeometryCommands.acceptsPoints(op)) {
                ClassicRecording.begin(op);
                host.close(); return;
            }
            if (ClassicGeometryCommands.isGeometry(op) && !data.has("target")) ClassicRecording.end();
            if (data.has("descriptionForm")) { description(data.getAsJsonObject("descriptionForm")); return; }
            openResponse(cmd,data);
        });
    }
    private void openResponse(String cmd,JsonObject data) {
        String[] parts=cmd.split(" ",3);
        String op=parts[0], step=parts.length>1 ? parts[1] : "";
        boolean geometry=ClassicGeometryCommands.isGeometry(op) && data.has("target");
        Consumer<Page> builder=p -> {
            p.searchable=true;
            String target=ClassicMenuServer.value(data,"target");
            if (!target.isEmpty()) p.info(target);
            if (geometry) { geometryPage(p,op,data); return; }
            for (JsonElement line:data.getAsJsonArray("lines")) {
                String value=line.getAsString();
                if (value.startsWith("/areahint ")) option(p,value.substring(10));
                else if ("∅".equals(value)) p.info(t("commandui.common.no_areas"));
                else p.info(value);
            }
            if (Arrays.asList("select","name","surface","text","color").contains(step) && data.has("target")) {
                if (op.equals("rename") && !step.equals("select")) option(p,"rename surface <name>");
                if (op.equals("addsubtitle") || op.equals("replacesubtitle")) option(p,op+" color <#RRGGBB>");
            }
        };
        // 每一步的选择都在服务器校验；回退到列表后重新选择才会创建新的写入会话。
        if (!step.isEmpty() && page!=null && (page.title.equals(title(op)) || page.submit!=null))
            replace(title(op),builder);
        else open(title(op),builder);
    }
    private void geometryPage(Page p,String op,JsonObject data) {
        if ("deletehint".equals(op)) {
            Set<Integer> removed=new HashSet<>();
            for (JsonElement i:data.getAsJsonArray("removed")) removed.add(i.getAsInt());
            JsonArray vertices=data.getAsJsonArray("vertices");
            for (int i=0;i<vertices.size();i++) {
                final int index=i;
                JsonObject point=vertices.get(i).getAsJsonObject();
                p.action((removed.contains(i) ? "☑ " : "☐ ")+(i+1)+"   ("+point.get("x")+", "+point.get("z")+")",() -> server(op+" toggle "+index));
            }
        } else {
            option(p,op+" continue");
            option(p,op+" point <x> <z>");
        }
        if (op.equals("dividearea")) for (int i=1;i<=2;i++) {
            for (String field:Arrays.asList("name","surface","color","level","base"))
                option(p,op+" "+field+" "+i+" <"+field+">");
        }
        option(p,op+("deletehint".equals(op) || "addhint".equals(op) ? " submit" : " save"));
        option(p,op+" cancel");
    }

    void option(Page p,String cmd) {
        String[] tokens=cmd.split(" ",3);
        String op=tokens[0], step=tokens.length>1 ? tokens[1] : "";
        // 域名允许尖括号；仅服务器已知的输入步骤识别占位符。
        boolean input=Arrays.asList("point","custom","name","surface","color","level","base","text","toggle").contains(step) && cmd.contains(" <");
        int slot=input ? cmd.indexOf(" <") : -1;
        String label=stepLabel(op,step,cmd,slot);
        if (slot>=0) {
            String prefix=cmd.substring(0,slot);
            p.action(label,() -> input(label,"",32767,value -> {
                if (value.trim().isEmpty()) { showError("commandui.common.error.empty"); return; }
                server(prefix+" "+value);
            }));
        } else if ("approval".equals(op) && "show".equals(step) && tokens.length==3) {
            p.action(label,() -> reviews.detail(tokens[2]));
        } else if ("confirm".equals(step) || "confirm2".equals(step) || "submit".equals(step) || "save".equals(step)
                || "mode".equals(step) || "applyurbanarea".equals(op) && "select".equals(step)) {
            p.action(label,() -> confirm(title(op),label,() -> server(cmd)));
        } else if (ClassicCommands.names().contains(op)) p.action(label,() -> server(cmd));
        else p.action(label,() -> command(op));
    }
    private String stepLabel(String op,String step,String cmd,int slot) {
        String rest=cmd.substring(op.length()).trim();
        if ("select".equals(step)) return rest.substring(6).trim();
        if (step.startsWith("\"")) return rest.replaceFirst("^\"(.*)\"$","$1");
        if ("confirm".equals(step) || "confirm2".equals(step)) return t("commandui.button.confirm");
        if ("continue".equals(step)) return t("commandui.button.continue");
        if ("save".equals(step) || "submit".equals(step)) return t("commandui.button.save");
        if ("cancel".equals(step)) return t("commandui.button.cancel");
        if ("unlimited".equals(step)) return t("commandui.sethigh.unlimited");
        if (slot>=0) {
            String key;
            switch (step) {
                case "custom": key="commandui.sethigh.custom.prompt"; break;
                case "name": key=op.contains("signature") ? "commandui.signature.player.label" : "vizedit.ui.name"; break;
                case "color": key="vizedit.ui.color"; break;
                case "surface": key="vizedit.ui.surface"; break;
                case "level": key="vizedit.ui.level"; break;
                case "base": key="vizedit.ui.parent"; break;
                case "text": key=op.endsWith("description") ? "vizedit.properties.description" : "vizedit.properties.subtitle"; break;
                default: key="commandui.easyadd.record.title";
            }
            return t(key)+"   "+rest;
        }
        return rest.isEmpty() ? title(op) : rest;
    }
    void preview(String id,int index,String dimension,JsonObject area) {
        previewId=id; previewDimension=dimension; previewArea=area;
        game("tcp approval "+id+" "+index);
    }
    void endPreview() { clearPreview(); }
    boolean operator() { return operator; }

    static String normalize(String s) {
        return Normalizer.normalize(s,Normalizer.Form.NFKC).toLowerCase(Locale.ROOT).replaceAll("§[0-9a-fk-or]","")
                .replaceAll("(?U)\\s+"," ").trim();
    }
    private static boolean subsequence(String text,String term) {
        int j=0;
        for (int i=0;i<text.length() && j<term.length();i++) if (text.charAt(i)==term.charAt(j)) j++;
        return j==term.length();
    }
}
