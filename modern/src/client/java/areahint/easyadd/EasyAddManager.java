package areahint.easyadd;

import areahint.boundviz.BoundVizManager;
import areahint.command.ClientCommands;
import areahint.data.AreaData;
import areahint.debug.ClientDebugManager;
import areahint.file.JsonHelper;
import areahint.i18n.I18nManager;
import areahint.network.Packets;
import areahint.vizedit.VizEditChangeService;
import areahint.vizedit.geometry.VizEditGeometry;
import areahint.world.ClientWorldFolderManager;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * EasyAdd功能管理器
 * 负责交互式域名添加的整个流程管理
 */
public class EasyAddManager {
    
    /**
     * EasyAdd状态枚举
     */
    public enum EasyAddState {
        IDLE,           // 空闲状态
        INPUT_NAME,     // 输入域名名称
        INPUT_SURFACE_NAME, // 输入联合域名名称
        INPUT_LEVEL,    // 输入域名等级
        SELECT_BASE,    // 选择上级域名
        RECORDING_POINTS, // 记录坐标点
        HEIGHT_SELECTION, // 高度选择
        COLOR_SELECTION, // 颜色选择（新增）
        COLOR_INPUT,    // 自定义颜色输入（新增）
        CONFIRM_SAVE,   // 确认保存
        AWAITING_SAVE   // 保留草稿，等待服务端确认
    }
    
    // 单例实例
    private static EasyAddManager instance;
    
    // 当前状态
    private EasyAddState currentState = EasyAddState.IDLE;
    
    // 域名数据收集
    private String areaName = null;
    private String surfaceName = null;  // 联合域名
    private int areaLevel = 1;
    private String baseName = null;
    private final List<BlockPos> recordedPoints = new ArrayList<>();
    private List<AreaData.Vertex> fittedVertices = List.of();
    private String recordingErrorKey;
    private long reviewStartedAt;
    private long submittedAt;
    private String currentDimension = null;
    private ClientPacketListener startConnection;
    private Path personalFolder;
    private final List<AreaData> availableParentAreas = new ArrayList<>();
    private AreaData.AltitudeData customAltitudeData = null; // 自定义高度数据
    private String selectedColor = "#FFFFFF"; // 选择的颜色（新增）
    private AreaData previewAreaData = null; // 图形确认页使用的预览数据
    private boolean crosshair; // 补点与保存重试沿用启动时的取点方式。
    private boolean visualMode = false; // 图形流程模式，屏蔽旧聊天按钮刷屏
    
    // 聊天监听器注册状态
    private boolean chatListenerRegistered = false;
    
    // 私有构造函数（单例模式）
    private EasyAddManager() {}
    
    /**
     * 获取单例实例
     */
    public static EasyAddManager getInstance() {
        if (instance == null) {
            instance = new EasyAddManager();
        }
        return instance;
    }
    
    /**
     * 启动EasyAdd流程
     */
    public void startEasyAdd() { startEasyAdd(false); }

    public void startEasyAdd(boolean crosshair) {
        if (currentState != EasyAddState.IDLE) {
            Minecraft.getInstance().player.sendSystemMessage(Component.nullToEmpty(I18nManager.translate(this.crosshair ? "crosshairadd.busy" : "easyadd.error.general")));
            EasyAddVisualController.clear();
            return;
        }
        
        // 获取当前维度信息
        Minecraft client = Minecraft.getInstance();
        if (client.level != null && client.player != null) {
            currentDimension = client.level.dimension().identifier().toString();
            startConnection = client.getConnection();
            personalFolder = ClientWorldFolderManager.isLocalEditing() ? ClientWorldFolderManager.getCurrentWorldFolder() : null;
            
            // 注册聊天监听器
            registerChatListener();
            this.crosshair = crosshair;
            visualMode = EasyAddVisualController.consumeVisualStartRequest();
            
            // 设置状态并显示UI
            currentState = EasyAddState.INPUT_NAME;
            if (visualMode) {
                EasyAddVisualController.showNameScreen(null);
            } else {
                EasyAddUI.showNameInputScreen();
            }
        }
    }
    
