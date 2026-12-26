package areahint.titleeditor;

import areahint.titleeditor.TitleContext.Part;
import areahint.titleeditor.TitleProject.Layer;
import areahint.titleeditor.TitleProject.Motion;
import areahint.titleeditor.TitleProject.Source;
import areahint.titleeditor.TitleProject.Visit;
import com.google.gson.JsonObject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import static org.junit.jupiter.api.Assertions.*;

/** 从画布保存组件、建立二级链接、编辑共享源、分离副本，再验证导出与到达快照。 */
class TitleLinkedComponentTest extends TitleControls {
    private record Ink(String text, float x, float y, float scale, float alpha) {}
    private final List<Ink> output = new ArrayList<>();
    private final List<TitleLayout.Bounds> boxes = new ArrayList<>();

    private final TitleLayout.Painter painter = new TitleLayout.Painter() {
        public float width(String text) { return 8 * text.length(); }
        public List<String> wrap(String text, int w, float scale) { return List.of(text); }
        public void line(List<Part> parts, float x, float y, float scale, float alpha, long ms) {
            StringBuilder s = new StringBuilder();
            for (Part part : parts) s.append(part.text);
            output.add(new Ink(s.toString(),x,y,scale,alpha));
        }
        public void decoration(float x, float y, float width, float alpha) {}

    };

    @BeforeEach void setup() {
        width=810; height=480;
        click("tab_create", "show_component");
    }
    private TitleProject project() { return panel.draft().project(); }
    private TitleProject.Style style() { return panel.draft().style(); }
    private List<Layer> rows() { return style().layers; }
    private JsonObject json() { return project().toJson(); }
    private void key(int k, boolean ctrl) { assertTrue(panel.key(k, ++now, ctrl, false)); }
    private TitleContext area(String title, String sub) {
        return TitleContext.create("A","主世界",null,"simple",new TitleContext.Node(title,1,null,null,
                "#40C0FF",sub,"#FFAA00"), n -> null);
    }
    private List<Ink> draw(List<TitleSequence.Frame> frames) {
        output.clear(); boxes.clear();
        TitleLayout.draw(frames,width,height,1,1,9,painter,boxes::add);
        return List.copyOf(output);
    }
    private List<Ink> preview(long ms) { return draw(TitleSequence.preview(style(),area("城",null),ms)); }
    private List<String> words() { return preview(800).stream().map(Ink::text).toList(); }
    private void nest() {
        Layer title=rows().get(0);
        title.source=Source.TEXT;
        title.motion=Motion.STATIC;
        title.text="甲";
        title.floating=true;
        click("save_component","link_component","save_component","link_component");
    }

    @Test void incompatibleGroupsAndMotionTemplatesNeverPutInvisibleTextChannelsOnAnInstance() {
        nest();
        Layer title = rows().get(0);
        Layer instance = rows().get(3);
        panel.workspace.select(title, false);
        var animation = title.clips.get(0).animation;
        animation.put(TitleAnimation.Property.X, new TitleAnimation.Key(100, 16));
        animation.put(TitleAnimation.Property.COLOR, new TitleAnimation.Key(200, 0xAA7711));
        click("save_motion", "view_keys");
        key(65, true);
        key(67, true);
        panel.workspace.select(instance, false);
        enter("seek", "12");
        var before = json();
        key(86, true);
        assertEquals(before, json());
        assertEquals("motion_unsupported", panel.workspaceError());
        click("show_component", "use_motion");
        assertEquals(before, json());
        assertEquals("motion_unsupported", panel.workspaceError());
        animation.keys(TitleAnimation.Property.COLOR).clear();
        animation.put(TitleAnimation.Property.ROTATION, new TitleAnimation.Key(320, 90));
        panel.workspace.select(title, false);
        click("save_motion");
        panel.workspace.select(instance, false);
        click("use_motion");
        assertTrue(animation.sameAs(instance.clips.get(0).animation));
        assertNotSame(animation, instance.clips.get(0).animation);
    }

