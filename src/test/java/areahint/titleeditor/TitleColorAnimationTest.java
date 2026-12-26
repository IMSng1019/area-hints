package areahint.titleeditor;

import areahint.titleeditor.TitleAnimation.Key;
import areahint.titleeditor.TitleAnimation.Property;
import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** 颜色关键帧与裁切、时间绑定、动效库和工程格式使用同一条数据链。 */
class TitleColorAnimationTest extends TitleControls {
    private Property channel(String name) { return Property.valueOf(name); }

    @Test void usePickerForTimedColorsThenRemoveOverrideAndRecoverInheritance() {
        width = 720; height = 450;
        click("tab_create", "show_content", "key_color");
        var layer = panel.workspace.layer();
        var clip = panel.workspace.clip();
        var property = channel("COLOR");
        assertEquals(0xffffff, clip.animation.keys(property).get(0).value);
        click("swatch_key_value");
        enter("picker_hex", "#FF0000");
        click("picker_ok");
        enter("seek", "30");
        click("key_add");
        enter("key_value", "#0000ff");
        assertEquals(0x800080, clip.animation.value(property, 1000));
        assertNull(layer.color);
        click("key_prev", "key_curve");
        assertEquals(0xff0000, clip.animation.value(property, 1000));
        click("key_delete", "key_delete");
        assertTrue(clip.animation.keys(property).isEmpty());
        assertNull(layer.color);
        assertTrue(panel.draft().project().toJson().get("version").getAsInt() < 12);
        click("undo");
        assertEquals(12, panel.draft().project().toJson().get("version").getAsInt());
    }

    @Test void clickingAnAnimatedSwatchPreviewsThePlayheadAndCancelRemovesOnlyTheProvisionalKey() {
        width = 720; height = 450;
        click("tab_create", "show_content", "key_color");
        enter("key_value", "FF0000");
        enter("seek", "30");
        click("key_add");
        enter("key_value", "0000FF");
        enter("seek", "20");
        var property = channel("COLOR");
        var motion = panel.workspace.clip().animation;
        click("swatch_color");
        String[] copy = {""};
        panel.clipboard(() -> copy[0], value -> copy[0] = value);
        panel.key(67, ++now, true, false);
        assertEquals("#800080", copy[0]);
        enter("picker_hex", "456789");
        assertEquals(0x456789, motion.value(property, 1000));
        click("picker_cancel");
        assertEquals(2, motion.keys(property).size());
        assertNull(panel.workspace.layer().color);
        click("swatch_color");
        enter("picker_hex", "000000");
        click("picker_ok");
        assertEquals(3, motion.keys(property).size());
        assertEquals(0, motion.value(property, 1000));
        assertEquals(1000, panel.workspace.tracks.keys.current().ms);
        click("undo");
        assertEquals(2, panel.workspace.clip().animation.keys(property).size());
    }

    @Test void colorChannelsUseExactIntegersAndRejectMalformedVersionsAndInvalidColors() {
        var project = panel.draft().project();
        TitleAnimation animation = new TitleAnimation();
        project.animations.add(animation);
        Property color = channel("COLOR");
        Key left = new Key(0, 0x11e409);
        animation.put(color, left);
        animation.put(color, new Key(500, 0xff00ff));
        assertEquals(0x887284, animation.value(color, 250));
        left.curve = TitleAnimation.Curve.HOLD;
        assertEquals(0x11e409, animation.value(color, 499));
        assertThrows(IllegalArgumentException.class, () -> animation.put(color, new Key(20, 123.25f)));
        JsonObject json = project.toJson();
        assertEquals(12, json.get("version").getAsInt());
        assertTrue(project.sameAs(TitleProject.read(json)));
        json.addProperty("version", 11);
        assertNull(TitleProject.read(json));
        json.addProperty("version", 12);
        var point = json.getAsJsonArray("animations").get(0).getAsJsonObject().getAsJsonArray("COLOR").get(0).getAsJsonObject();
        assertEquals("#11E409", point.get("value").getAsString());
        point.addProperty("value", "#AAFF0000");
        assertNull(TitleProject.read(json));
        point.addProperty("value", "FLASH_RAINBOW");
        assertNull(TitleProject.read(json));
    }

    @Test void gradientAndOutlineSurviveChangesOfDurationSplitAndCleanImport(@TempDir Path dir) throws Exception {
        width = 720; height = 450;
        click("tab_create", "show_appearance", "key_gradient");
        enter("key_value", "000000");
        enter("seek", "70");
        click("key_add");
        enter("key_value", "FFFFFF");
        var layer = panel.workspace.layer();
        var clip = panel.workspace.clip();
        var style = panel.draft().style();
        var gradient = channel("GRADIENT");
        var ink = channel("INK");
        clip.animation.keys(gradient).get(1).bind(style.timing, TitleTimeline.Anchor.EXIT);
        click("key_ink");
        enter("key_value", "ABCDEF");
        enter("style_hold", "100");
        assertEquals(0x808080, clip.animation.value(gradient, 3000, style.timing));
        var right = TitleTimeline.split(style, layer, clip, 2000);
        assertNotNull(right);
        assertEquals(0x808080, right.animation.value(gradient, right.source(style, 3000), right.playTiming(style)));
        assertEquals(0xabcdef, right.animation.value(ink, 0));
        var doc = new TitleDocument("海潮", panel.draft());
        var saved = new TitleLibrary(dir, new TitleMedia(dir, null)).save(doc, null);
        var read = new TitleLibrary(dir, new TitleMedia(dir, null)).open(saved.id);
        assertTrue(doc.project.sameAs(read.doc.project));
        Path archive = dir.resolve("color.areahints");
        TitleArchive.write(archive, doc, new TitleMedia(dir, null), java.util.Set.of());
        TitleDocument imported = TitleArchive.read(archive, new TitleMedia(dir.resolve("clean"), null));
        assertTrue(doc.project.sameAs(imported.project));
        assertEquals(0xabcdef, imported.project.styles.get(0).layers.get(0).clips.get(1).animation.value(ink, 0));
    }
}