    /**
     * 注册聊天监听器来捕获用户输入
     */
    private void registerChatListener() {
        if (!chatListenerRegistered) {
            ClientReceiveMessageEvents.CHAT.register((message, signedMessage, sender, params, receptionTimestamp) -> {
                if (currentState != EasyAddState.IDLE) {
                    handleChatInput(message.getString());
                }
            });
            chatListenerRegistered = true;
        }
    }
    
    /**
     * 处理用户聊天输入
     */
    private void handleChatInput(String input) {
        Minecraft client = Minecraft.getInstance();
        if (client.player == null) return;

        if (visualMode) {
            return;
        }
        
        // 移除前缀符号（如果有的话）
        if (input.startsWith("<") && input.contains(">")) {
            int endIndex = input.indexOf(">") + 1;
            if (endIndex < input.length()) {
                input = input.substring(endIndex).trim();
            }
        }
        
        switch (currentState) {
            case INPUT_NAME:
                processNameInput(input, false);
                break;
                
            case INPUT_SURFACE_NAME:
                processSurfaceNameInput(input, false);
                break;
                
            case HEIGHT_SELECTION:
                // 处理高度输入
                if (EasyAddAltitudeManager.isInputtingAltitude()) {
                    EasyAddAltitudeManager.handleAltitudeInput(input);
                }
                break;
                
            case COLOR_INPUT:
                // 处理自定义颜色输入
                handleCustomColorInput(input);
                break;
                
            default:
                break;
        }
    }

    /**
     * 处理图形界面的域名名称输入。
     */
    public void handleVisualNameInput(String input) {
        processNameInput(input, true);
    }

    /**
     * 处理图形界面的联合域名输入。
     */
    public void handleVisualSurfaceNameInput(String input) {
        processSurfaceNameInput(input, true);
    }

    /**
     * 处理图形界面的自定义高度输入。
     */
    public void handleVisualCustomAltitudeInput(String minInput, String maxInput) {
        try {
            double min = Double.parseDouble(minInput.trim());
            double max = Double.parseDouble(maxInput.trim());
            if (max <= min) {
                EasyAddVisualController.showCustomAltitudeScreen("commandui.easyadd.error.altitude_order");
                return;
            }
            proceedWithAltitudeData(new AreaData.AltitudeData(max, min));
        } catch (NumberFormatException e) {
            EasyAddVisualController.showCustomAltitudeScreen("commandui.easyadd.error.number");
        }
    }

    /**
     * 处理图形界面的自定义颜色输入。
     */
    public void handleVisualCustomColorInput(String colorInput) {
        String normalizedColor = normalizeStrictColor(colorInput);
        if (normalizedColor == null) {
            EasyAddVisualController.showCustomColorScreen("commandui.easyadd.error.color");
            return;
        }
        proceedWithColorSelection(normalizedColor);
    }