    @Test void copyingAnEntireClipCannotBypassTheInstancePropertyCheck() {
        nest();
        Layer title = rows().get(0);
        Layer target = rows().get(2);
        panel.workspace.select(title, false);
        title.clips.get(0).animation.put(TitleAnimation.Property.COLOR, new TitleAnimation.Key(20, 0xBB2211));
        key(86, false);
        key(67, true);
        panel.workspace.select(target, false);
        key(86, true);
        assertEquals(1, target.clips.size());
        assertEquals("motion_unsupported", panel.workspaceError());
    }

    @Test void sameSourceUpdatesEveryLevelButIndependentInsertAndRunningHudKeepThePriorDefinition() {
        nest();
        assertEquals(4,rows().size());
        assertEquals("COMPONENT",rows().get(2).source.name());
        assertEquals(15,json().get("version").getAsInt());
        assertEquals(List.of("甲","甲","甲"),words());
        click("component","insert_component");
        assertEquals(Source.TEXT,rows().get(4).source);
        var hud=new TitleSequence();
        hud.trigger(project(),area("城",null), Visit.FIRST,100);
        enter("seek","25");
        click("edit_component","show_content");
        enter("fixed","乙");
        assertEquals(List.of("乙"),words());
        click("component_done");
        assertEquals(1250,panel.workspace.transport.position());
        assertEquals(List.of("甲","乙","乙","甲"),words());
        assertEquals(List.of("甲","甲","甲","甲"),draw(hud.frames(900)).stream().map(Ink::text).toList());
        key(90,true);
        assertEquals(List.of("甲","甲","甲","甲"),words());
        key(89,true);
        assertEquals(List.of("甲","乙","乙","甲"),words());
        assertTrue(project().sameAs(TitleProject.read(json())));
    }

    @Test void nestedSourceCanBeEditedFromInstanceOrDiscardedAsOneUnit() {
        nest();
        var original=json();
        click("show_content","component_open","show_content","component_open","show_content");
        enter("fixed","丙");
        click("component_done");
        assertEquals(List.of("丙"),words());
        click("component_cancel","component_discard");
        assertEquals(original,json());
        assertEquals(List.of("甲","甲","甲"),words());
        click("component_open","show_content","component_open","show_content");
        enter("fixed","丙");
        key(83,true);
        key(83,true);
        assertEquals(List.of("甲","丙","丙"),words());
        key(90,true);
        assertEquals(original,json());
    }

    @Test void forkCopiesTheReachableDefinitionsOnceAndRetainsAnimationAndLinksOnCleanImport(@TempDir Path dir) throws Exception {
        nest();
        var outer=panel.workspace.layer();
        outer.x=36;
        outer.clips.get(0).animation.put(TitleAnimation.Property.X,new TitleAnimation.Key(0,4));
        click("fork_component");
        assertEquals(4,project().components.size());
        assertEquals(4,rows().size());
        assertEquals(36,panel.workspace.layer().x);
        panel.workspace.select(rows().get(2),false);
        click("show_content","component_open","show_content");
        enter("fixed","源");
        click("component_done");
        assertEquals(List.of("甲","源","甲"),words());
        var file=dir.resolve("共享.areahints");
        TitleArchive.write(file,new TitleDocument("嵌套",panel.draft()),new TitleMedia(dir,null),Set.of());
        var doc=TitleArchive.read(file,new TitleMedia(dir.resolve("clean"),null));
        assertEquals(json(),doc.project.toJson());
        var arrived=new TitleSequence();
        arrived.trigger(doc.project,area("村",null),Visit.FIRST,0);
        assertEquals(preview(800),draw(arrived.frames(800)));
        assertEquals(40,output.get(2).x-output.get(0).x,.01f);
    }

