package areahint.neoforge.client;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.option.KeyBinding;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;

public final class KeyBindingHelper {
    private static final List<KeyBinding> pending = new ArrayList<>();

    public static KeyBinding registerKeyBinding(KeyBinding key) {
        pending.add(key);
        return key;
    }

    static void registerAll(RegisterKeyMappingsEvent event) {
        pending.forEach(event::register);
        pending.clear();
    }
}
