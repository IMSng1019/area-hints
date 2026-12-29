package areahint.util;

import areahint.render.FlashColorHelper;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.*;

class ColorUtilTest {
    @Test
    void presetsMatchVanillaTextCodesAndNamedInputs() {
        // 按原版 §0～§f 校验，与界面中的按钮排列顺序无关。
        String[] keys = {"black", "dark_blue", "dark_green", "dark_aqua", "dark_red", "purple", "gold", "gray",
                "dark_gray", "blue", "green", "aqua", "red", "pink", "yellow", "white"};
        String[] names = {"黑色", "深蓝色", "深绿色", "深青色", "深红色", "紫色", "金色", "灰色",
                "深灰色", "蓝色", "绿色", "青色", "红色", "粉红色", "黄色", "白色"};
        String[] vanilla = {"#000000", "#0000AA", "#00AA00", "#00AAAA", "#AA0000", "#AA00AA", "#FFAA00", "#AAAAAA",
                "#555555", "#5555FF", "#55FF55", "#55FFFF", "#FF5555", "#FF55FF", "#FFFF55", "#FFFFFF"};
        assertEquals(20, ColorUtil.PRESETS.size());
        for (int i = 0; i < vanilla.length; i++) {
            String code = "§" + Integer.toHexString(i);
            ColorUtil.Preset preset = ColorUtil.PRESETS.stream()
                    .filter(p -> p.rgb() >= 0 && code.equals(p.code())).findFirst().orElseThrow();
            assertEquals(keys[i], preset.key());
            assertEquals(vanilla[i], preset.value());
            assertEquals(Integer.parseInt(vanilla[i].substring(1), 16), preset.rgb());
            assertEquals(vanilla[i], ColorUtil.normalizeColor(names[i]));
            assertEquals(code, ColorUtil.hexToMinecraftColor(vanilla[i].toLowerCase(Locale.ROOT)));
        }
    }

    @Test
    void customRgbIsNotRewrittenAsAPreset() {
        for (String hex : List.of("#808080", "#FF0000", "#FFFF00", "#00FF00", "#123ABC")) {
            assertEquals(hex, ColorUtil.normalizeColor(hex));
            assertEquals(hex, ColorUtil.normalizeColor(hex.substring(1).toLowerCase(Locale.ROOT)));
        }
        assertFalse(ColorUtil.isValidColor("#GGGGGG"));
        assertFalse(ColorUtil.isValidColor("FLASH_UNKNOWN"));
    }

    @Test
    void animatedPresetsKeepModeNamesAndSampleTheSameTimelineAsTitles() {
        List<String> modes = List.of("FLASH_BW_ALL", "FLASH_RAINBOW_ALL", "FLASH_BW_CHAR", "FLASH_RAINBOW_CHAR");
        assertEquals(modes, ColorUtil.PRESETS.stream().filter(p -> p.rgb() < 0).map(ColorUtil.Preset::value).toList());
        for (String mode : modes) {
            assertTrue(ColorUtil.isValidColor(mode));
            assertEquals(mode, ColorUtil.normalizeColor(" " + mode + " "));
            assertEquals("域名", ColorUtil.colorText("域名", mode));
            assertEquals("§f", ColorUtil.hexToMinecraftColor(mode));
            boolean rainbow = mode.contains("RAINBOW");
            long half = rainbow ? 3000 : 2000;
            int initial = FlashColorHelper.getFlashColor(mode, 0, 0);
            assertEquals(rainbow ? 0xFF5555 : 0, initial);
            assertEquals(rainbow ? 0xFF55FF : 0xFFFFFF, FlashColorHelper.getFlashColor(mode, half, 0));
            assertEquals(initial, FlashColorHelper.getFlashColor(mode, half * 2, 0));
            int later = FlashColorHelper.getFlashColor(mode, 200, 0);
            assertNotEquals(initial, later);
            assertEquals(mode.endsWith("_CHAR") ? later : initial, FlashColorHelper.getFlashColor(mode, 0, 1));
            assertEquals(FlashColorHelper.getFlashColor(mode, half * 2 - 700, 0),
                    FlashColorHelper.getFlashColor(mode, -700, 0));
        }
    }
}