    @Test void wrapperTransformsUseALocalClockAndTheCanvasReturnsTheInstanceAsItsHitTarget() {
        nest();
        Layer outer=rows().get(3);
        outer.x=50; outer.y=18; outer.opacity=.6f; outer.scale=2;
        var time=outer.clips.get(0);
        time.move(style(),500);
        time.stretch(style(),500,2400);
        click("component","edit_component");
        var inner=rows().get(0);
        inner.clips.get(0).animation.put(TitleAnimation.Property.X,new TitleAnimation.Key(0,0));
        inner.clips.get(0).animation.put(TitleAnimation.Property.X,new TitleAnimation.Key(1000,100));
        click("component_done");
        outer=rows().get(3);
        assertEquals(2,preview(400).size());
        var visible=preview(750);
        assertEquals(3,visible.size());
        assertEquals(visible.get(0).x + 150,visible.get(2).x,.1f);
        assertEquals(visible.get(0).y + 18,visible.get(2).y,.1f);
        assertEquals(2,visible.get(2).scale,.01f);
        assertEquals(.6f,visible.get(2).alpha,.01f);
        assertSame(outer,boxes.get(2).layer);
        assertTrue(boxes.get(2).contains(visible.get(2).x,visible.get(2).y+5));
        assertEquals(2,preview(2400).size());
        assertEquals(visible,preview(750));
    }

    @Test void oppositeRotationsCancelForTheHitRegionEvenAcrossIndependentInstanceStretches() {
        Layer leaf = new Layer(Source.TEXT), inner = new Layer(Source.COMPONENT), outer = new Layer(Source.COMPONENT);
        float v = (float) Math.sqrt(.5);
        var raw = new TitleLayout.Bounds(leaf, 90, 37, 110, 43);
        var rotated = raw.instance(inner, 100, 40, v, v, 0);
        assertFalse(rotated.contains(rotated.left + 1, rotated.bottom - 1));
        var restored = rotated.instance(outer, 100, 40, v, -v, 12);
        assertEquals(90, restored.left, .0001);
        assertEquals(43, restored.bottom, .0001);
        assertTrue(restored.contains(109, 42));
        assertFalse(restored.contains(100, 44));
        assertSame(outer, restored.layer);
        assertEquals(12, restored.flowY);
        outer.stretch = 2;
        var skewed = rotated.instance(outer, 100, 40, 1, 0, 0);
        assertTrue(skewed.contains(100 + 9 * v, 40 + 18 * v));
        assertFalse(skewed.contains(100 + 9 * v, 40 - 18 * v));
        assertFalse(skewed.contains(skewed.left + 1, skewed.bottom - 1));
    }

    @Test void editingAnInstanceUsesItsTrimmedLocalTimeAndRestoresTheOuterViewExactly() {
        nest();
        var instance=panel.workspace.clip();
        instance.timing(new TitleTiming(250,1400,350));
        instance.move(style(),500);
        instance.stretch(style(),500,1500);
        instance.trim(style(),700,1500);
        enter("seek","18");
        assertEquals(800,instance.source(style(),900));
        click("show_content","component_open");
        assertEquals(800,panel.workspace.transport.position());
        assertEquals(2000,panel.draft().timing().totalMs());
        click("show_content","component_open");
        assertEquals(800,panel.workspace.transport.position());
        assertEquals(2000,panel.draft().timing().totalMs());
        enter("seek","8");
        click("component_cancel");
        assertEquals(800,panel.workspace.transport.position());
        assertEquals(2000,panel.draft().timing().totalMs());
        click("component_cancel");
        assertEquals(900,panel.workspace.transport.position());
        assertEquals(3800,panel.draft().timing().totalMs());
    }

    @Test void changingSourceToAnotherDefinitionIsExplicitAndRemovingEarlierOneKeepsIdentity() {
        Layer a=rows().get(0);
        a.source=Source.TEXT; a.text="甲";
        click("save_component");
        a.text="乙";
        click("save_component","link_component");
        assertEquals(List.of("乙","乙"),words());
        click("show_content","component_replace");
        assertEquals(List.of("乙","甲"),words());
        click("component_replace");
        assertEquals(List.of("乙","乙"),words());
        click("component_library","component","remove_component");
        assertEquals(1,project().components.size());
        assertEquals(1,panel.workspace.layer().n);
        assertEquals(List.of("乙","乙"),words());
    }