    /**
     * 统一处理域名名称，聊天和图形流程共用同一套校验。
     */
    private void processNameInput(String input, boolean fromVisual) {
        if (currentState != EasyAddState.INPUT_NAME) {
            return;
        }

        Minecraft client = Minecraft.getInstance();
        if (client.player == null) return;

        String trimmed = input == null ? "" : input.trim();
        if (trimmed.isEmpty()) {
            if (fromVisual) {
                EasyAddVisualController.showNameScreen("commandui.easyadd.error.name_empty");
            }
            return;
        }

        areaName = trimmed;

        // 检查域名名称是否已存在（不检查联合域名）
        boolean nameExists;
        try {
            nameExists = readDimensionAreas().stream().anyMatch(area -> trimmed.equals(area.getName()));
        } catch (VizEditChangeService.EditException failure) {
            if (visualMode || fromVisual) EasyAddVisualController.showNameScreen(failure.getMessage());
            else message(failure.getMessage());
            return;
        }
        if (nameExists) {
            if (visualMode || fromVisual) {
                EasyAddVisualController.showNameScreen("commandui.easyadd.error.name_duplicate");
            } else {
                client.player.sendSystemMessage(Component.nullToEmpty("§c" + I18nManager.translate("easyadd.message.area.name_4") + areaName + I18nManager.translate("easyadd.message.dimension")));
                client.player.sendSystemMessage(Component.nullToEmpty(I18nManager.translate("easyadd.prompt.area.name")));
            }
            return;
        }

        if (!visualMode) {
            client.player.sendSystemMessage(Component.nullToEmpty(I18nManager.translate("easyadd.message.area.name_2") + areaName));
        }

        currentState = EasyAddState.INPUT_SURFACE_NAME;
        if (visualMode) {
            EasyAddVisualController.showSurfaceNameScreen();
        } else {
            EasyAddUI.showSurfaceNameInputScreen();
        }
    }

    /**
     * 统一处理联合域名，空字符串表示不设置联合域名。
     */
    private void processSurfaceNameInput(String input, boolean fromVisual) {
        if (currentState != EasyAddState.INPUT_SURFACE_NAME) {
            return;
        }

        Minecraft client = Minecraft.getInstance();
        if (client.player == null) return;

        surfaceName = input == null || input.trim().isEmpty() ? null : input.trim();
        if (!visualMode) {
            if (surfaceName != null) {
                client.player.sendSystemMessage(Component.nullToEmpty(I18nManager.translate("easyadd.message.area.surface") + surfaceName));
            } else {
                client.player.sendSystemMessage(Component.nullToEmpty(I18nManager.translate("dividearea.message.area.surface")));
            }
        }

        showLevelSelection();
    }

    private void showLevelSelection() {
        currentState = EasyAddState.INPUT_LEVEL;
        if (visualMode) {
            EasyAddVisualController.showLevelScreen();
        } else {
            EasyAddUI.showLevelInputScreen();
        }
    }
    
    /**
     * 处理等级输入（从命令调用）
     */
    public void handleLevelInput(int level) {
        if (currentState != EasyAddState.INPUT_LEVEL) {
            return;
        }
        
        areaLevel = level;
        Minecraft client = Minecraft.getInstance();
        if (!visualMode && client.player != null) {
            client.player.sendSystemMessage(Component.nullToEmpty(I18nManager.translate("easyadd.message.area.level") + level));
        }
        
        baseName = null;
        if (level == 1) beginRecording();
        else showParentSelection();
    }
    
    /**
     * 处理上级域名选择（从命令调用）
     */
    public void handleBaseSelection(String selectedBaseName) {
        if (currentState != EasyAddState.SELECT_BASE) {
            return;
        }
        
        // 移除引号（如果存在）
        baseName = selectedBaseName;
        if (baseName.startsWith("\"") && baseName.endsWith("\"") && baseName.length() > 1) {
            baseName = baseName.substring(1, baseName.length() - 1);
        }
        
        Minecraft client = Minecraft.getInstance();
        if (!visualMode && client.player != null) {
            client.player.sendSystemMessage(Component.nullToEmpty(I18nManager.translate("easyadd.prompt.area.parent") + baseName));
        }
        
        beginRecording();
    }

    private void beginRecording() {
        recordingErrorKey = null;
        currentState = EasyAddState.RECORDING_POINTS;
        if (visualMode) {
            EasyAddVisualController.showRecordingHud();
        } else {
            Minecraft client = Minecraft.getInstance();
            if (client.player != null) client.player.sendSystemMessage(Component.literal(
                crosshair ? I18nManager.translate("crosshairadd.record", areahint.keyhandler.UnifiedKeyHandler.getRecordKeyDisplayName())
                    : I18nManager.translate("easyadd.message.coordinate.record_2") + EasyAddConfig.getRecordKey()
                    + I18nManager.translate("easyadd.message.record_2")));
        }
        if (!recordedPoints.isEmpty()) updateRecordingDisplay();
    }

