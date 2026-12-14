package areahint.classic;

import com.google.gson.*;
import java.io.IOException;
import java.util.UUID;

/** 服务端从当前连接取得玩家身份和维度，面板选择沿用普通指令的权限、会话及并发校验。 */
public final class ClassicMenuServer {
    private ClassicMenuServer() {}

    public static String request(String ticket, String command) {
        JsonObject data = new JsonObject();
        data.addProperty("ticket",ticket);
        data.addProperty("command",command);
        return data.toString();
    }
    public static String reviewPage(String[] args) {
        if (args.length==0 || !"approval".equals(args[0])) return null;
        if (args.length==1 || args.length==2 && "list".equals(args[1])) return "approval";
        if (args.length==3 && "show".equals(args[1])) return "approval show "+args[2];
        return null;
    }

    public static String handle(ClassicAreas areas, String dim, UUID id, String player, boolean operator, String wire) {
        JsonObject answer = new JsonObject();
        try {
            if (wire.length() > 256000) throw new IOException("vizedit.error.size");
            JsonObject request = new JsonParser().parse(wire).getAsJsonObject();
            String ticket = request.get("ticket").getAsString();
            if (ticket.length()>40) throw new IOException("vizedit.error.invalid");
            answer.addProperty("ticket",ticket);
            String command = request.get("command").getAsString().trim();
            if (command.isEmpty() || command.length()>65536) throw new IOException("vizedit.error.size");
            String[] args = command.split("\\s+",3);
            String op = args[0];
            answer.addProperty("operator",operator);
            answer.addProperty("urban",ClassicServerSettings.isSubmitUrbanArea() && ClassicIntegrations.permission(id,"applyurbanarea",true));
            synchronized (areas) {
                if ("panel".equals(command)) {
                    boolean review = areas.approvalEnabled(false) || areas.approvalEnabled(true);
                    if (!review) review = !areas.documents.list(id,operator).isEmpty();
                    answer.addProperty("approval",review && ClassicIntegrations.permission(id,"approval",true));
                } else if ("approval".equals(op) && args.length==2 && "list".equals(args[1])) {
                    require(ClassicIntegrations.permission(id,"approval",true));
                    JsonArray requests = new JsonArray();
                    for (JsonObject item : areas.documents.list(id,operator)) {
                        JsonObject summary = new JsonObject();
                        for (String key : new String[]{"id","applicant","operation","subject","status"})
                            if (item.has(key)) summary.add(key,item.get(key));
                        requests.add(summary);
                    }
                    answer.add("requests",requests);
                } else if ("approval".equals(op) && args.length==3 && "show".equals(args[1])) {
                    require(ClassicIntegrations.permission(id,"approval",true));
                    JsonObject item = areas.documents.visible(args[2],id,operator);
                    answer.add("detail",item);
                    JsonArray previews=new JsonArray();
                    if ("name".equals(value(item,"key"))) {
                        JsonArray after=item.getAsJsonArray("after");
                        previews=after.size()>0 ? after : item.getAsJsonArray("before");
                    } else {
                        try {
                            JsonObject preview=areas.preview(value(item,"dimension"),args[2],0,id,operator);
                            if (preview!=null) previews.add(preview);
                        } catch (IOException absent) {
                            if (!"approval.error.preview_unavailable".equals(absent.getMessage())) throw absent;
                        }
                    }
                    answer.add("previews",previews);
                    answer.addProperty("owner",id.toString().equals(value(item,"owner")));
                    answer.addProperty("allowed",areas.approvalEnabled(item));
                } else if ("add".equals(op) && command.startsWith("add ")) {
                    require(ClassicIntegrations.permission(id,"add",operator));
                    String receipt = areas.submitAdd(dim,command.substring(4),id,player,operator);
                    JsonArray lines = new JsonArray();
                    lines.add(new JsonPrimitive("✓ "+receipt));
                    answer.add("lines",lines);
                    answer.addProperty("refresh",true);
                } else {
                    if (!ClassicCommands.names().contains(op)) throw new IOException("vizedit.error.invalid");
                    if ("approval".equals(op)) require(ClassicIntegrations.permission(id,"approval",true));
                    JsonArray lines = new JsonArray();
                    if (args.length!=2 || !"resume".equals(args[1])) {
                        String[] tokens = args.length==3 && "text".equals(args[1]) ? args :
                                "approval".equals(op) ? command.split("\\s+",5) : command.split("\\s+");
                        try {
                            ClassicCommands.execute(areas,dim,id,player,operator,tokens,line -> lines.add(new JsonPrimitive(line)));
                        } finally {
                            // 图形表单通过请求包输入，退出或出错时也不能捕获下一条公开聊天。
                            ClassicCommands.releaseChat(areas,id);
                        }
                    } else {
                        ClassicCommands.Session active=areas.commands.get(id);
                        require(active!=null && active.op.equals(op) && active.dimension.equals(dim) && ClassicGeometryCommands.isGeometry(op));
                    }
                    answer.add("lines",lines);
                    ClassicCommands.Session session = areas.commands.get(id);
                    if (session != null && session.op.equals(op) && dim.equals(session.dimension)) {
                        answer.addProperty("target",session.target);
                        JsonObject form=descriptionForm(areas,dim,id,args);
                        if (form!=null) answer.add("descriptionForm",form);
                        if ("deletehint".equals(op)) {
                            answer.add("vertices",session.original.get("vertices"));
                            JsonArray removed = new JsonArray();
                            for (int index : session.removed) removed.add(new JsonPrimitive(index));
                            answer.add("removed",removed);
                        }
                    }
                    if (args.length>=2 && java.util.Arrays.asList("confirm","confirm2","save","submit","mode","approve","resubmit").contains(args[1])
                            || "applyurbanarea".equals(op) || op.startsWith("firstdimname"))
                        answer.addProperty("refresh",true);
                }
            }
        } catch (IOException | RuntimeException e) {
            String key = e.getMessage();
            if (e.getCause() instanceof ShrinkAreaBoundary.DetachedChildException) answer.addProperty("error", key);
            else answer.addProperty("error",key!=null && key.matches("[a-z][a-z0-9_.]+") ? key : "vizedit.error.invalid");
        }
        return areahint.api.internal.Extensions.outbound(answer).toString();
    }

    static String value(JsonObject object,String key) {
        String value = ClassicArea.string(object,key);
        return value == null ? "" : value;
    }
    /** 指令和图形入口都在服务端选中真实记录后才打开描述草稿。 */
    public static JsonObject descriptionForm(ClassicAreas areas,String dim,UUID id,String[] args) {
        if (args.length<3 || !"select".equals(args[1]) || !args[0].endsWith("description") || args[0].startsWith("delete")) return null;
        ClassicCommands.Session session=areas.commands.get(id);
        if (session==null || !session.op.equals(args[0]) || !dim.equals(session.dimension)) return null;
        ClassicCommands.releaseChat(areas,id);
        JsonObject form=new JsonObject();
        form.addProperty("operation",session.op); form.addProperty("target",session.target);
        String text=session.originalDescription!=null && session.originalDescription.isJsonObject() ?
                value(session.originalDescription.getAsJsonObject(),"description") : "";
        form.addProperty("body",text);
        return form;
    }
    private static void require(boolean allowed) throws IOException {
        if (!allowed) throw new IOException("vizedit.error.denied");
    }
}
