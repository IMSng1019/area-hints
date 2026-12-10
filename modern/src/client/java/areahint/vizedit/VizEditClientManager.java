package areahint.vizedit;

import areahint.AreashintClient;
import areahint.approval.ApprovalClientManager;
import areahint.approval.ApprovalRequest;
import areahint.dimensional.ClientDimensionalNameManager;
import areahint.i18n.I18nManager;
import areahint.network.Channel;
import areahint.network.ClientNetworkCompat;
import areahint.network.NetworkBuf;
import areahint.util.ProfileCompat;
import areahint.world.ClientWorldFolderManager;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.chat.Component;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

// 命令和按钮共用编辑会话，服务端编辑与个人目录编辑各自沿用建立会话时的数据来源。
public final class VizEditClientManager {
    private static final int MAX_LENGTH = 8_000_000;
    private static final int CHUNK_LENGTH = 8_000;
    private static final long TIMEOUT = 30_000L;
    private static final Map<String, Transfer> TRANSFERS = new HashMap<>();
    private static VizEditSession session;
    private static ClientPacketListener connection;
    private static ClientLevel world;
    private static String worldDimension;
    private static String awaitingId;
    private static String awaitingAction;
    private static long awaitingSince;
    private static boolean busy;
    private static Screen requestedParent;
    private static Screen propertyPage;
    private static String selectAfterOpen;
    private static boolean createAfterOpen;
    private static Runnable afterSave;
    private static JsonObject submittedAction;
    private static MapAccess mapAccess;

    private VizEditClientManager() { }