    /**
     * 加载可选的上级域名
     */
    private void showParentSelection() {
        baseName = null;
        try {
            updateParentAreas(readDimensionAreas());
        } catch (VizEditChangeService.EditException failure) {
            message(failure.getMessage());
            showLevelSelection();
            return;
        }
        if (availableParentAreas.isEmpty()) {
            Minecraft.getInstance().player.sendSystemMessage(
                Component.literal(I18nManager.translate("easyadd.error.level") + (areaLevel - 1) + I18nManager.translate("easyadd.message.area.parent")));
            showLevelSelection();
            return;
        }
        currentState = EasyAddState.SELECT_BASE;
        if (visualMode) EasyAddVisualController.showBaseSelectScreen(availableParentAreas);
        else EasyAddUI.showBaseSelectScreen(availableParentAreas);
    }
    
    private void updateParentAreas(List<AreaData> areas) {
        availableParentAreas.clear();
        for (AreaData area : areas) {
            if (area.getLevel() == areaLevel - 1) availableParentAreas.add(area);
        }
    }

    // 录点、裁剪和保存都绑定在开始向导时的世界、维度和个人目录。
    private boolean inStartingWorld() {
        Minecraft client = Minecraft.getInstance();
        return client.level != null && startConnection == client.getConnection()
            && currentDimension.equals(client.level.dimension().identifier().toString())
            && (personalFolder != null) == ClientWorldFolderManager.isLocalEditing()
            && (personalFolder == null || personalFolder.equals(ClientWorldFolderManager.getCurrentWorldFolder()));
    }

    private static void message(String key) {
        Minecraft client = Minecraft.getInstance();
        if (client.player != null) client.player.sendSystemMessage(Component.literal(I18nManager.translate(key)));
    }
    
    /**
     * 根据向导模式记录玩家位置或准心命中的方块
     */
    public void recordCurrentPosition() {
        if (currentState != EasyAddState.RECORDING_POINTS) {
            return;
        }

        Minecraft client = Minecraft.getInstance();
        if (client.player == null) {
            return;
        }

        if (!inStartingWorld()) {
            message("vizedit.error.session");
            return;
        }
        BlockPos pos = crosshair ? CrosshairTarget.find(client) : client.player.blockPosition();
        if (pos == null) {
            recordingErrorKey = "crosshairadd.miss";
            message(recordingErrorKey);
            return;
        }
        recordingErrorKey = null;
        recordedPoints.add(pos);

        if (!visualMode) {
            client.player.sendSystemMessage(Component.nullToEmpty(I18nManager.translate("easyadd.message.coordinate.record") + recordedPoints.size() + ": §6(" +
                pos.getX() + ", " + pos.getY() + ", " + pos.getZ() + ")"));
        }

        updateRecordingDisplay();

        ClientDebugManager.sendDebugInfo(ClientDebugManager.DebugCategory.EASY_ADD,
            "记录坐标点: " + pos + ", 总计: " + recordedPoints.size());
    }
    
    // 撤回原始录点后，边界预览和后续计算高度都使用剩余的点。
    public void undoLastPoint() {
        if (currentState != EasyAddState.RECORDING_POINTS || recordedPoints.isEmpty()) return;
        if (!inStartingWorld()) {
            message("vizedit.error.session");
            return;
        }
        recordingErrorKey = null;
        recordedPoints.remove(recordedPoints.size() - 1);
        updateRecordingDisplay();
    }

    private void updateRecordingDisplay() {
        BoundVizManager.getInstance().setTemporaryVertices(recordedPoints, !recordedPoints.isEmpty());
        if (!visualMode) EasyAddUI.showRecordingActions(recordedPoints.size());
    }

