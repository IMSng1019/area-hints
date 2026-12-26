package areahint.command;

import areahint.data.ConfigData;
import com.mojang.brigadier.StringReader;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** 使用实际指令树中的参数类型，确保主副字号都能把带冒号的倍率完整交给客户端。 */
class TitleSizeCommandTest {
    @Test void bothSizeCommandsKeepTheWholeInputAndRespectTheirOwnValidationRules() throws Exception {
        for (String value : new String[]{"small", "medium_large", "custom:1.25", "custom:0.1", "custom:8"}) {
            StringReader input = new StringReader(value);
            String size = ServerCommands.TITLE_SIZE_ARGUMENT.parse(input);
            assertEquals(value, size);
            assertEquals(0, input.getRemainingLength());
            assertTrue(ConfigData.isValidSize(size));
            assertTrue(ConfigData.isValidSubtitleSize(size));
            assertEquals(value, ConfigData.normalizeSize(size));
        }
        assertFalse(ConfigData.isValidSize("auto"));
        assertTrue(ConfigData.isValidSubtitleSize("auto"));
        for (String value : new String[]{"custom:0", "custom:8.1", "custom:NaN", "custom:1.25 extra"}) {
            String size = ServerCommands.TITLE_SIZE_ARGUMENT.parse(new StringReader(value));
            assertFalse(ConfigData.isValidSize(size));
            assertFalse(ConfigData.isValidSubtitleSize(size));
        }
    }
}
