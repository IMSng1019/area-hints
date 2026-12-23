package areahint.titleeditor;

import areahint.data.ConfigData;
import areahint.file.FileManager;
import areahint.render.AreaTitleVisibility;
import areahint.titleeditor.TitleContext.Node;
import areahint.titleeditor.TitleProject.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.*;

import static areahint.titleeditor.TitleProject.Source.*;
import static areahint.titleeditor.TitleProject.Visit.*;
import static org.junit.jupiter.api.Assertions.*;

class TitleBindingTest {
    private static final String[] NAMES = {"望川郡", "白鹭渡", "旧码头", "北门", "院落", "前厅", "柜台"};
    private final Map<String, Node> index = new HashMap<>();

    TitleBindingTest() {
        for (int n = 1; n <= NAMES.length; n++) {
            String name = NAMES[n - 1];
            index.put(name, new Node(name, n, n == 1 ? null : NAMES[n - 2], n == 7 ? "服务处" : "　",
                    "#123456", n == 4 ? "往来皆是客" : "第" + n + "行", n == 4 ? "#654321" : "RAINBOW_CHAR"));
        }
        index.put("石桥", new Node("石桥", 4, "旧码头", null, null, " /n　\\n ", "#999999"));
        index.put("南门", new Node("南门", 4, "旧码头", null, null, null, null));
    }

    private TitleContext at(String name) {
        return TitleContext.create("overworld", "主世界", "#445566", "mixed", index.get(name), index::get);
    }

    private static Layer bind(Source source, int n) {
        Layer layer = new Layer(source);
        layer.n = n;
        return layer;
    }

    @Test void seventhLevelUsesOnlyItsOwnChainAndFallsBackToRealNames() {
        TitleContext c = at("柜台");
        assertEquals("服务处", c.value(new Layer(TITLE)));
        assertEquals("服务处", c.value(new Layer(CURRENT)));
        assertEquals("望川郡·白鹭渡·旧码头·北门·院落·前厅·服务处", c.value(new Layer(PATH)));
        assertEquals("望川郡", c.value(new Layer(TOP)));
        assertEquals("北门", c.value(bind(LEVEL, 4)));
        assertEquals("院落", c.value(bind(LEVEL, 5)));
        assertEquals("白鹭渡", c.value(bind(UP, 5)));
        assertEquals("主世界", c.value(new Layer(DIMENSION)));
        assertNull(c.value(bind(UP, 0)));
        assertNull(c.value(bind(UP, 7)));
        assertNull(c.value(bind(LEVEL, 8)));
        Layer real = bind(LEVEL, 7);
        real.real = true;
        assertEquals("柜台", c.value(real));
        real.source = PATH;
        assertEquals(String.join("·", NAMES), c.value(real));
        assertEquals("RAINBOW_CHAR", c.parts(new Layer(SUBTITLE)).get(0).color);
        assertEquals("望川郡·白鹭渡", at("白鹭渡").value(new Layer(TITLE)));
        assertEquals("主世界", at(null).value(new Layer(TITLE)));
        assertNull(at(null).value(new Layer(CURRENT)));
        assertNull(at(null).value(new Layer(SUBTITLE)));
        assertEquals("#445566", at(null).parts(new Layer(DIMENSION)).get(0).color);
    }

    @Test void missingWrongLevelCycleAndWrongBranchNeverSupplyParents() {
        for (Node broken : Arrays.asList(null,
                new Node("院落", 4, "旧码头", null, null, null, null),
                new Node("院落", 5, "前厅", null, null, null, null),
                new Node("南门", 5, "北门", null, null, null, null))) {
            index.put("院落", broken);
            TitleContext c = at("柜台");
            assertEquals("前厅", c.value(bind(UP, 1)));
            assertNull(c.value(bind(LEVEL, 4)));
            assertNull(c.value(new Layer(PATH)));
            assertNull(c.value(new Layer(TOP)));
            assertEquals("第7行", c.value(new Layer(SUBTITLE)));
        }
    }

    @Test void visitsWorkIndependentlyOfVisibilityLabelsPreviewAndReload() {
        TitleVisits visits = new TitleVisits();
        AreaTitleVisibility visibility = new AreaTitleVisibility();
        assertEquals(FIRST, visits.enter("A", "柜台", "id-1"));
        assertTrue(visibility.update("柜台", true, n -> "柜台".equals(n) ? "前厅" : null));
        TitleSequence.preview(new Style(), at("柜台"), 500);
        assertNull(visits.enter("A", "改名", "id-1"));
        assertEquals(FIRST, visits.enter("A", "前厅"));
        assertFalse(visibility.update("前厅", true, n -> "柜台".equals(n) ? "前厅" : null));
        assertNull(visits.enter("A", "前厅"));
        assertEquals(RETURN, visits.enter("A", "柜台", "id-1"));
        assertEquals(FIRST, visits.enter("B", "柜台", "id-1"));
        assertEquals(FIRST, visits.enter("B", null));
        assertNull(visits.enter("B", null));
        assertEquals(FIRST, visits.enter("A", null));
        assertEquals(RETURN, visits.enter("A", "前厅"));
        visits.leave();
        assertEquals(RETURN, visits.enter("A", "前厅"));
        visits.clear();
        assertEquals(FIRST, visits.enter("A", "前厅"));
        assertEquals(FIRST, visits.enter("A", "柜台", "id-1"));
    }

