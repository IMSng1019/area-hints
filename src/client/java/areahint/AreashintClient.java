package areahint;

import areahint.config.ClientConfig;
import areahint.data.AreaData;
import areahint.data.ConfigData;
import areahint.detection.AreaDetector;
import areahint.detection.AsyncAreaDetector;
import areahint.network.ClientNetworking;
import areahint.render.RenderManager;
import areahint.render.AreaTitleVisibility;
import areahint.titleeditor.TitleContext;
import areahint.titleeditor.TitleProject;
import areahint.titleeditor.TitleVisits;
import areahint.file.FileManager;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.network.ClientPlayNetworkHandler;
import net.minecraft.registry.RegistryKey;
import net.minecraft.util.Identifier;
import net.minecraft.world.dimension.DimensionType;

import areahint.i18n.I18nManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;

/**
 * 区域提示模组 - 客户端主类
 * 负责客户端的初始化、配置管理和玩家位置检测
 */
public class AreashintClient implements ClientModInitializer {
	public static final Logger LOGGER = LoggerFactory.getLogger(Areashint.MOD_ID + "-client");
	
	// 区域检测器和渲染管理器实例
	private static AreaDetector areaDetector;
	private static AsyncAreaDetector asyncAreaDetector;
	private static RenderManager renderManager;
	
	// 当前维度标识符
	private static Identifier currentDimension;
	
	// 可见标题按原有格式化文本去重，返回上级的判断单独使用真实域名。
	private static String lastTitleText;
	private static final TitleVisits titleVisits = new TitleVisits();
	private static final AreaTitleVisibility titleVisibility = new AreaTitleVisibility();
	// 玩家回到同一地址也会建立新的连接，文件和编辑草稿随连接切换。
	private static ClientPlayNetworkHandler currentConnection;
	// 维度标识符缓存：同一个 RegistryKey 实例只转换一次，避免每 tick 分配新的 Identifier
	private static RegistryKey<?> cachedDimensionKey = null;
	private static Identifier cachedDimensionIdentifier = null;
	// 上一次tick时玩家是否为null（用于检测进入世界）
	private static boolean wasPlayerNull = true;
	// 首次维度命名相关
	private static String pendingFirstNameDimId = null; // 等待命名的维度ID
	private static int firstNameTimeoutTicks = 0; // 超时计数器
	private static ClientPlayNetworkHandler dimensionNamesConnection;
	private static boolean dimensionNamesUpdated;
	private static final int FIRST_NAME_TIMEOUT = 6000; // 5分钟 = 6000 ticks
	
