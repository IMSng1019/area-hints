package areahint.classic;

import com.google.gson.JsonParser;
import java.io.InputStreamReader;
import java.io.Reader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import java.util.TreeSet;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.IResource;
import net.minecraft.client.resources.IResourceManager;
import net.minecraft.util.ResourceLocation;

/** 老版没有声音事件注册表：枚举启用的资源包定义，最后交给真实 SoundHandler 验证。 */
final class LegacySoundIds {
    static Set<String> resourcePacks() {
        Set<String> ids = new TreeSet<>();
        IResourceManager manager=Minecraft.getMinecraft().getResourceManager();
        for (Object rawDomain : manager.getResourceDomains()) {
            String domain=rawDomain.toString();
            try {
                for (Object rawResource : manager.getAllResources(new ResourceLocation(domain,"sounds.json"))) {
                    IResource resource=(IResource)rawResource;
                    try (Reader reader = new InputStreamReader(resource.getInputStream(), StandardCharsets.UTF_8)) {
                        for (java.util.Map.Entry<String,com.google.gson.JsonElement> event : new JsonParser().parse(reader).getAsJsonObject().entrySet()) {
                            String id=domain+":"+event.getKey();
                            if (LegacyClientEvents.soundExists(id)) ids.add(id);
                        }
                    }
                }
            } catch (IOException | RuntimeException ignored) {
                // 没有声音定义的资源域也是有效的，例如纯翻译资源包。
            }
        }
        return ids;
    }
}
