package areahint;

import areahint.command.ServerCommands;
import areahint.file.FileManager;
import areahint.i18n.ServerI18nManager;
import areahint.map.BlueMapCompat;
import areahint.network.ServerNetworking;
import areahint.permission.PermissionNodes;
import areahint.permission.PermissionService;
import areahint.permission.LuckPermsCompat;
import areahint.urban.AtpCitySync;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityLevelChangeEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.server.MinecraftServer;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;
import java.nio.file.Files;
import java.io.IOException;

/**
 * 区域提示模组 - 服务端主类
 * 负责服务端的初始化、命令注册和文件管理
 */
public class Areashint implements ModInitializer {
	public static final String MOD_ID = "areas-hint";

	// This logger is used to write text to the console and the log file.
	// It is considered best practice to use your mod id as the logger's name.
	// That way, it's clear which mod wrote info, warnings, and errors.
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);
	
	// 各维度区域数据文件名
	public static final String OVERWORLD_FILE = "overworld.json";
	public static final String NETHER_FILE = "the_nether.json";
	public static final String END_FILE = "the_end.json";
	
	// 服务器实例引用
	private static MinecraftServer server;

	@Override
	public void onInitialize() {
		// This code runs as soon as Minecraft is in a mod-load-ready state.
		// However, some things (like resources) may still be uninitialized.
		// Proceed with mild caution.

		LOGGER.info("区域提示模组服务端初始化中...");

		// 安装当前版本的网络实现：必须先于任何会注册接收器的初始化（机制 ② 的唯一交接点）
		areahint.network.NetworkCompat.install(areahint.network.NetworkCompatFactory.create());

		// 登录阶段检查模组版本，游戏阶段仅接收客户端的域名游戏模式复核通知。
		areahint.handshake.ServerModHandshake.register();
		areahint.gamemode.AreaGamemodeManager.register();

		// 初始化服务端国际化
		ServerI18nManager.init();

		// 初始化 BlueMap 兼容层
		BlueMapCompat.init();

		// 初始化文件管理
		initConfigDir();

		// 初始化服务端日志管理器
		areahint.log.ServerLogManager.init();

		// 初始化服务端日志网络处理
		areahint.log.ServerLogNetworking.init();
		
		// 初始化维度域名管理器
		areahint.dimensional.DimensionalNameManager.init();
		
		// 初始化维度域名网络处理
		areahint.network.DimensionalNameNetworking.init();
		
		// 初始化服务端世界网络处理
		areahint.network.ServerWorldNetworking.init();
		
		// 服务端完成启动后主动登记全部权限节点，确保 LuckPerms editor 不依赖玩家先触发命令。
		ServerLifecycleEvents.SERVER_STARTED.register(LuckPermsCompat::registerPermissionNodes);
		// 注册服务器启动事件监听器
		ServerLifecycleEvents.SERVER_STARTING.register(this::onServerStarting);
		// 注册服务器停止事件监听器
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			LuckPermsCompat.shutdown();
			onServerStopped(server);
		});
		ServerLifecycleEvents.SERVER_STARTED.register(areahint.integration.ServerAreaApi::refreshAll);
		if (FabricLoader.getInstance().isModLoaded(AtpCitySync.MOD_ID)) {
			ServerLifecycleEvents.SERVER_STARTED.register(AtpCitySync::start);
		}
		ServerTickEvents.END_SERVER_TICK.register(server -> areahint.api.internal.ApiRuntime.SERVER.tick());
		ServerTickEvents.END_SERVER_TICK.register(server -> BlueMapCompat.onServerTick(System.currentTimeMillis()));

		// 初始化服务端网络处理
		ServerNetworking.init();

		// 审批通道独立注册，正式域名写入仍由原功能入口完成权限校验。
		areahint.approval.ApprovalNetworking.register();
		areahint.vizedit.VizEditNetworking.register();

		// 初始化 Xaero 世界地图域名管理能力查询
		areahint.management.AreaManagementServerNetworking.register();
		
		// 初始化EasyAdd服务端网络处理
		areahint.easyadd.EasyAddServerNetworking.registerServerReceivers();

		// 初始化Rename服务端网络处理
		areahint.command.RenameAreaCommand.registerServerReceivers();

		// 初始化ExpandArea服务端网络处理
		areahint.expandarea.ExpandAreaServerNetworking.registerServerNetworking();
		
		// 初始化ShrinkArea服务端网络处理
		areahint.shrinkarea.ShrinkAreaServerNetworking.registerServerNetworking();

		// 初始化AddHint服务端网络处理
		areahint.addhint.AddHintServerNetworking.registerServerReceivers();

		// 初始化DeleteHint服务端网络处理
		areahint.deletehint.DeleteHintServerNetworking.registerServerReceivers();

		// 初始化Signature服务端网络处理
		areahint.signature.SignatureServerNetworking.registerServerReceivers();

		// 初始化Description服务端网络处理
		areahint.description.DescriptionServerNetworking.registerServerReceivers();

		// 初始化Subtitle服务端网络处理
		areahint.subtitle.SubtitleCommand.registerServerReceivers();

		// 初始化DivideArea服务端网络处理
		areahint.dividearea.DivideAreaServerNetworking.registerServerNetworking();
		
		// 注册维度变更事件 - 首次进入未命名维度时提示OP命名
		ServerEntityLevelChangeEvents.AFTER_PLAYER_CHANGE_LEVEL.register((player, origin, destination) -> {
			String dimId = destination.dimension().identifier().toString();
			if (PermissionService.hasCommandPermission(player, PermissionNodes.DIMENSIONALITY_NAME, 2)
				&& !areahint.dimensional.DimensionalNameManager.hasDimensionalName(dimId)) {
				// 自动注册该维度（使用维度ID作为默认名称）
				areahint.dimensional.DimensionalNameManager.setDimensionalName(
					dimId, dimId, areahint.util.ProfileCompat.name(player.getGameProfile()));
				areahint.dimensional.DimensionalNameManager.saveDimensionalNames();
				// 提示OP玩家命名
				MutableComponent msg = Component.translatable("message.message.dimension_3").append(Component.literal(dimId));
				player.sendSystemMessage(msg);
				MutableComponent nameBtn = Component.translatable("message.button.dimension_3")
					.setStyle(Style.EMPTY
						// 1.21.5 起 ClickEvent/HoverEvent 由构造器改为具体记录类型（SuggestCommand / ShowText）
						/*.withClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND,
							"/areahint dimensionalityname select \"" + dimId + "\""))
						.withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
							Text.translatable("message.hover.dimension.setname").append(Text.literal(dimId)))));
						*/
						.withClickEvent(new ClickEvent.SuggestCommand("/areahint dimensionalityname select \"" + dimId + "\""))
						.withHoverEvent(new HoverEvent.ShowText(Component.translatable("message.hover.dimension.setname").append(Component.literal(dimId)))));
				player.sendSystemMessage(nameBtn);
				// 同步给客户端
				areahint.network.DimensionalNameNetworking.sendDimensionalNamesToClient(player);
			}
		});

		// 注册命令
		ServerCommands.register();
		
		LOGGER.info("区域提示模组服务端初始化完成!");
	}
	
	/**
	 * 检查并创建外部配置目录
	 */
	private void initConfigDir() {
		try {
			// 使用FileManager获取配置目录
			Path configDirPath = FileManager.checkFolderExist();
			LOGGER.info("配置目录初始化完成: {}", configDirPath);
			
			// 注意：默认区域文件现在将在世界文件夹初始化时创建
			
		} catch (Exception e) {
			LOGGER.error("初始化配置目录失败: " + e.getMessage());
		}
	}
	
	/**
	 * 服务器启动事件处理
	 * @param minecraftServer 服务器实例
	 */
	private void onServerStarting(MinecraftServer minecraftServer) {
		server = minecraftServer;
		LOGGER.info("区域提示模组: 服务器启动中");
		
		// 初始化世界文件夹管理器
		areahint.world.WorldFolderManager.initializeServerWorld(minecraftServer);
		areahint.config.ServerConfig.load();
		areahint.mob.MobAreaProtection.start();
		areahint.approval.ApprovalManager.initialize(minecraftServer);

		// 世界文件夹就绪后重新加载维度域名（init时世界路径尚未初始化）
		areahint.dimensional.DimensionalNameManager.loadDimensionalNames();

		// 初始化 BlueMap 服务端同步
		areahint.integration.ServerAreaApi.start(minecraftServer);
		BlueMapCompat.onServerStarted(minecraftServer);
	}
	
	/**
	 * 服务器停止事件处理
	 * @param minecraftServer 服务器实例
	 */
	private void onServerStopped(MinecraftServer minecraftServer) {
		AtpCitySync.stop();
		areahint.mob.MobAreaProtection.clear();
		areahint.api.internal.ApiRuntime.SERVER.stop();
		BlueMapCompat.onServerStopped();
		areahint.approval.ApprovalManager.reset();
		server = null;
		LOGGER.info("区域提示模组: 服务器已停止");

		// 关闭服务端日志管理器
		areahint.log.ServerLogManager.shutdown();
	}
	
	/**
	 * 获取服务器实例
	 * @return 当前服务器实例
	 */
	public static MinecraftServer getServer() {
		return server;
	}
	
	/**
	 * 获取外部配置目录路径
	 * @return 配置目录路径
	 */
	public static Path getConfigDir() {
		return FileManager.getConfigFolder();
	}
}