    @Test void seventhLevelUnionMembersRetainSeparateHistoriesAcrossDimensionsAndReconnect() {
        index.put("东柜台", new Node("东柜台", 7, "前厅", "服务处", "#FFCC00", null, null));
        TitleProject p = new TitleProject(TitleTiming.DEFAULT);
        Style first = new Style();
        first.layers.add(0, bind(UP, 5));
        first.layers.add(bind(LEVEL, 5));
        p.styles.add(first);
        Rule rule = new Rule();
        rule.level = 7;
        rule.visit = FIRST;
        rule.style = 1;
        p.rules.add(rule);
        TitleVisits visits = new TitleVisits();
        TitleSequence hud = new TitleSequence();
        // 两处都没有永久 ID，白鹭渡、院落两行只在每个维度的各自首次到访出现。
        class Session {
            long now;
            List<String> arrive(String dimension, String real) {
                now += 1000;
                TitleContext c = TitleContext.create(dimension, dimension, null, "simple", index.get(real), index::get);
                hud.trigger(p, c, visits.enter(dimension, real), now);
                return hud.frames(now + 500).get(0).rows.stream().map(row -> row.parts.get(0).text).toList();
            }
        }
        Session session = new Session();
        List<String> west = List.of("白鹭渡", "服务处", "第7行", "院落");
        assertEquals(west, session.arrive("主世界", "柜台"));
        assertEquals(List.of("白鹭渡", "服务处", "院落"), session.arrive("主世界", "东柜台"));
        assertEquals(west, session.arrive("下界", "柜台"));
        assertEquals(List.of("服务处", "第7行"), session.arrive("主世界", "柜台"));
        assertEquals(List.of("服务处"), session.arrive("主世界", "东柜台"));
        visits.clear();
        hud.clear();
        assertEquals(west, session.arrive("主世界", "柜台"));
    }

    @Test void optionalConditionsMatchInOrderWithDefaultFallback() {
        TitleProject p = new TitleProject(TitleTiming.DEFAULT);
        assertEquals(-1, p.match(at("北门"), FIRST));
        Rule condition = new Rule();
        condition.level = 7;
        condition.surface = Filter.YES;
        condition.subtitle = Filter.YES;
        p.rules.add(condition);
        for (Visit only : List.of(FIRST, RETURN)) {
            condition.visit = only;
            assertEquals(0, p.match(at("柜台"), only));
            Visit other = only == FIRST ? RETURN : FIRST;
            assertEquals(-1, p.match(at("柜台"), other));
            Rule fallback = new Rule();
            p.rules.add(fallback);
            assertEquals(1, p.match(at("柜台"), other));
            assertEquals(0, p.match(at("柜台"), only));
            Collections.swap(p.rules, 0, 1);
            assertEquals(0, p.match(at("柜台"), only));
            p.rules.remove(0);
        }
        condition.level = 4;
        condition.visit = ANY;
        condition.surface = Filter.NO;
        condition.subtitle = Filter.NO;
        assertEquals(-1, p.match(at("北门"), FIRST));
        assertEquals(0, p.match(at("石桥"), RETURN));
        condition.level = 0;
        assertEquals(0, p.match(at(null), RETURN));
        assertEquals(-1, p.match(at("石桥"), FIRST));
    }

    @Test void projectRoundTripKeepsRulesLocalOverridesAndLegacySwitch(@TempDir Path folder) {
        ConfigData config = new ConfigData();
        TitleDraft draft = new TitleDraft(config);
        TitleProject p = draft.project();
        p.mode = Mode.PARALLEL;
        p.columns = true;
        p.gap = 7;
        p.limit = 3;
        p.styles.add(new Style());
        draft.selectStyle(1);
        Layer level = bind(LEVEL, 5);
        level.scale = 1.4f;
        level.color = "#42FABB";
        level.decoration = true;
        level.x = -32;
        level.motion = Motion.RISE;
        draft.style().layers.add(level);
        draft.timing(new TitleTiming(450, 5000, 200));
        Rule rule = new Rule();
        rule.level = 7;
        rule.style = 1;
        rule.visit = FIRST;
        p.rules.add(rule);
        TitleDraft rollback = new TitleDraft(draft);
        assertEquals(p.toJson(), rollback.project().toJson());
        rollback.project().rules.get(0).level = 2;
        rollback.style().layers.clear();
        assertEquals(7, rule.level);
        assertEquals(3, draft.style().layers.size());
        draft.mergeInto(config);
        Path file = folder.resolve("config.json");
        assertTrue(FileManager.writeConfigData(file, config));
        ConfigData saved = FileManager.readConfigData(file);
        assertEquals(p.toJson(), saved.getTitleProject().toJson());
        assertTrue(saved.isCustomTitleStyle());
        saved.setTitleSize("large");
        saved.setSubtitleSize("custom:1.25");
        saved.setTitleStyle("simple");
        saved.useLegacyTitleStyle(true);
        assertFalse(saved.isCustomTitleStyle());
        assertEquals(2, saved.getTitleProject().effectiveStyle(1).layers.size());
        assertEquals(5000, saved.getTitleProject().effectiveStyle(1).timing.holdMs());
        saved.useLegacyTitleStyle(false);
        assertEquals(p.toJson(), saved.getTitleProject().toJson());
        assertEquals(1.4f, saved.getTitleProject().styles.get(1).layers.get(2).scale);
        draft.resetTiming();
        draft.mergeInto(config);
        assertEquals(2, config.getTitleProject().styles.size());
        assertEquals(5000, saved.getTitleProject().styles.get(1).timing.holdMs());
        var bad = p.toJson();
        bad.getAsJsonArray("rules").get(0).getAsJsonObject().addProperty("style", 2);
        assertNull(TitleProject.read(bad));
        bad.addProperty("version", 3);
        assertNull(TitleProject.read(bad));
    }
}