	@Override
	public void onInitializeClient() {
		LOGGER.info("区域提示模组客户端初始化中...");

		// 检查并创建配置目录
		initConfigDir();

		// 初始化客户端日志管理器
		areahint.log.ClientLogManager.init();

		// 初始化配置
		ClientConfig.init();
		ClientConfig.correctHintRenderForEnvironment();

		// 初始化区域检测器
		areaDetector = new AreaDetector();
		asyncAreaDetector = new AsyncAreaDetector(areaDetector);

		// 初始化渲染管理器
		renderManager = new RenderManager();
		
		// 初始化维度域名管理器
		areahint.dimensional.ClientDimensionalNameManager.init();
		areahint.dimensional.DimensionalityNameVisualController.register();
		areahint.dimensional.DimensionalityColorVisualController.register();
		
		// 安装当前版本的客户端网络实现：机制 ② 的唯一交接点（实现类在各版本目录里）
		areahint.network.ClientNetworkCompat.install(areahint.network.ClientNetworkCompatFactory.create());

		// 登录握手在进入世界前完成，域名游戏模式通知与编辑界面使用独立的游玩通道。
		areahint.handshake.ClientModHandshake.register();
		areahint.gamemode.AreaGamemodeClient.register();
		areahint.gamemode.ReplaceAreaGamemodeVisualController.register();

		// 初始化网络处理
		ClientNetworking.init();
		// 审批快照与结果使用独立通道，正式世界目录就绪后再拉取并持久化。
		areahint.approval.ApprovalClientManager.register();
		// 个人编辑与服务端会话共用同一套网格和地形画布。
		areahint.vizedit.VizEditClientManager.initialize();
		
		// 初始化维度域名网络处理
		areahint.network.ClientDimensionalNameNetworking.init();
		
		// 初始化客户端世界网络处理
		areahint.network.ClientWorldNetworking.init();
		
		// 初始化SetHigh客户端命令
		areahint.command.SetHighClientCommand.init();
		areahint.command.SetHighVisualController.register();

		// 初始化Teleport客户端交互
		areahint.teleport.TeleportClientManager.init();

		areahint.command.ClientCommands.register();
		// 初始化EasyAdd功能
		initEasyAdd();
		
		// 初始化ExpandArea功能
		initExpandArea();
		
		// 初始化ShrinkArea功能
		initShrinkArea();

		// 初始化AddHint功能
		initAddHint();

		// 初始化DeleteHint功能
		initDeleteHint();

		// 初始化Signature功能
		initSignature();

		// 初始化Description功能
		initDescription();

		// 初始化Subtitle功能
		initSubtitle();

		// 初始化DivideArea功能
		initDivideArea();

		// 初始化Delete功能
		initDelete();

		// 初始化ReplaceButton功能
		initReplaceButton();

		// 初始化Recolor图形流程
		areahint.recolor.RecolorVisualController.register();

		// 初始化Rename图形流程
		areahint.rename.RenameVisualController.register();

		// 初始化BoundViz功能
		initBoundViz();
		// 新版世界渲染签名和内部调试方法会变化，统一在世界绘制末期使用 Fabric 提供的矩阵上下文。
		//? if >=1.21.9 {
		/*areahint.render.WorldRenderBridge.register();*/
		//?} else if >=1.21.6 {
		/*net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents.LAST.register(context ->
				areahint.boundviz.BoundVizRenderer.render(context.matrixStack(), context.positionMatrix(), context.projectionMatrix()));*/
		//?} else if >1.20.4 {
		/*net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents.LAST.register(context ->
				areahint.boundviz.BoundVizRenderer.render(context.matrixStack(), context.positionMatrix()));*/
		//?}

		// 初始化i18n系统
		areahint.i18n.I18nManager.init();

		// 初始化 Xaero 可选兼容与世界地图域名管理协议
		areahint.management.client.AreaManagementClient.register();
		areahint.xaero.XaeroCompat.initialize();

		// 注册统一的X键处理器
		areahint.keyhandler.UnifiedKeyHandler.register();

		// 注册断开连接事件监听器
		registerDisconnectListener();

		// 注册客户端tick事件
		registerTickEvents();

		LOGGER.info("区域提示模组客户端初始化完成!");
	}
	
	/**
	 * 初始化EasyAdd功能
	 */
	private void initEasyAdd() {
		try {
			// 注册按键处理器
			areahint.easyadd.EasyAddKeyHandler.register();
			
			// 注册网络接收器
			areahint.easyadd.EasyAddNetworking.registerClientReceivers();

			// 注册 EasyAdd 图形流程 HUD 和启动超时处理。
			areahint.easyadd.EasyAddVisualController.register();
			areahint.easyadd.EasyAddRecordingHud.register();
			
			LOGGER.info("EasyAdd功能初始化完成");
		} catch (Exception e) {
			LOGGER.error("初始化EasyAdd功能时发生错误", e);
		}
	}
	
	/**
	 * 初始化ExpandArea功能
	 */
	private void initExpandArea() {
		try {
			// 注册按键处理器
			areahint.expandarea.ExpandAreaKeyHandler.register();
			
			// 注册网络接收器
			areahint.expandarea.ExpandAreaClientNetworking.registerClientNetworking();
			
			LOGGER.info("ExpandArea功能初始化完成");
		} catch (Exception e) {
			LOGGER.error("初始化ExpandArea功能时发生错误", e);
		}
	}
	
	/**
	 * 初始化ShrinkArea功能
	 */
	private void initShrinkArea() {
		try {
			// 注册按键处理器
			areahint.shrinkarea.ShrinkAreaKeyHandler.register();

			// 注册网络接收器
			areahint.shrinkarea.ShrinkAreaClientNetworking.registerClientNetworking();

			LOGGER.info("ShrinkArea功能初始化完成");
		} catch (Exception e) {
			LOGGER.error("初始化ShrinkArea功能时发生错误", e);
		}
	}