    private List<AreaData.Vertex> recordedVertices() {
        List<AreaData.Vertex> vertices = new ArrayList<>(recordedPoints.size());
        for (BlockPos pos : recordedPoints) vertices.add(new AreaData.Vertex(pos.getX(), pos.getZ()));
        return vertices;
    }

    /** 完成录点后按当前维度的实际边界裁剪，只有单个无洞区域才能进入高度选择。 */
    public void finishPointRecording() {
        if (currentState != EasyAddState.RECORDING_POINTS) return;
        if (!inStartingWorld()) {
            message("vizedit.error.session");
            return;
        }
        if (recordedPoints.size() < 3) {
            message("easyadd.error.record");
            return;
        }
        try {
            List<AreaData> areas = readDimensionAreas();
            fittedVertices = EasyAddBoundary.fit(recordedVertices(), areaLevel, baseName, areas);
            updateParentAreas(areas);
        } catch (VizEditGeometry.GeometryException failure) {
            message(failure.errorKey());
            resumeRecording(failure.errorKey());
            return;
        } catch (VizEditChangeService.EditException failure) {
            recordingErrorKey = failure.getMessage();
            message(recordingErrorKey);
            return;
        }
        BoundVizManager.getInstance().clearTemporaryVertices();

        // 高度始终来自玩家在世界中录下的点。
        currentState = EasyAddState.HEIGHT_SELECTION;

        // 开始高度选择流程
        EasyAddAltitudeManager.startAltitudeSelection(recordedPoints);
    }
    
    /**
     * 继续高度选择后的流程
     * @param altitudeData 高度数据，null表示使用自动计算
     */
    public void proceedWithAltitudeData(AreaData.AltitudeData altitudeData) {
        if (currentState != EasyAddState.HEIGHT_SELECTION) {
            return;
        }
        
        // 保存高度数据
        customAltitudeData = altitudeData;
        
        // 进入颜色选择状态（新增）
        currentState = EasyAddState.COLOR_SELECTION;
        
        // 显示颜色选择界面
        if (visualMode) {
            EasyAddVisualController.showColorScreen();
        } else {
            EasyAddUI.showColorSelectionScreen();
        }
    }
    
    /**
     * 处理颜色选择后的流程
     * @param selectedColor 选择的颜色
     */
    public void proceedWithColorSelection(String selectedColor) {
        if (currentState != EasyAddState.COLOR_SELECTION && currentState != EasyAddState.COLOR_INPUT) {
            return;
        }
        
        // 保存选择的颜色
        this.selectedColor = selectedColor;
        
        // 进入确认保存状态
        currentState = EasyAddState.CONFIRM_SAVE;
        
        previewAreaData = buildAreaData();
        reviewStartedAt = System.nanoTime();
        if (baseName != null) {
            AreaData parent = findParentArea();
            if (parent == null) {
                message("vizedit.error.parent");
                resumeRecording("vizedit.error.parent");
                return;
            }
            if (!EasyAddGeometry.validateAltitudeInParent(previewAreaData, parent)) {
                message("easyadd.error.area.altitude");
                currentState = EasyAddState.HEIGHT_SELECTION;
                EasyAddAltitudeManager.startAltitudeSelection(recordedPoints);
                return;
            }
        }
        showConfirmation();
    }

    private void showConfirmation() {
        if (visualMode) {
            EasyAddVisualController.showConfirmScreen(previewAreaData);
        } else {
            EasyAddUI.showConfirmSaveScreen(previewAreaData);
        }
    }
    
