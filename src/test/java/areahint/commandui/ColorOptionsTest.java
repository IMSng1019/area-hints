package areahint.commandui;

import areahint.render.FlashColorHelper;
import areahint.util.ColorUtil;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ColorOptionsTest {
    @Test
    void previewsAndClicksUseTheSamePreset() {
        List<String> selected = new ArrayList<>();
        var options = CommandUiData.colorOptions(selected::add, () -> selected.add("custom"));
        assertEquals(ColorUtil.PRESETS.size() + 1, options.size());
        for (int i = 0; i < ColorUtil.PRESETS.size(); i++) {
            var option = options.get(i);
            var preset = ColorUtil.PRESETS.get(i);
            assertEquals("commandui.easyadd.color." + preset.key(), option.labelKey());
            if (ColorUtil.isFlashColor(preset.value())) {
                assertEquals(preset.value(), option.flashMode());
                assertNotEquals(option.previewColor(0, 0), option.previewColor(700, 0));
                assertEquals(FlashColorHelper.isPerCharMode(preset.value()),
                        option.previewColor(0, 0) != option.previewColor(0, 1));
            } else {
                assertEquals(preset.rgb(), option.previewColor(0, 0));
                assertEquals(preset.rgb(), option.previewColor(700, 1));
            }
            option.action().run();
            assertEquals(preset.value(), selected.get(i));
        }
        var custom = options.get(options.size() - 1);
        assertEquals(-1, custom.previewColor(0, 0));
        custom.action().run();
        assertEquals("custom", selected.get(selected.size() - 1));
    }
}