	/**
	 * 初始化AddHint功能
	 */
	private void initAddHint() {
		try {
			areahint.addhint.AddHintClientNetworking.registerClientReceivers();
			LOGGER.info("AddHint功能初始化完成");
		} catch (Exception e) {
			LOGGER.error("初始化AddHint功能时发生错误", e);
		}
	}

	/**
	 * 初始化DeleteHint功能
	 */
	private void initDeleteHint() {
		try {
			areahint.deletehint.DeleteHintClientNetworking.registerClientReceivers();
			LOGGER.info("DeleteHint功能初始化完成");
		} catch (Exception e) {
			LOGGER.error("初始化DeleteHint功能时发生错误", e);
		}
	}

	/**
	 * 初始化Signature功能
	 */
	private void initSignature() {
		try {
			areahint.signature.SignatureManager.init();
			areahint.signature.SignatureClientNetworking.registerClientReceivers();
			areahint.signature.AddSignatureVisualController.register();
			areahint.signature.DeleteSignatureVisualController.register();
			LOGGER.info("Signature功能初始化完成");
		} catch (Exception e) {
			LOGGER.error("初始化Signature功能时发生错误", e);
		}
	}

	/**
	 * 初始化Description功能
	 */
	private void initDescription() {
		try {
			areahint.description.DescriptionClientNetworking.registerClientReceivers();
			areahint.description.DescriptionKeyHandler.register();
			areahint.description.AddDescriptionVisualController.register();
			areahint.description.ReplaceDescriptionVisualController.register();
			areahint.description.DeleteDescriptionVisualController.register();
			areahint.description.AddDimensionalityDescriptionVisualController.register();
			areahint.description.ReplaceDimensionalityDescriptionVisualController.register();
			areahint.description.DeleteDimensionalityDescriptionVisualController.register();
			LOGGER.info("Description功能初始化完成");
		} catch (Exception e) {
			LOGGER.error("初始化Description功能时发生错误", e);
		}
	}

	/**
	 * 初始化Subtitle功能
	 */
	private void initSubtitle() {
		try {
			// 注册副字幕文本输入阶段的聊天拦截器，使 addsubtitle 的输入体验与 EasyAdd 类似。
			areahint.subtitle.SubtitleManager.init();
			areahint.subtitle.SubtitleNetworking.registerClientReceivers();
			areahint.subtitle.AddSubtitleVisualController.register();
			areahint.subtitle.ReplaceSubtitleVisualController.register();
			areahint.subtitle.DeleteSubtitleVisualController.register();
			areahint.subtitle.ReplaceSubtitleColorVisualController.register();
			areahint.subtitle.ReplaceSubtitleSizeVisualController.register();
			LOGGER.info("Subtitle功能初始化完成");
		} catch (Exception e) {
			LOGGER.error("初始化Subtitle功能时发生错误", e);
		}
	}

	/**
	 * 初始化DivideArea功能
	 */
	private void initDivideArea() {
		try {
			areahint.dividearea.DivideAreaClientNetworking.registerClientNetworking();
			LOGGER.info("DivideArea功能初始化完成");
		} catch (Exception e) {
			LOGGER.error("初始化DivideArea功能时发生错误", e);
		}
	}

	/**
	 * 初始化Delete功能
	 */
	private void initDelete() {
		try {
			// 注册网络接收器
			areahint.delete.DeleteNetworking.registerClientReceivers();
			areahint.delete.DeleteVisualController.register();

			LOGGER.info("Delete功能初始化完成");
		} catch (Exception e) {
			LOGGER.error("初始化Delete功能时发生错误", e);
		}
	}

	/**
	 * 初始化ReplaceButton功能
	 */
	private void initReplaceButton() {
		try {
			// 注册按键监听器
			areahint.replacebutton.ReplaceButtonKeyListener.register();

			// 注册网络接收器
			areahint.replacebutton.ReplaceButtonNetworking.registerClientReceivers();

			// 注册ReplaceButton图形流程的启动超时处理
			areahint.replacebutton.ReplaceButtonVisualController.register();

			LOGGER.info("ReplaceButton功能初始化完成");
		} catch (Exception e) {
			LOGGER.error("初始化ReplaceButton功能时发生错误", e);
		}
	}

