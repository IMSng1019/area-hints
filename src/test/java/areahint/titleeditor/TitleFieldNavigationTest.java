package areahint.titleeditor;

import org.junit.jupiter.api.Test;
import java.nio.file.Path;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

/** 在不同抽屉之间切换时，Tab 只访问同组正在显示的输入框。 */
class TitleFieldNavigationTest extends TitleControls {
    private void type(String text) { text.codePoints().forEach(cp -> assertTrue(panel.type(cp))); }
    private void key(int code) { assertTrue(panel.key(code, ++now)); }
    private void tab(boolean back) { assertTrue(panel.key(258, ++now, false, back)); }
    private void undo() { assertTrue(panel.key(90, ++now, true, false)); }
    private void focused(String id) { assertTrue(panel.workspace.studio.focused(id), id); }

    @Test void quickFieldsWrapAndKeepInvalidInputUntilCorrected() {
        click("enter");
        type("14");
        tab(false);
        type("81");
        tab(false);
        type("99999");
        tab(false);
        assertEquals(4, get(panel, "editing"));
        assertTrue(panel.key(65, ++now, true, false));
        type("8");
        tab(false);
        assertEquals(0, get(panel, "editing"));
        tab(true);
        assertEquals(4, get(panel, "editing"));
        key(256);
        assertEquals(700, panel.draft().timing().enterMs());
        assertEquals(4050, panel.draft().timing().holdMs());
        assertEquals(400, panel.draft().timing().exitMs());
        undo();
        assertEquals(300, panel.draft().timing().exitMs());
        assertEquals(4050, panel.draft().timing().holdMs());
    }

    @Test void transformFieldsWrapLocallyAndKeepNumericSteppingAndPerFieldUndo(@TempDir Path dir) {
        width = 720;
        height = 450;
        panel.projects(dir, () -> {});
        click("tab_create", "prop_x");
        type("36");
        tab(false);
        focused("prop_y");
        type("-14");
        tab(false);
        focused("prop_scale");
        key(265);
        assertTrue(panel.workspace.layer().scale > 1);
        key(256);
        assertEquals(1, panel.workspace.layer().scale);
        assertEquals(-14, panel.workspace.layer().y);
        click("prop_x");
        tab(true);
        focused("prop_opacity");
        tab(false);
        focused("prop_x");
        key(257);
        undo();
        assertEquals(36, panel.workspace.layer().x);
        assertEquals(0, panel.workspace.layer().y);
        undo();
        assertEquals(0, panel.workspace.layer().x);
        assertFalse(panel.canUndo());
    }

    @Test void invalidNumberBlocksTabAndEscapeDiscardsOnlyThisField() {
        click("tab_create", "prop_y");
        type("-");
        tab(true);
        focused("prop_y");
        assertTrue(panel.workspace.studio.invalid());
        type("5");
        tab(true);
        focused("prop_x");
        type("3");
        key(256);
        assertEquals(0, panel.workspace.layer().x);
        assertEquals(-5, panel.workspace.layer().y);
        assertFalse(panel.workspace.studio.editing());
    }

    @Test void timingFieldsPreserveEarlierValuesEvenWithinOneRenderFrame() {
        click("tab_create", "style_enter");
        type("12");
        tab(false);
        focused("style_hold");
        type("84");
        tab(false);
        focused("style_exit");
        type("11");
        tab(false);
        focused("style_start");
        type("5");
        key(257);
        assertEquals(250, panel.draft().style().startMs);
        assertEquals(600, panel.draft().timing().enterMs());
        assertEquals(4200, panel.draft().timing().holdMs());
        assertEquals(550, panel.draft().timing().exitMs());
    }

    @Test void tabbingKeyValuesNeverEntersAnUnrelatedTimeOrSearchField() {
        click("tab_create", "key_x", "key_time");
        type("18");
        tab(false);
        focused("key_value");
        type("12");
        point("key_value");
        tab(false);
        focused("key_time");
        key(257);
        var k = panel.workspace.tracks.keys.current();
        assertEquals(900, k.ms);
        assertEquals(12, k.value);
    }

    @Test void consecutiveClipPhaseInputsCannotUndoOneAnotherBeforeRedraw() {
        width = 720;
        height = 450;
        click("tab_create", "show_clip", "clip_enter");
        type("8");
        tab(false);
        focused("clip_hold");
        type("40");
        tab(false);
        focused("clip_exit");
        type("3");
        key(257);
        var timing = panel.workspace.clip().timing(panel.draft().style());
        assertEquals(400, timing.enterMs());
        assertEquals(2000, timing.holdMs());
        assertEquals(150, timing.exitMs());
    }

    @Test void returningWithShiftTabBeforeTheNextFrameUsesTheLastConfirmedNumber() {
        click("tab_create", "prop_x");
        type("35");
        tab(false);
        tab(true);
        key(265);
        assertEquals(36, panel.workspace.layer().x);
        key(256);
        assertEquals(35, panel.workspace.layer().x);
        undo();
        assertEquals(0, panel.workspace.layer().x);
    }

    @Test void consecutiveAudioTrimFieldsPreserveTheFirstCutOnConfirmAndOnCancel() {
        width = 780;
        height = 450;
        var track = new TitleAudio.Track();
        var cue = new TitleAudio.Clip("test:bell", 2700);
        track.clips.add(cue);
        var style = panel.draft().style();
        style.audio.add(track);
        click("tab_audio", "audio_trim_left");
        type("8");
        tab(false);
        focused("audio_trim_right");
        type("42");
        assertEquals(400, cue.time.start(style));
        assertEquals(2100, cue.time.end(style));
        key(256);
        assertEquals(400, cue.time.start(style));
        assertEquals(2700, cue.time.end(style));
        undo();
        assertEquals(0, panel.workspace.audio.clip().time.start(panel.draft().style()));
        assertFalse(panel.canUndo());
    }
}
