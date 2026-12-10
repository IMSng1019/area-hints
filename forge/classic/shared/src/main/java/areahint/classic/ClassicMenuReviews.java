package areahint.classic;

import com.google.gson.*;
import java.text.DateFormat;
import java.util.*;

/** 申请列表、回复记录、逐项变更与审核按钮始终使用服务器刚返回的修订号。 */
final class ClassicMenuReviews {
    private final ClassicMenuFlow ui;
    private ClassicMenuFlow.Page listPage;
    private String filter="";
    private static JsonObject visualRevision;
    ClassicMenuReviews(ClassicMenuFlow ui) { this.ui=ui; }
    private String t(String key) { return ui.t(key); }
    private static String value(JsonObject item,String key) { return ClassicMenuServer.value(item,key); }

    void list() {
        ui.endPreview();
        ui.request("approval list",data -> {
            String title=t(ui.operator()?"approval.ui.requests":"approval.ui.replies");
            java.util.function.Consumer<ClassicMenuFlow.Page> build=p -> {
                p.searchable=true;
                p.action(t("approval.ui.refresh"),this::list);
                String all=t("commandui.check.all");
                p.action(filter.isEmpty()?all:t("approval.ui.status."+filter),() -> ui.open(title,choices -> {
                    choices.action(all,() -> { filter=""; ui.back(); });
                    for (String state:Arrays.asList("pending","approved","returned","rejected"))
                        choices.action(t("approval.ui.status."+state),() -> { filter=state; ui.back(); });
                }));
                JsonArray requests=data.getAsJsonArray("requests");
                boolean any=false;
                for (JsonElement e:requests) {
                    JsonObject item=e.getAsJsonObject();
                    if (!filter.isEmpty() && !filter.equals(value(item,"status"))) continue;
                    any=true;
                    p.action(value(item,"applicant")+" · "+value(item,"subject")+" · "+state(item),
                            () -> detail(value(item,"id")));
                }
                if (!any) p.info(t("approval.ui.empty"));
            };
            if (!ui.contains(listPage)) ui.open(title,build);
            else { ui.returnTo(listPage); ui.replace(title,build); }
            listPage=ui.page;
        });
    }
    void detail(String id) {
        ui.request("approval show "+id,data -> {
            JsonObject item=data.getAsJsonObject("detail");
            String rev=id+" "+item.get("revision").getAsInt();
            ui.open(t("approval.ui.detail"),p -> {
                p.info(value(item,"applicant")+" · "+value(item,"operation")+" · "+state(item));
                p.info(value(item,"dimension")+"   "+value(item,"subject"));
                p.action(t("approval.ui.changes"),() -> ui.open(t("approval.ui.changes"),q -> {
                    content(q,"approval.ui.before",item.get("before"));
                    content(q,"approval.ui.after",item.get("after"));
                    if (item.has("related")) content(q,"vizedit.properties.description",item.get("related"));
                }));
                p.action(t("approval.ui.replies"),() -> history(item));
                boolean editable=data.get("allowed").getAsBoolean() && (ui.operator() && "pending".equals(value(item,"status"))
                        || data.get("owner").getAsBoolean() && "returned".equals(value(item,"status")));
                if (data.has("previews")) {
                    JsonArray geometry=data.getAsJsonArray("previews");
                    for (int i=0;i<geometry.size();i++) {
                        final int index=i;
                        String name=value(geometry.get(i).getAsJsonObject(),"name");
                        p.action(t("approval.ui.preview")+"   "+name,
                                () -> ui.preview(id,index,value(item,"dimension"),geometry.get(index).getAsJsonObject()));
                        if (editable && "name".equals(value(item,"key")) && i<item.getAsJsonArray("after").size()) {
                            p.action(t("approval.ui.addhint")+"   "+name,() -> ui.server("addhint approval "+id+" "+index));
                            p.action(t("approval.ui.deletehint")+"   "+name,() -> ui.server("deletehint approval "+id+" "+index));
                        }
                    }
                }
                if (editable && ui.operator() && "pending".equals(value(item,"status"))) {
                    for (String action:Arrays.asList("approve","return","reject"))
                        p.action(t("approval.ui."+action),() -> decide(action,rev));
                }
                if (editable && data.get("owner").getAsBoolean() && "returned".equals(value(item,"status"))) {
                    p.action(t("approval.ui.edit"),() -> ui.request("approval edit "+rev,ignored -> {
                        String op=value(item,"operation");
                        boolean visual = "vizedit".equals(op) || "easyadd".equals(op);
                        if (visual) visualRevision=item;
                        // 可视化请求复用原有编辑入口，签名和修订号仍在服务端校验。
                        ui.command(visual?"editviz":op);
                    }));
                    p.action(t("approval.ui.resubmit"),() -> decide("resubmit",rev));
                }
            });
        });
    }
    private void decide(String action,String rev) {
        ui.multiline(t("approval.ui.comment"),"",4000,note -> ui.confirm(t("approval.ui."+action),note,
                () -> ui.request("approval "+action+" "+rev+" "+note,data -> list())));
    }
    private String state(JsonObject item) { return t("approval.ui.status."+value(item,"status")); }
    static void clearRevision() { visualRevision=null; }
    static boolean restoreRevision(ClassicEditor editor) {
        JsonObject request=visualRevision;
        visualRevision=null;
        if (request==null || !value(request,"dimension").equals(editor.dimension())) return false;
        JsonArray before=request.getAsJsonArray("before"), after=request.getAsJsonArray("after");
        String subject=value(request,"subject");
        JsonObject original=ClassicCommands.find(before,"name",subject);
        JsonObject draft=ClassicCommands.find(after,"name",subject);
        if (draft==null) for (JsonElement e:after) {
            JsonObject area=e.getAsJsonObject();
            if (ClassicCommands.find(before,"name",value(area,"name"))==null) { draft=area; break; }
        }
        // 只有目标记录在原快照中时才修改现有域名；新建申请继续作为新建草稿。
        editor.select(original!=null || before.size()==0 && after.size()==0 ? subject : null);
        if ("easyadd".equals(value(request, "operation"))) editor.restoreEasyAddRevision(value(request, "id"));
        if (draft!=null) for (String key:ClassicEditor.EDITABLE) {
            if (draft.has(key)) editor.draft().add(key,ClassicAreas.copy(draft.get(key)));
            else editor.draft().remove(key);
        }
        if (request.has("related")) {
            JsonElement doc=request.getAsJsonObject("related").get("document");
            if (doc!=null) editor.setDescription(doc.isJsonObject()?value(doc.getAsJsonObject(),"description"):"");
        }
        return true;
    }
    private void content(ClassicMenuFlow.Page p,String key,JsonElement value) {
        p.action(t(key),() -> ui.textPage(t(key),new GsonBuilder().setPrettyPrinting().create().toJson(value)));
    }
    private void history(JsonObject request) {
        JsonArray records=request.getAsJsonArray("history");
        ui.open(t("approval.ui.replies"),p -> {
            if (records.size()==0) p.info(t("approval.ui.no_reviews"));
            for (JsonElement e:records) {
                JsonObject entry=e.getAsJsonObject();
                String result=value(entry,"result");
                p.info(value(entry,"author")+" · "+("resubmitted".equals(result)?t("approval.ui.resubmit"):t("approval.ui.status."+result)));
                if (entry.has("time")) p.info(DateFormat.getDateTimeInstance().format(new Date(entry.get("time").getAsLong())));
                p.info(value(entry,"comment").isEmpty()?t("approval.ui.no_comment"):value(entry,"comment"));
            }
        });
    }
}