	/**
	 * 初始化BoundViz功能
	 */
	private void initBoundViz() {
		try {
			// 初始化BoundViz管理器
			areahint.boundviz.BoundVizManager.getInstance();

			LOGGER.info("BoundViz功能初始化完成");
		} catch (Exception e) {
			LOGGER.error("初始化BoundViz功能时发生错误", e);
		}
	}

	/**
	 * 检查并创建外部配置目录
	 */
	private void initConfigDir() {
		try {
			// 使用FileManager获取配置目录
			Path configDirPath = FileManager.checkFolderExist();
			// 创建配置文件
			FileManager.createDefaultConfigFile(getConfigFile());
			LOGGER.info("配置目录初始化完成：{}", configDirPath);
		} catch (IOException e) {
			LOGGER.error("创建配置文件失败: " + e.getMessage());
		}
	}
	

	/**
	 * 解析当前维度标识符：同一个 RegistryKey 实例重复出现时复用上次结果，避免每 tick 分配新对象。
	 */
	private static Identifier resolveDimensionIdentifier(MinecraftClient client) {
		// 1.20.5 起 ClientWorld.getDimensionKey 改名为 getRegistryKey，故按版本分支
		//? if <=1.20.4 {
		RegistryKey<?> dimensionKey = client.world.getDimensionKey();
		//?} else {
		/*RegistryKey<?> dimensionKey = client.world.getRegistryKey();*/
		//?}
		if (dimensionKey == cachedDimensionKey && cachedDimensionIdentifier != null) {
			return cachedDimensionIdentifier;
		}
		Identifier identifier = dimensionKey.getValue();
		cachedDimensionKey = dimensionKey;
		cachedDimensionIdentifier = identifier;
		return identifier;
	}