    /**
     * 处理颜色选择命令
     * @param colorInput 颜色输入
     */
    public void handleColorSelection(String colorInput) {
        if (currentState != EasyAddState.COLOR_SELECTION) {
            return;
        }
        
        Minecraft client = Minecraft.getInstance();
        if (client.player == null) return;
        
        // 处理自定义颜色输入
        if ("custom".equals(colorInput)) {
            currentState = EasyAddState.COLOR_INPUT;
            if (visualMode) {
                EasyAddVisualController.showCustomColorScreen(null);
            } else {
                client.player.sendSystemMessage(Component.nullToEmpty(I18nManager.translate("easyadd.prompt.color")));
                client.player.sendSystemMessage(Component.nullToEmpty(I18nManager.translate("easyadd.message.general_9")));
                client.player.sendSystemMessage(Component.nullToEmpty(I18nManager.translate("command.error.cancel")));
            }
            return;
        }
        
        // 验证颜色格式
        String normalizedColor = normalizeStrictColor(colorInput);
        if (normalizedColor == null) {
            if (visualMode) {
                EasyAddVisualController.showColorScreen();
            } else {
                client.player.sendSystemMessage(Component.nullToEmpty(I18nManager.translate("gui.error.color")));
            }
            return;
        }
        
        // 处理颜色选择
        proceedWithColorSelection(normalizedColor);
    }
    
    /**
     * 处理自定义颜色输入
     * @param colorInput 用户输入的颜色
     */
    private void handleCustomColorInput(String colorInput) {
        Minecraft client = Minecraft.getInstance();
        if (client.player == null) return;
        
        // 验证颜色格式
        String normalizedColor = normalizeStrictColor(colorInput);
        if (normalizedColor == null) {
            client.player.sendSystemMessage(Component.nullToEmpty(I18nManager.translate("easyadd.error.color")));
            client.player.sendSystemMessage(Component.nullToEmpty(I18nManager.translate("easyadd.message.general_10")));
            return;
        }
        
        // 处理颜色选择
        proceedWithColorSelection(normalizedColor);
    }
    
    /**
     * 构建AreaData对象
     */
    private AreaData buildAreaData() {
        // 核对页中的两组顶点都来自贴合后的多边形。
        List<AreaData.Vertex> secondVertices = VizEditGeometry.bounds(fittedVertices);

        // 选择高度数据：自定义优先，否则自动计算
        AreaData.AltitudeData altitude;
        if (customAltitudeData != null) {
            altitude = customAltitudeData;
        } else {
            altitude = EasyAddGeometry.calculateAltitudeRange(recordedPoints);
        }
        
        // 获取玩家名字作为签名
        String signature = Minecraft.getInstance().player.getName().getString();
        
        return new AreaData(areaName, fittedVertices, secondVertices, altitude, areaLevel, baseName, signature, selectedColor, surfaceName);
    }
    
    private void resumeRecording(String errorKey) {
        currentState = EasyAddState.RECORDING_POINTS;
        recordingErrorKey = errorKey;
        fittedVertices = List.of();
        previewAreaData = null;
        if (!inStartingWorld()) return;
        if ("vizedit.error.parent".equals(errorKey)) {
            // 上级可能在录点期间改名或被删除，保留录点并按当前数据重新选择。
            showParentSelection();
            return;
        }
        message("easyadd.record.adjust");
        if (visualMode) EasyAddVisualController.showRecordingHud();
        updateRecordingDisplay();
    }

    // 保存阶段可能碰到其他玩家刚创建的同级域名，需要用原始录点重新核对。
    private static boolean needsNewBoundary(String key) {
        return key.startsWith("easyadd.record.") || key.startsWith("vizedit.error.geometry_")
            || key.equals("vizedit.error.conflict") || key.equals("vizedit.error.parent");
    }
    
    /**
     * 查找上级域名
     */
    private AreaData findParentArea() {
        for (AreaData area : availableParentAreas) {
            if (area.getName().equals(baseName)) {
                return area;
            }
        }
        return null;
    }
    