    public static void initialize() {
        ClientNetworkCompat.get().registerClientReceiver(Channel.S2C_VIZEDIT_DATA, (client, reader) -> {
            try {
                String id = reader.readString(128);
                int index = reader.readInt(), count = reader.readInt();
                String part = reader.readString(CHUNK_LENGTH);
                ClientPacketListener receivedOn = client.getConnection();
                client.execute(() -> {
                    if (receivedOn != null && receivedOn == client.getConnection()) receive(id, index, count, part);
                });
            } catch (Exception e) { AreashintClient.LOGGER.warn("读取可视化编辑分片失败", e); }
        });
        ClientNetworkCompat.get().registerClientReceiver(Channel.S2C_VIZEDIT_RESULT, (client, reader) -> {
            try {
                String value = reader.readString(32767);
                ClientPacketListener receivedOn = client.getConnection();
                client.execute(() -> {
                    if (receivedOn == null || receivedOn != client.getConnection()) return;
                    try { result(JsonParser.parseString(value).getAsJsonObject()); }
                    catch (Exception e) { report("vizedit.client.invalid_data"); }
                });
            } catch (Exception e) { AreashintClient.LOGGER.warn("读取可视化编辑结果失败", e); }
        });
        ClientTickEvents.END_CLIENT_TICK.register(client -> tick());
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            if (handler == connection) leaveWorld();
        });
    }

    public static VizEditSession session() { return session; }
    public static boolean isBusy() { return busy; }
    public static boolean isDraftLocked() { return submittedAction != null; }
    public static boolean mapAvailable() { return mapAccess != null && mapAccess.available(); }
    public static void installMap(MapAccess access) { mapAccess = access; }

    public static void open() { open(areahint.util.ClientScreenCompat.getScreen(Minecraft.getInstance())); }
    public static void open(Screen parent) { openForArea(parent, null); }

    // 地图管理入口预选点中的域名；切换编辑对象前先让玩家处理已有草稿。
    public static void openForArea(Screen parent, String name) {
        checkContext();
        if (session != null && !session.invalid && (name == null || busy || isDraftLocked()
                || session.approvalId == null && !session.readOnly && name.equals(session.target))) {
            show();
            return;
        }
        if (session != null && session.dirty() && !session.readOnly) {
            areahint.util.ClientScreenCompat.setScreen(Minecraft.getInstance(), VizEditDialog.unsaved(session, () -> requestOpen(parent, null, name, false)));
            return;
        }
        requestOpen(parent, null, name, false);
    }

    public static void openApproval(ApprovalRequest request, Screen parent) {
        checkContext();
        if (session != null && session.dirty()) {
            areahint.util.ClientScreenCompat.setScreen(Minecraft.getInstance(), VizEditDialog.unsaved(session, () -> requestOpen(parent, request.id, null, false)));
            return;
        }
        requestOpen(parent, request.id, null, false);
    }

    private static void requestOpen(Screen parent, String approvalId, String selected, boolean create) {
        Minecraft client = Minecraft.getInstance();
        if (busy || client.level == null || client.player == null || client.getConnection() == null) return;
        requestedParent = parent;
        selectAfterOpen = selected;
        createAfterOpen = create;
        connection = client.getConnection();
        world = client.level;
        worldDimension = client.level.dimension().identifier().toString();
        if (ClientWorldFolderManager.isLocalEditing()) {
            if (approvalId != null) { report("approval.client.unavailable"); return; }
            try {
                LocalVizEdit local = LocalVizEdit.open(ClientWorldFolderManager.getCurrentWorldFolder(), worldDimension,
                    ClientDimensionalNameManager.getDimensionalName(worldDimension));
                showOpenedSession(new VizEditSession(local, parent));
            } catch (VizEditChangeService.EditException error) {
                report(error.getMessage());
            } catch (IOException | RuntimeException error) {
                AreashintClient.LOGGER.warn("读取个人域名编辑会话失败", error);
                report("command.error.area_4");
            }
            return;
        }
        JsonObject action = new JsonObject();
        action.addProperty("action", "open");
        String id = UUID.randomUUID().toString();
        action.addProperty("requestId", id);
        if (approvalId != null) action.addProperty("approvalId", approvalId);
        if (send(action)) { clearWaiting(); await(id, "open"); }
    }

    // 审批预览使用服务器审批快照，完全不建立写会话，也不改变正式域名数据。
    public static void preview(ApprovalRequest request, Screen parent) {
        checkContext();
        if (session != null && session.dirty() && !session.readOnly) {
            areahint.util.ClientScreenCompat.setScreen(Minecraft.getInstance(), VizEditDialog.unsaved(session, () -> previewNow(request, parent)));
            return;
        }
        previewNow(request, parent);
    }

    private static void previewNow(ApprovalRequest request, Screen parent) {
        Minecraft client = Minecraft.getInstance();
        if (client.level == null || !request.dimensionId.equals(client.level.dimension().identifier().toString())) {
            report("vizedit.client.wrong_dimension"); return;
        }
        JsonObject data = new JsonObject();
        data.addProperty("dimensionId", request.dimensionId);
        data.addProperty("dimensionalName", request.dimensionId);
        data.add("areas", VizEditSession.GSON.toJsonTree(request.previewAreas));
        // 审批预览从同一事务中的描述差异读取文本，不会请求或改写正式描述。
        JsonObject descriptions = new JsonObject();
        if (request.vizEdit != null) for (ApprovalRequest.Change change : request.changes) {
            if ("document".equals(change.kind) && change.after != null && change.after.isJsonObject()) {
                JsonObject document = change.after.getAsJsonObject();
                if (document.has("surfaceName")) descriptions.add(VizEditDescriptions.key(document.get("surfaceName").getAsString()), document.deepCopy());
            }
        }
        data.add("descriptions", descriptions);
        session = new VizEditSession(data, parent, true);
        connection = client.getConnection();
        world = client.level;
        worldDimension = request.dimensionId;
        if (!session.areas.isEmpty()) session.select(session.areas.get(0).getName());
        // 删除申请保留原轮廓用于核对，但预览必须以删除色标出，不能伪装成修改后仍存在的域名。
        if (request.vizEdit != null && "delete".equals(request.vizEdit.operation)) session.operation = "delete";
        session.mapMode = mapAvailable();
        centerInitial();
        show();
    }

    private static void receive(String id, int index, int count, String part) {
        checkContext();
        if (!"open".equals(awaitingAction)) return;
        if (count < 1 || count > 1024 || index < 0 || index >= count || part.length() > CHUNK_LENGTH) return;
        if (!TRANSFERS.containsKey(id) && TRANSFERS.size() >= 2) return;
        Transfer transfer = TRANSFERS.computeIfAbsent(id, ignored -> new Transfer(count));
        if (transfer.parts.length != count) { TRANSFERS.remove(id); return; }
        if (transfer.parts[index] == null) {
            transfer.parts[index] = part; transfer.received++; transfer.length += part.length();
        } else if (!transfer.parts[index].equals(part)) { TRANSFERS.remove(id); return; }
        if (transfer.length > MAX_LENGTH) { TRANSFERS.remove(id); return; }
        if (transfer.received != count) return;
        TRANSFERS.remove(id);
        try {
            JsonObject data = JsonParser.parseString(String.join("", transfer.parts)).getAsJsonObject();
            if (!"session".equals(VizEditSession.string(data, "kind", ""))
                    || !Objects.equals(awaitingId, VizEditSession.string(data, "requestId", null))) return;
            Minecraft client = Minecraft.getInstance();
            if (connection != client.getConnection() || client.level == null
                    || !Objects.equals(worldDimension, client.level.dimension().identifier().toString())
                    || !Objects.equals(worldDimension, VizEditSession.string(data, "dimensionId", null))) return;
            VizEditSession incoming = new VizEditSession(data, requestedParent, false);
            if (incoming.id.isEmpty()) throw new IllegalArgumentException("sessionId");
            showOpenedSession(incoming);
        } catch (Exception e) {
            busy = false;
            report("vizedit.client.invalid_data");
            AreashintClient.LOGGER.warn("解析可视化编辑会话失败", e);
        }
    }

    private static void centerInitial() {
        Minecraft client = Minecraft.getInstance();
        if (client.player != null) session.grid.center(client.player.getX(), client.player.getZ());
        if (session.draft != null && !session.draft.shape.isEmpty()) {
            session.grid.frame(session.draft.shape.getBounds2D(), 170, 64,
                Math.max(80, client.getWindow().getGuiScaledWidth() - 180), Math.max(80, client.getWindow().getGuiScaledHeight() - 96));
        }
    }

    private static void showOpenedSession(VizEditSession incoming) {
        session = incoming;
        requestedParent = null;
        clearWaiting();
        if (selectAfterOpen != null) {
            if (!createAfterOpen && session.find(selectAfterOpen) == null) report("vizedit.error.conflict");
            else session.select(selectAfterOpen);
        }
        if (createAfterOpen) {
            // 上级已在其他会话中消失时提示重新选择，避免意外创建一级域名。
            if (Objects.equals(selectAfterOpen, session.selectedAreaName())) session.create();
            else report("vizedit.error.parent");
        }
        createAfterOpen = false;
        selectAfterOpen = null;
        session.mapMode = mapAvailable();
        centerInitial();
        show();
    }

    public static void show() {
        propertyPage = null;
        if (session == null) return;
        Minecraft client = Minecraft.getInstance();
        if (session.mapMode && mapAvailable()) {
            try { if (mapAccess.open(session)) return; }
            catch (Throwable e) { AreashintClient.LOGGER.warn("Xaero 编辑画布打开失败，回退坐标网格", e); }
            session.status = I18nManager.translate("vizedit.client.map_unavailable");
        }
        session.mapMode = false;
        areahint.util.ClientScreenCompat.setScreen(client, new VizEditScreen(session, session.grid, null));
    }

    public static void switchCanvas() {
        if (session == null || busy) return;
        session.mapMode = !session.mapMode && mapAvailable();
        session.focusRequested = session.draft != null;
        show();
    }

    public static void requestClose() {
        if (session == null || busy) return;
        VizEditSession current = session;
        if (current.dirty() && !current.readOnly) {
            areahint.util.ClientScreenCompat.setScreen(Minecraft.getInstance(), VizEditDialog.unsaved(current, () -> close(current.parentScreen)));
        } else close(current.parentScreen);
    }

    private static void close(Screen parent) {
        session = null;
        requestedParent = null;
        propertyPage = null;
        clearWaiting();
        areahint.util.ClientScreenCompat.setScreen(Minecraft.getInstance(), parent);
    }

    public static void changeTarget(String name) {
        if (session == null || busy || isDraftLocked() || session.approvalId != null && !session.readOnly) return;
        Runnable action = () -> {
            if (session == null) return;
            if (name == null) session.create(); else session.select(name);
            show();
        };
        if (session.dirty()) areahint.util.ClientScreenCompat.setScreen(Minecraft.getInstance(), VizEditDialog.unsaved(session, action));
        else action.run();
    }

    public static void review(boolean draftOnly, Runnable continuation) {
        if (session == null || busy || session.readOnly || session.invalid || session.draft == null) return;
        // 超时后保持已提交草稿不变，重试复用相同请求身份，避免再次创建审批申请。
        if (submittedAction != null) {
            if (send(submittedAction)) await(submittedAction.get("requestId").getAsString(), "submit");
            show(); return;
        }
        try {
            boolean deleting = "delete".equals(session.operation);
            int before = deleting ? 0 : areahint.vizedit.geometry.VizEditGeometry.contours(session.draft.shape).stream().mapToInt(List::size).sum();
            JsonObject fields = session.prepareSave();
            if (!deleting) session.status = I18nManager.translate("vizedit.client.save_normalized", before, fields.getAsJsonArray("vertices").size());
            areahint.util.ClientScreenCompat.setScreen(Minecraft.getInstance(), VizEditDialog.review(session, fields, draftOnly, continuation));
        } catch (areahint.vizedit.geometry.VizEditGeometry.GeometryException e) {
            report(e.errorKey());
        } catch (IllegalArgumentException e) { report("vizedit.client.invalid_fields"); }
    }

    static void submit(JsonObject fields, boolean draftOnly, Runnable continuation) {
        checkContext();
        if (session == null || session.invalid || session.readOnly || busy) return;
        if (session.local != null) {
            saveLocal(fields, continuation);
            return;
        }
        JsonObject action = new JsonObject();
        String id = UUID.randomUUID().toString();
        action.addProperty("action", "submit"); action.addProperty("requestId", id);
        action.addProperty("sessionId", session.id); action.addProperty("operation", session.operation);
        action.addProperty("target", session.target); action.add("fields", fields);
        if (session.approvalId != null) action.addProperty("approvalMode", draftOnly || !session.canResubmit ? "draft" : "resubmit");
        if (!send(action)) return;
        submittedAction = action.deepCopy();
        afterSave = continuation;
        await(id, "submit");
        show();
    }

    private static void result(JsonObject result) {
        checkContext();
        String requestId = VizEditSession.string(result, "requestId", null);
        if (awaitingId == null || !awaitingId.equals(requestId)) return;
        String resultSession = VizEditSession.string(result, "sessionId", "");
        if (session != null && !resultSession.isEmpty() && !Objects.equals(session.id, resultSession)) return;
        boolean success = result.has("success") && result.get("success").getAsBoolean();
        String messageKey = VizEditSession.string(result, "messageKey", null);
        if (messageKey != null) report(messageKey);
        if (!success) {
            busy = false; submittedAction = null; afterSave = null;
            // 过期或并发冲突的基线不可再复用；保留草稿并让下一次入口重新建立授权会话。
            if (session != null && ("vizedit.error.session".equals(messageKey) || "vizedit.error.conflict".equals(messageKey))) session.invalid = true;
            return;
        }
        if (!"submit".equals(awaitingAction) || session == null) { clearWaiting(); return; }
        String outcome = VizEditSession.string(result, "outcome", "");
        if (!List.of("saved", "submitted", "draft", "resubmitted").contains(outcome)) return;
        finishSave(outcome, afterSave);
    }

    private static void saveLocal(JsonObject fields, Runnable continuation) {
        Minecraft client = Minecraft.getInstance();
        LocalVizEdit local = session.local;
        try {
            local.save(session.operation, session.target, fields, ProfileCompat.name(client.player.getGameProfile()));
        } catch (VizEditChangeService.EditException error) {
            if ("vizedit.error.conflict".equals(error.getMessage())) session.invalid = true;
            report(error.getMessage());
            return;
        } catch (IOException | RuntimeException error) {
            AreashintClient.LOGGER.warn("保存个人域名失败", error);
            report("vizedit.error.storage");
            return;
        }
        // 落盘成功即完成保存，显示刷新失败时仍能重进世界读取同一份数据。
        try { ClientWorldFolderManager.reloadLocalAreas(local.fileName()); }
        catch (RuntimeException error) { AreashintClient.LOGGER.warn("个人域名已保存，刷新显示失败", error); }
        report("vizedit.message.saved");
        finishSave("saved", continuation);
    }

    private static void finishSave(String outcome, Runnable continuation) {
        VizEditSession completed = session;
        String previousTarget = completed.target;
        String savedName = completed.draft.name.trim();
        completed.originalDraft = completed.draft.copy();
        completed.history.clear();
        // 仅在实际保存或服务端确认成功后结束草稿。
        completed.operation = "update";
        clearWaiting();
        if (completed.local == null) ApprovalClientManager.refresh();
        if (continuation != null) {
            // 切换目标需要重读正式数据，保存成功的旧会话不能再次提交。
            completed.invalid = true;
            continuation.run();
            if (session == completed && !"open".equals(awaitingAction)) {
                String selected = completed.selectedAreaName();
                boolean create = "create".equals(completed.operation);
                // 上级改名已落盘时使用新名重新选择，待审批的改名仍使用正式域名。
                if (create && previousTarget != null && previousTarget.equals(selected) && "saved".equals(outcome)) selected = savedName;
                session = null;
                requestOpen(completed.parentScreen, null, selected, create);
            }
        } else {
            session = null;
            if (completed.approvalId != null && "draft".equals(outcome)) {
                ApprovalClientManager.afterVisualDraft(completed.approvalId, completed.approvalRevision + 1, completed.parentScreen);
            } else if (completed.approvalId != null && "resubmitted".equals(outcome)) ApprovalClientManager.returnToList();
            else areahint.util.ClientScreenCompat.setScreen(Minecraft.getInstance(), completed.parentScreen);
        }
    }

    private static boolean send(JsonObject action) {
        String value = action.toString();
        if (value.length() > MAX_LENGTH) { report("vizedit.client.too_large"); return false; }
        try {
            if (!ClientNetworkCompat.get().canSend(Channel.C2S_VIZEDIT_ACTION)) { report("vizedit.client.unavailable"); return false; }
            if (value.length() <= CHUNK_LENGTH && value.getBytes(StandardCharsets.UTF_8).length < 30_000) {
                NetworkBuf buffer = ClientNetworkCompat.get().newBuffer(); buffer.writeString(value);
                ClientNetworkCompat.get().sendToServer(Channel.C2S_VIZEDIT_ACTION, buffer);
            } else {
                if (!ClientNetworkCompat.get().canSend(Channel.C2S_VIZEDIT_CHUNK)) { report("vizedit.client.unavailable"); return false; }
                List<String> chunks = new ArrayList<>();
                for (int start = 0; start < value.length();) {
                    int end = Math.min(value.length(), start + CHUNK_LENGTH);
                    if (end < value.length() && Character.isHighSurrogate(value.charAt(end - 1)) && Character.isLowSurrogate(value.charAt(end))) end--;
                    chunks.add(value.substring(start, end)); start = end;
                }
                String transferId = action.get("requestId").getAsString();
                for (int i = 0; i < chunks.size(); i++) {
                    NetworkBuf buffer = ClientNetworkCompat.get().newBuffer();
                    buffer.writeString(transferId); buffer.writeInt(i); buffer.writeInt(chunks.size()); buffer.writeString(chunks.get(i));
                    ClientNetworkCompat.get().sendToServer(Channel.C2S_VIZEDIT_CHUNK, buffer);
                }
            }
            return true;
        } catch (Exception e) {
            AreashintClient.LOGGER.warn("发送可视化编辑动作失败", e);
            report("vizedit.client.unavailable"); return false;
        }
    }

    private static void await(String id, String action) {
        awaitingId = id; awaitingAction = action; awaitingSince = System.currentTimeMillis(); busy = true;
    }
    private static void clearWaiting() { awaitingId = null; awaitingAction = null; busy = false; afterSave = null; submittedAction = null; }
    private static void checkContext() {
        Minecraft client = Minecraft.getInstance();
        if (connection == null) return;
        if (client.getConnection() != connection || client.level == null || client.level != world || client.player == null
                || !Objects.equals(worldDimension, client.level.dimension().identifier().toString())
                || session != null && session.local != null && (!ClientWorldFolderManager.isLocalEditing()
                    || !session.local.belongsTo(ClientWorldFolderManager.getCurrentWorldFolder()))) leaveWorld();
    }

    static void showPropertyPage(Screen page) {
        propertyPage = page;
        areahint.util.ClientScreenCompat.setScreen(Minecraft.getInstance(), page);
    }
    private static void tick() {
        checkContext();
        long now = System.currentTimeMillis();
        TRANSFERS.values().removeIf(transfer -> now - transfer.createdAt > TIMEOUT);
        if (busy && now - awaitingSince > TIMEOUT) {
            busy = false;
            report("vizedit.client.timeout");
        }
    }
    // 草稿和等待中的操作只属于原世界，离开时一并释放界面引用及未完成的网络分片。
    private static void leaveWorld() {
        Minecraft client = Minecraft.getInstance();
        Screen current = areahint.util.ClientScreenCompat.getScreen(client);
        boolean editing = current != null && (current == propertyPage || current instanceof VizEditScreen
            || current instanceof VizEditPropertiesScreen || current instanceof VizEditDialog);
        if (session != null) session.invalid = true;
        session = null;
        connection = null;
        world = null;
        worldDimension = null;
        requestedParent = null;
        propertyPage = null;
        selectAfterOpen = null;
        createAfterOpen = false;
        TRANSFERS.clear();
        clearWaiting();
        if (editing) areahint.util.ClientScreenCompat.setScreen(client, null);
        if (mapAccess != null) mapAccess.clear();
    }
    public static void report(String key) {
        String text = I18nManager.translate(key);
        if (session != null) text = session.reportError(key);
        Minecraft client = Minecraft.getInstance();
        if (client.player != null) client.player.sendSystemMessage(Component.literal(text));
    }

    // 兼容实现仅从各版本 Xaero 桥接注册，共享客户端类不引用任何可选模组类型。
    public interface MapAccess {
        boolean available();
        boolean open(VizEditSession session);
        void clear();
    }
    private static final class Transfer {
        final String[] parts;
        final long createdAt = System.currentTimeMillis();
        int received;
        int length;
        Transfer(int count) { parts = new String[count]; }
    }
}