    @Test void compactSourceCanEditVisualsButCannotReplaceTheActiveProject(@TempDir Path dir) {
        panel.projects(dir, () -> {});
        width=320; height=180;
        click("properties","prop_page","jump_component","save_component","link_component","edit_component");
        assertTrue(panel.editingComponent());
        click("tab_paint","art_new","paint_canvas","art_insert");
        assertEquals(2,rows().size());
        key(83,true);
        assertFalse(panel.editingComponent());
        assertEquals(2,project().components.get(0).size());
        assertEquals(1,project().styles.size());
        assertTrue(new TitleLibrary(dir,new TitleMedia(dir,null)).entries.isEmpty());
        assertNotNull(TitleProject.read(json()));
        key(90,true);
        assertEquals(1,project().components.get(0).size());
    }

    @Test void releasingAComponentWithNoVisibleChildrenDoesNotYieldPhantomHitBoxes() {
        nest();
        project().components.get(0).get(0).hidden=true;
        TitleComponents.wire(project());
        assertEquals(List.of("甲"),words());
        assertEquals(1,boxes.size());
        click("show_content","component_open","remove","component_done");
        assertTrue(panel.editingComponent());
        assertNotNull(panel.workspaceError());
        click("component_cancel","component_discard");
        assertEquals(4,rows().size());
    }

    @Test void absenceInsideAComponentAlsoGatesItsExternalDecorationAndLinkedAudio() {
        panel.workspace.select(rows().get(1),false);
        click("save_component","link_component");
        Layer ref=panel.workspace.layer();
        Layer child=new Layer(Source.TEXT);
        child.text="花";
        child.format.anchor=TitleFormat.Anchor.LAYER;
        child.format.relative=ref;
        rows().add(child);
        var track=new TitleAudio.Track();
        var bell=new TitleAudio.Clip("test:bell",100);
        track.clips.add(bell);
        style().audio.add(track);
        bell.time.follow(style(),ref);
        assertEquals(List.of("城"),words());
        assertFalse(bell.time.available(style()));
        var other=draw(TitleSequence.preview(style(),area("港","渡"),800));
        assertEquals(List.of("港","渡","渡","花"),other.stream().map(Ink::text).toList());
        assertTrue(bell.time.available(style()));
        assertEquals(List.of("城"),words());
    }

    @Test void indirectCyclesDanglingIdsAndOversizeExpansionAreRejectedBeforePreviewOrSaving() {
        nest();
        var original=json();
        click("component","update_component");
        assertEquals(original,json(),"不能用指向 B 的实例覆盖 A，B 内部已经引用 A");
        click("remove_component");
        assertEquals(original,json(),"仍被引用的组件不能直接移除");
        click("edit_component","show_component","component","link_component");
        assertEquals(1,rows().size(),"不能在子编辑器内创建循环");
        click("component_cancel");
        assertEquals(original,json());
        var cycle=json();
        var templates=cycle.getAsJsonArray("components");
        templates.get(0).getAsJsonArray().set(0,templates.get(1).getAsJsonArray().get(0).deepCopy());
        assertNull(TitleProject.read(cycle));
        var broken=json();
        broken.getAsJsonArray("styles").get(0).getAsJsonObject().getAsJsonArray("layers").get(2)
                .getAsJsonObject().addProperty("n",65);
        assertNull(TitleProject.read(broken));
        var huge=json();
        var list=huge.getAsJsonArray("components").get(1).getAsJsonArray();
        for (int i=1;i<100;i++) list.add(list.get(0).deepCopy());
        var layers=huge.getAsJsonArray("styles").get(0).getAsJsonObject().getAsJsonArray("layers");
        for (int i=0;i<8;i++) layers.add(layers.get(3).deepCopy());
        assertNull(TitleProject.read(huge));
        var badVersion=json();
        badVersion.addProperty("version",14);
        assertNull(TitleProject.read(badVersion));
    }
}