    /**
     * 确认保存域名
     * @return 个人域名已保存或服务端提交已发出时返回 true
     */
    public boolean confirmSave() {
        if (currentState != EasyAddState.CONFIRM_SAVE) {
            return false;
        }
        
        Minecraft client = Minecraft.getInstance();
        if (client.player == null) return false;
        try {
            if (!inStartingWorld()) {
                message("vizedit.error.session");
                return false;
            }
            // vertices 保留玩家核对的边界，单独附带录点供新版服务端或个人目录用最新数据复算。
            var submission = VizEditChangeService.GSON.toJsonTree(previewAreaData).getAsJsonObject();
            submission.add(EasyAddSubmission.RECORDED_VERTICES, VizEditChangeService.GSON.toJsonTree(recordedVertices()));
            if (personalFolder != null) {
                if (!ClientCommands.createLocalEasyAdd(submission)) return false;
                resetState();
                return true;
            }
            long attempt = System.nanoTime();
            if (!EasyAddNetworking.sendAreaDataToServer(submission, currentDimension, attempt)) {
                return false;
            }
            
            Minecraft.getInstance().player.sendSystemMessage(
                Component.nullToEmpty(I18nManager.translate("easyadd.message.area_3") + areaName + I18nManager.translate("easyadd.message.general")));
            
            currentState = EasyAddState.AWAITING_SAVE;
            submittedAt = attempt;
            return true;
        } catch (VizEditChangeService.EditException failure) {
            message(failure.getMessage());
            if (needsNewBoundary(failure.getMessage())) resumeRecording(failure.getMessage());
            return false;
        } catch (Exception e) {
            Minecraft.getInstance().player.sendSystemMessage(
                Component.nullToEmpty(I18nManager.translate("easyadd.error.area.save") + e.getMessage()));
            ClientDebugManager.sendDebugInfo(ClientDebugManager.DebugCategory.EASY_ADD, 
                "保存失败: " + e.getMessage());
            return false;
        }
    }
    
    // 服务端确认或审批入队后才清除录点，几何冲突时可直接撤回或补点。
    public void handleSaveResponse(long attempt, boolean success, String key) {
        if (currentState != EasyAddState.AWAITING_SAVE && currentState != EasyAddState.CONFIRM_SAVE) return;
        // 超时重发的是同一份核对稿；任一提交成功都可结束，旧失败回执只影响对应的尝试。
        if (attempt - reviewStartedAt < 0 || (!success && attempt != submittedAt)) return;
        submittedAt = 0;
        if (success) {
            Minecraft client = Minecraft.getInstance();
            if (areahint.util.ClientScreenCompat.getScreen(client) instanceof EasyAddConfirmScreen) {
                areahint.util.ClientScreenCompat.setScreen(client, null);
            }
            resetState();
        } else if (needsNewBoundary(key)) {
            resumeRecording(key);
        } else {
            currentState = EasyAddState.CONFIRM_SAVE;
            if (inStartingWorld()) showConfirmation();
        }
    }

    public void checkSaveTimeout() {
        if (currentState != EasyAddState.AWAITING_SAVE || System.nanoTime() - submittedAt < java.util.concurrent.TimeUnit.SECONDS.toNanos(30)) return;
        if (!inStartingWorld()) return;
        currentState = EasyAddState.CONFIRM_SAVE;
        message("vizedit.client.timeout");
        showConfirmation();
    }

    /**
     * 取消EasyAdd流程
     */
    public void cancelEasyAdd() {
        if (Minecraft.getInstance().player != null) {
            Minecraft.getInstance().player.sendSystemMessage(Component.nullToEmpty(I18nManager.translate(crosshair ? "crosshairadd.cancel" : "easyadd.message.cancel")));
        }
        resetState();
    }
    