	/**
	 * 注册断开连接事件监听器
	 * 在玩家退出世界/服务器时清理状态
	 */
	private void registerDisconnectListener() {
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			// 先在线程安全缓存中使旧连接失效，阻止已经排队的数据包任务重新写入
			areahint.network.ClientNetworking.invalidateAreaDataConnection(handler);

			// Fabric 可能从网络线程触发断开事件，其余客户端状态统一回到主线程清理
			client.execute(() -> {
				if (client.getNetworkHandler() != null && client.getNetworkHandler() != handler) {
					LOGGER.info("旧连接清理执行前已建立新连接，已跳过延迟清理");
					return;
				}

				LOGGER.info("检测到断开连接,清理世界文件夹管理器状态");
				areahint.integration.ClientAreaApi.stop();
				areahint.world.ClientWorldFolderManager.resetState();
				areahint.approval.ApprovalClientManager.reset();

				currentDimension = null;
				lastTitleText = null;
				currentConnection = null;
				titleVisits.clear();
				renderManager.clearAreaTitle();
				dimensionNamesConnection = null;
				dimensionNamesUpdated = false;
				areahint.easyadd.EasyAddManager.getInstance().resetState();
				cachedDimensionKey = null;
				cachedDimensionIdentifier = null;
				wasPlayerNull = true;
				titleVisibility.reset();
				pendingFirstNameDimId = null;
				firstNameTimeoutTicks = 0;

				areahint.log.AreaChangeTracker.reset();
				areahint.soundevent.DomainSoundTracker.reset();
				areahint.soundevent.SoundEventManager.resetWarnings();
				areahint.soundevent.TitleAudioClient.disconnect();
				ClientConfig.titleFonts().releasePages();
				areahint.description.DescriptionManager.getInstance().reset();
				asyncAreaDetector.reset();
				areahint.xaero.AreaOverlayRepository.getInstance().clear();
				areahint.management.client.AreaManagementClient.clear();

				LOGGER.info("世界文件夹管理器状态已清理");
			});
		});
	}

	/**
	 * 注册客户端tick事件，用于检测玩家位置
	 */
	private void registerTickEvents() {
		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			ClientPlayerEntity player = client.player;
			boolean justLeftWorld = !wasPlayerNull && (player == null || client.world == null);
			
			// 检测玩家状态变化（从null变为非null = 刚进入世界）
			boolean justEnteredWorld = wasPlayerNull && (player != null && client.world != null);
			wasPlayerNull = (player == null || client.world == null);
			if (justLeftWorld) {
				areahint.xaero.AreaOverlayRepository.getInstance().clear();
				areahint.management.client.AreaManagementClient.clear();
			}
			areahint.management.client.AreaManagementClient.tick();
			areahint.approval.ApprovalClientManager.tick();
			
			if (player == null || client.world == null) {
				return;
			}
			
			// 即使地址相同，重连后也要重新选择个人目录或接收服务端数据。
			Identifier dimension = resolveDimensionIdentifier(client);
			var connection = client.getNetworkHandler();
			boolean serverChanged = currentConnection != connection;
			currentConnection = connection;
			areahint.world.ClientWorldFolderManager.updateConnection();
			
			boolean dimensionChanged = currentDimension == null || !currentDimension.equals(dimension);
			
			// 如果刚进入世界、维度变化或服务器变化，则执行检测和显示逻辑
			if (justEnteredWorld || dimensionChanged || serverChanged) {
				LOGGER.info("触发域名显示 - 刚进入世界: {}, 维度变化: {}, 服务器变化: {}",
					justEnteredWorld, dimensionChanged, serverChanged);

				// 如果刚进入世界，通知日志管理器
				if (justEnteredWorld) {
					areahint.log.AreaChangeTracker.onWorldEnter();
				}

				// 只有在维度或服务器变化时才重新加载数据和初始化
				if (dimensionChanged || serverChanged) {
					if (serverChanged) titleVisits.clear();
					else titleVisits.leave();
					// 重置区域追踪器、描述交互状态
					areahint.log.AreaChangeTracker.reset();
					areahint.description.DescriptionManager.getInstance().reset();

					if (serverChanged) areahint.easyadd.EasyAddManager.getInstance().resetState();
					
					String dimensionFileName = getDimensionFileName(dimension);
					LOGGER.info("检测到维度变化为：{}，加载对应的区域文件：{}", dimension.toString(), dimensionFileName);
					areaDetector.loadAreaData(dimensionFileName);
				}
				
				// 更新当前状态
				currentDimension = dimension;
				
				// 首次检测等待当前世界的正式数据，旧标题和在途结果在此作废。
				asyncAreaDetector.reset();
				renderManager.clearAreaTitle();
				lastTitleText = null;
				titleVisibility.reset();
				clearPendingFirstName();
			}

			areahint.integration.ClientAreaApi.tick(connection, dimension.toString());
			// 首次命名以当前连接收到的维度名单为准，兼容晚于进服首帧的握手。
			if (dimensionNamesConnection != null && dimensionNamesConnection == connection
					&& (dimensionNamesUpdated || dimensionChanged || justEnteredWorld || serverChanged)) {
				dimensionNamesUpdated = false;
				String dimId = dimension.toString();
				if (!dimId.equals(areahint.dimensional.ClientDimensionalNameManager.getDimensionalName(dimId))) {
					clearPendingFirstName();
				} else if (pendingFirstNameDimId == null) {
					pendingFirstNameDimId = dimId;
					firstNameTimeoutTicks = FIRST_NAME_TIMEOUT;
					areahint.dimensional.DimensionalNameUI.showFirstNamePrompt(dimId);
					LOGGER.info("已提示为维度 {} 首次命名", dimId);
				}
			}

			// 首次维度命名超时处理
			if (pendingFirstNameDimId != null) {
				firstNameTimeoutTicks--;
				if (firstNameTimeoutTicks <= 0) {
					String dimPath = currentDimension != null ? currentDimension.getPath() : pendingFirstNameDimId;
					areahint.network.ClientDimNameNetworking.sendFirstDimName(pendingFirstNameDimId, dimPath);
					if (player != null) {
						player.sendMessage(net.minecraft.text.Text.of(I18nManager.translate("message.message.name_4") + dimPath), false);
					}
					pendingFirstNameDimId = null;
					firstNameTimeoutTicks = 0;
				}
			}

			if (!ClientConfig.isEnabled()) {
				clearAreaDisplayState();
				return;
			}

			if (!titleVisibility.hasDetection()) {
				// 等当前维度的数据就绪后再读取此刻的玩家坐标；等待期间也不提交异步检测。
				if (areahint.world.ClientWorldFolderManager.isAreaDataReady(getDimensionFileName(currentDimension))) {
					detectCurrentArea(player);
				}
				return;
			}

			if (areaDetector.shouldDetect()) {
				asyncAreaDetector.trySubmitDetection(player.getX(), player.getY(), player.getZ());
			}
			AsyncAreaDetector.DetectionResult result = asyncAreaDetector.pollResult();
			if (result != null) {
				updateAreaTitle(result.areaData, result.formattedName);
			}
		});
	}

	private static void detectCurrentArea(ClientPlayerEntity player) {
		AreaData area = areaDetector.findAreaRaw(player.getX(), player.getY(), player.getZ());
		updateAreaTitle(area, areaDetector.formatAreaNameFromData(area));
	}

	private static void updateAreaTitle(AreaData area, String areaName) {
		areahint.log.AreaChangeTracker.handlePrecomputedChange(area, currentDimension);
		// 先记录真实到达，再按可见性决定是否播放。隐藏返回上级时不会错误沿用子级身份。
		TitleProject.Visit visit = titleVisits.enter(currentDimension.toString(),
				area == null ? null : area.getName(), area == null ? null : area.getId());
		TitleProject project = ClientConfig.getTitleProject();
		TitleContext context = visit != null && project != null && project.advanced() ? titleContext(area) : null;
		// 完整工程统一按实际出队时刻播放，即便沿用旧提示音也只在此记录到达，不提前发声。
		areahint.soundevent.DomainSoundTracker.update(area, currentDimension,
				project != null && (visit == null || context != null));
		boolean wasVisible = titleVisibility.isVisible();
		if (!titleVisibility.update(area == null ? null : area.getName(),
				ClientConfig.shouldHideParentTitleOnReturn(), areaDetector::getParentAreaName)) {
			if (wasVisible) renderManager.clearAreaTitle();
			return;
		}
		if (project != null) {
			if (visit == null) return;
			if (context != null) {
				lastTitleText = areaName;
				renderManager.showProject(project, context, visit);
				return;
			}
			// 纯时长工程沿用旧绘制路径，同名联合域名仍需要从零播放。
			renderManager.clearAreaTitle();
		} else if (wasVisible && Objects.equals(lastTitleText, areaName)) {
			return;
		}
		lastTitleText = areaName;
		TitleContent title = titleContent(area, areaName);
		renderManager.showAreaParts(title.text(), title.parts(), title.subtitle(), title.subtitleColor());
	}

	// 去重仍使用原格式化文本，预览和 HUD 共享同一份域名颜色分段。
	public record TitleContent(String text, List<TitleContext.Part> parts, String subtitle, String subtitleColor) {}

	private static TitleContent titleContent(AreaData area, String areaName) {
		if (areaName != null) {
			return new TitleContent(areaName, areaDetector.titleParts(area, areaName),
					getAreaSubtitle(area), getAreaSubtitleColor(area));
		}
		String id = currentDimension.toString();
		String name = areahint.dimensional.ClientDimensionalNameManager.getDimensionalName(id);
		String color = areahint.dimensional.ClientDimensionalNameManager.getDimensionalColor(id);
		return new TitleContent(name, List.of(new TitleContext.Part(name, color)), null, null);
	}

	private static TitleContext titleContext(AreaData area) {
		String id = currentDimension.toString();
		return areaDetector.titleContext(area, id,
				areahint.dimensional.ClientDimensionalNameManager.getDimensionalName(id),
				areahint.dimensional.ClientDimensionalNameManager.getDimensionalColor(id));
	}

	public record TitlePreview(TitleContext context, TitleContent standard) {}

	// 进入编辑器时只查询一次现有索引，绝不进入到访、日志、可见性或声音处理流程。
	public static TitlePreview previewTitle() {
		MinecraftClient client = MinecraftClient.getInstance();
		var player = client.player;
		if (player == null || client.world == null || currentDimension == null || !ClientConfig.isEnabled()
				|| !currentDimension.equals(resolveDimensionIdentifier(client))
				|| !areahint.world.ClientWorldFolderManager.isAreaDataReady(getDimensionFileName(currentDimension))) {
			return null;
		}
		AreaData area = areaDetector.findAreaRaw(player.getX(), player.getY(), player.getZ());
		return new TitlePreview(titleContext(area), titleContent(area, areaDetector.formatAreaNameFromData(area)));
	}

	/**
	 * 获取外部配置目录路径
	 * @return 配置目录路径
	 */
	public static Path getConfigDir() {
		return FileManager.getConfigFolder();
	}
	
	/**
	 * 获取配置文件路径
	 * @return 配置文件路径
	 */
	public static Path getConfigFile() {
		return FileManager.getClientConfigFile();
	}
	
	/**
	 * 获取区域检测器实例
	 * @return 区域检测器
	 */
	public static AreaDetector getAreaDetector() {
		return areaDetector;
	}
	
	// 数据包、配置或世界信息替换索引时，丢弃仍基于旧索引计算的异步结果。
	public static void reloadAreaIndex(String fileName) {
		asyncAreaDetector.reset();
		areahint.integration.ClientAreaApi.invalidate();
		areaDetector.loadAreaData(fileName);
	}

	/**
	 * 获取渲染管理器实例
	 * @return 渲染管理器
	 */
	public static RenderManager getRenderManager() {
		return renderManager;
	}

	/**
	 * 获取域名副字幕文本。
	 * 只有域名文件里真实存在 subtitle 且内容非空时才显示副字幕，符合“没有字段则不显示副字幕”的规则。
	 */
	private static String getAreaSubtitle(AreaData area) {
		return area != null && area.hasSubtitle() ? area.getSubtitle() : null;
	}

	/**
	 * 获取域名副字幕颜色。
	 * 副字幕颜色只在副字幕存在时生效，避免缺少 subtitle 字段的旧域名被误显示空副字幕。
	 */
	private static String getAreaSubtitleColor(AreaData area) {
		return area != null && area.hasSubtitle() ? area.getSubtitleColor() : null;
	}

	/**
	 * 清理当前域名显示相关的运行状态。
	 * 模组关闭时只停止域名显示和检测，不清理已经接收并保存到本地的服务端文件。
	 */
	public static void clearAreaDisplayState() {
		lastTitleText = null;
		titleVisibility.reset();
		areahint.log.AreaChangeTracker.reset();

		if (asyncAreaDetector != null) {
			asyncAreaDetector.reset();
		}

		if (renderManager != null) {
			renderManager.clearAreaTitle();
		}
	}
	
	/**
	 * 强制重新检测当前区域（在网络同步完成后调用）
	 */
	// 名单可能在玩家或世界就绪前到达，统一由当前连接的下一帧检查。
	public static void onServerDimensionalNames(ClientPlayNetworkHandler connection) {
		dimensionNamesConnection = connection;
		dimensionNamesUpdated = true;
	}

	/** 清除已完成或已离开维度的首次命名倒计时。 */
	public static void clearPendingFirstName() {
		pendingFirstNameDimId = null;
		firstNameTimeoutTicks = 0;
	}

	public static void forceRedetectCurrentArea() {
		try {
			MinecraftClient client = MinecraftClient.getInstance();
			ClientPlayerEntity player = client.player;
			
			if (player == null || client.world == null) {
				LOGGER.warn("无法进行强制重新检测：玩家或世界为null");
				return;
			}
			
			// 重新加载当前维度的区域数据
			if (currentDimension != null) {
				String dimensionFileName = getDimensionFileName(currentDimension);
				LOGGER.info("强制重新加载维度{}的区域文件：{}", currentDimension.toString(), dimensionFileName);

				// 先使旧文件产生的在途异步结果失效，防止其覆盖本次同步检测
				reloadAreaIndex(dimensionFileName);

				// 关闭状态下只重新加载同步文件，不进行域名计算，也不显示维度域名。
				if (!ClientConfig.isEnabled()) {
					clearAreaDisplayState();
					LOGGER.info("模组已关闭，网络同步后仅重新加载域名文件，不执行检测和显示");
					return;
				}
				
				if (areahint.world.ClientWorldFolderManager.isAreaDataReady(dimensionFileName)
						&& currentDimension.equals(resolveDimensionIdentifier(client))) {
					detectCurrentArea(player);
				}
			}
			
		} catch (Exception e) {
			LOGGER.error("强制重新检测当前区域时发生错误", e);
		}
	}
	
	/**
	 * 从配置界面一次性应用客户端配置，并刷新依赖配置的客户端系统。
	 * @param draft 草稿配置
	 * @param recordKeyChanged 记录按键是否变化
	 */
	public static void applyClientConfig(ConfigData draft, boolean recordKeyChanged) {
		LOGGER.info("应用客户端配置界面修改...");
		ClientConfig.apply(draft);
		ClientConfig.correctHintRenderForEnvironment();
		I18nManager.loadLanguage(ClientConfig.getLanguage());
		areahint.network.ClientNetworking.sendLanguageToServer();

		if (recordKeyChanged) {
			areahint.keyhandler.UnifiedKeyHandler.reregisterKey();
		}

		if (renderManager != null) {
			renderManager.updateRenderMode();
			LOGGER.info("渲染管理器已更新");
		}

		areahint.boundviz.BoundVizManager.getInstance().applyConfigEnabled(ClientConfig.isBoundVizEnabled());
		LOGGER.info("边界可视化状态和数据已重新加载");

		reloadCurrentDimensionAreaData();
	}

	/**
	 * 重新加载配置和区域数据
	 */
	public static void reload() {
		LOGGER.info("重新加载区域提示模组配置和区域数据...");
		ClientConfig.load();
		ClientConfig.correctHintRenderForEnvironment();

		// 更新渲染管理器的渲染模式（这会重新读取域名标题大小配置）
		if (renderManager != null) {
			renderManager.updateRenderMode();
			LOGGER.info("渲染管理器已更新");
		}

		// 维度域名配置由服务端同步，不在此处重置
		LOGGER.info("维度域名配置保持服务端同步状态");

		// 重新加载边界可视化数据
		areahint.boundviz.BoundVizManager.getInstance().reload();
		LOGGER.info("边界可视化数据已重新加载");

		reloadCurrentDimensionAreaData();
	}

	private static void reloadCurrentDimensionAreaData() {
		if (currentDimension == null || areaDetector == null) {
			return;
		}

		String dimensionFileName = getDimensionFileName(currentDimension);
		LOGGER.info("重新加载维度{}的区域文件：{}", currentDimension.toString(), dimensionFileName);

		// 获取文件路径并检查是否存在：这里只用文件大小做日志，不再为日志整份读取文件（loadAreaData 会读取一次）
		if (dimensionFileName == null) {
            reloadAreaIndex(null);
            return;
        }
        Path areaFile = areahint.world.ClientWorldFolderManager.getWorldDimensionFile(dimensionFileName);
		LOGGER.info("[调试] 重新加载区域文件路径: {}", areaFile.toAbsolutePath());
		try {
			if (java.nio.file.Files.exists(areaFile)) {
				LOGGER.info("[调试] 区域文件大小: {} 字节", java.nio.file.Files.size(areaFile));
			} else {
				LOGGER.warn("[调试] 区域文件不存在: {}", areaFile.toAbsolutePath());
			}
		} catch (java.io.IOException e) {
			LOGGER.error("读取区域文件信息失败", e);
		}

		reloadAreaIndex(dimensionFileName);
	}
	
	/**
	 * 根据维度标识符获取对应的区域数据文件名（静态方法）
	 * @param dimension 维度标识符
	 * @return 区域数据文件名
	 */
	public static String getDimensionFileName(Identifier dimension) {
        // 自定义维度只使用自己的维度域名，禁止借用同路径的原版文件。
        return areahint.integration.ServerAreaApi.fileName(dimension.toString());
	}
}
