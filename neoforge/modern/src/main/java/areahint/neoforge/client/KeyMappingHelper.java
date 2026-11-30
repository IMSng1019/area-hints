package areahint.neoforge.client;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.KeyMapping;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;

public final class KeyMappingHelper {
    private static final List<KeyMapping> pending = new ArrayList<>();

    public static KeyMapping registerKeyMapping(KeyMapping key) {
        pending.add(key);
        return key;
    }

    public static void registerAll(RegisterKeyMappingsEvent event) {
        pending.forEach(event::register);
        pending.clear();
    }
}