    /**
     * 重置状态
     */
    public void resetState() {
        startConnection = null;
        personalFolder = null;
        currentState = EasyAddState.IDLE;
        areaName = null;
        surfaceName = null;
        areaLevel = 1;
        baseName = null;
        recordedPoints.clear();
        fittedVertices = List.of();
        recordingErrorKey = null;
        submittedAt = 0;
        currentDimension = null;
        availableParentAreas.clear();
        customAltitudeData = null;
        selectedColor = "#FFFFFF"; // 重置颜色
        previewAreaData = null;
        crosshair = false;
        visualMode = false;
        EasyAddVisualController.clear();

        // 清除边界可视化的临时顶点
        BoundVizManager.getInstance().clearTemporaryVertices();

        // 重置高度管理器
        EasyAddAltitudeManager.reset();
    }
    
    // 使用完整维度快照并兼容 [x,z] 顶点，读取失败时保留向导以便原地重试。
    private List<AreaData> readDimensionAreas() {
        if (!inStartingWorld()) throw new VizEditChangeService.EditException("vizedit.error.session");
        String fileName = getFileNameForCurrentDimension();
        if (fileName == null) throw new VizEditChangeService.EditException("vizedit.error.dimension");
        if (!ClientWorldFolderManager.isAreaDataReady(fileName)) throw new VizEditChangeService.EditException("easyadd.record.syncing");
        Path path = ClientWorldFolderManager.getWorldDimensionFile(fileName);
        try {
            if (Files.notExists(path)) return List.of();
            List<AreaData> areas = JsonHelper.fromJson(Files.readString(path));
            if (areas == null || areas.contains(null)) throw new IOException("域名列表为空或含无效记录");
            return areas;
        } catch (IOException | RuntimeException failure) {
            ClientDebugManager.sendDebugInfo(ClientDebugManager.DebugCategory.EASY_ADD, "读取域名边界失败: " + failure.getMessage());
            throw new VizEditChangeService.EditException("vizedit.error.storage");
        }
    }

    /**
     * 获取当前维度的文件名
     */
    private String getFileNameForCurrentDimension() {
        if (currentDimension == null || !currentDimension.startsWith("minecraft:")) return null;
        return Packets.getFileNameForDimension(currentDimension.substring("minecraft:".length()));
    }
    
    String commandRoot() { return crosshair ? "/areahint crosshairadd " : "/areahint easyadd "; }

    String titleKey(String step) {
        return (crosshair ? "commandui.crosshairadd." : "commandui.easyadd.") + step + ".title";
    }

    boolean isCrosshair() { return crosshair; }

    // Getters
    public EasyAddState getCurrentState() { return currentState; }
    public String getAreaName() { return areaName; }
    public int getAreaLevel() { return areaLevel; }
    public String getBaseName() { return baseName; }
    public List<BlockPos> getRecordedPoints() { return new ArrayList<>(recordedPoints); }
    public String getRecordingErrorKey() { return recordingErrorKey; }
    public String getCurrentDimension() { return currentDimension; }
    public String getSelectedColor() { return selectedColor; }
    public String getSurfaceName() { return surfaceName; }
    public List<AreaData> getAvailableParentAreas() { return new ArrayList<>(availableParentAreas); }
    public AreaData.AltitudeData getCustomAltitudeData() { return customAltitudeData; }
    public AreaData getPreviewAreaData() { return previewAreaData; }
    public boolean isVisualMode() { return visualMode; }

    /**
     * 严格校验颜色，避免无效输入被 ColorUtil.normalizeColor 静默转换为白色。
     */
    private String normalizeStrictColor(String colorInput) {
        if (colorInput == null || colorInput.trim().isEmpty()) {
            return null;
        }
        String trimmed = colorInput.trim();
        if (areahint.util.ColorUtil.isFlashColor(trimmed)) {
            return trimmed;
        }
        String namedColor = areahint.util.ColorUtil.getColorHex(trimmed);
        if (namedColor != null) {
            return namedColor;
        }
        String normalized = trimmed.toUpperCase();
        if (!normalized.startsWith("#")) {
            normalized = "#" + normalized;
        }
        return normalized.matches("^#[0-9A-F]{6}$") ? normalized : null;
    }
}
