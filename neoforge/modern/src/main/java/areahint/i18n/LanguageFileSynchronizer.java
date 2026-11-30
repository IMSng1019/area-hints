package areahint.i18n;

import areahint.Areashint;
import areahint.file.FileManager;
import areahint.platform.ModPlatform;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;

/**
 * 语言文件同步器
 * 负责在模组启动时把内置翻译同步到本地 areas-hint/lang 目录。
 */
public final class LanguageFileSynchronizer {
    private static final String LANG_FOLDER = "lang";
    private static final String RESOURCE_LANG_DIR = "assets/areas-hint/lang";
    private static final List<String> FALLBACK_LANGUAGES = List.of("zh_cn", "en_us");

    private LanguageFileSynchronizer() {
    }

    /**
     * 同步所有内置语言文件，本地额外自定义语言文件不会被删除或修改。
     */
    public static void syncBundledLanguageFiles() {
        Path langDir = FileManager.getConfigFolder().resolve(LANG_FOLDER);
        if (!ensureLangFolder(langDir)) {
            return;
        }

        SyncSummary summary = new SyncSummary();
        var owner = ModPlatform.container(Areashint.MOD_ID);
        if (owner.isPresent()) {
            // FML 的资源可能来自开发目录或嵌套归档，直接遍历容器内的语言条目。
            var contents = owner.get().getModInfo().getOwningFile().getFile().getContents();
            contents.visitContent(RESOURCE_LANG_DIR + "/", (name, entry) -> {
                String fileName = name.substring(name.lastIndexOf('/') + 1);
                if (fileName.endsWith(".json")) {
                    try {
                        recordResult(syncLanguageContent(langDir.resolve(fileName), entry.readAllBytes()), summary);
                    } catch (IOException error) {
                        Areashint.LOGGER.error("同步内置翻译失败 {}", name, error);
                    }
                }
            });
        } else {
            syncFallbackLanguages(langDir, summary);
        }

        if (summary.copied > 0 || summary.updated > 0) {
            Areashint.LOGGER.info("语言文件同步完成: 新建 {} 个，更新 {} 个，未变更 {} 个",
                    summary.copied, summary.updated, summary.unchanged);
        }
    }

    private static boolean ensureLangFolder(Path langDir) {
        try {
            if (Files.notExists(langDir)) {
                Files.createDirectories(langDir);
                Areashint.LOGGER.info("已创建语言文件夹: {}", langDir);
            }
            return true;
        } catch (IOException e) {
            Areashint.LOGGER.error("创建语言文件夹失败: {}", e.getMessage());
            return false;
        }
    }

    private static void syncFallbackLanguages(Path langDir, SyncSummary summary) {
        for (String language : FALLBACK_LANGUAGES) {
            String fileName = language + ".json";
            String resourcePath = RESOURCE_LANG_DIR + "/" + fileName;
            try (InputStream inputStream = LanguageFileSynchronizer.class.getClassLoader().getResourceAsStream(resourcePath)) {
                if (inputStream == null) {
                    Areashint.LOGGER.warn("内置语言文件不存在: {}", resourcePath);
                    continue;
                }
                recordResult(syncLanguageContent(langDir.resolve(fileName), inputStream.readAllBytes()), summary);
            } catch (Exception e) {
                Areashint.LOGGER.error("同步备用语言文件失败: {} - {}", fileName, e.getMessage());
            }
        }
    }

    private static SyncResult syncLanguageContent(Path targetFile, byte[] bundledContent) throws IOException {
        if (Files.exists(targetFile) && Files.isDirectory(targetFile)) {
            throw new IOException("目标路径是文件夹，无法写入语言文件");
        }
        if (Files.notExists(targetFile)) {
            Files.write(targetFile, bundledContent);
            return SyncResult.COPIED;
        }

        byte[] localContent = Files.readAllBytes(targetFile);
        if (Arrays.equals(localContent, bundledContent)) {
            return SyncResult.UNCHANGED;
        }

        Files.write(targetFile, bundledContent);
        return SyncResult.UPDATED;
    }

    private static void recordResult(SyncResult result, SyncSummary summary) {
        switch (result) {
            case COPIED -> summary.copied++;
            case UPDATED -> summary.updated++;
            case UNCHANGED -> summary.unchanged++;
        }
    }

    private enum SyncResult {
        COPIED,
        UPDATED,
        UNCHANGED
    }

    private static final class SyncSummary {
        private int copied;
        private int updated;
        private int unchanged;
    }
}
