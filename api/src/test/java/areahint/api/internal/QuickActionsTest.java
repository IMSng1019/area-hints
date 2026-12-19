package areahint.api.internal;

import areahint.api.v1.*;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

class QuickActionsTest {
    @Test void advancedFeaturesCanBeProbedByNameWithoutResolvingUnknownConstants() {
        assertTrue(AreasHintApi.supports("ADVANCED_QUICK_ACTIONS"));
        assertTrue(AreasHintApi.supports("QUICK_ACTIONS"));
        assertFalse(AreasHintApi.supports("FUTURE_ACTION"));
        assertFalse(AreasHintApi.supports((String) null));
        assertEquals(ErrorCode.INVALID_QUICK_ACTION, assertThrows(ApiArgumentException.class,
                () -> AreasHintApi.client().registerQuickAction("fake", "open", sample("Map", "", 0))).error());
        assertThrows(ApiArgumentException.class, () -> QuickActions.register("map", "open", null));
    }

    private QuickAction sample(String name, String group, int rank) {
        return new QuickAction() {
            public String label() { return name; }
            public String group() { return group; }
            public int priority() { return rank; }
            public void execute(QuickActionContext context) { fail("只读取界面时不应执行"); }
        };
    }

    @Test void sortsGroupsByHighestPriorityAndPreservesTiesAndLegacyOrder() {
        try (Subscription a = QuickActions.register("a", "one", () -> "A", () -> {});
             Subscription b = QuickActions.register("b", "two", sample("B", "Map", -1));
             Subscription c = QuickActions.register("c", "three", sample("C", "", 4));
             Subscription d = QuickActions.register("d", "four", sample("D", "Map", 5));
             Subscription e = QuickActions.register("e", "five", () -> "E", () -> {})) {
            assertEquals(Arrays.asList("Map · D", "Map · B", "C", "A", "E"),
                    QuickActions.entries().stream().map(but -> but.label).collect(Collectors.toList()));
        }
    }

    @Test void rechecksVisibilityAndEnabledBeforeClosingAndSupportsInPlaceActions() {
        AtomicBoolean visible = new AtomicBoolean(true), enabled = new AtomicBoolean(true);
        AtomicBoolean close = new AtomicBoolean(true);
        List<String> calls = new ArrayList<>();
        QuickAction action = new QuickAction() {
            public String label() { return "Play"; }
            public boolean visible() { return visible.get(); }
            public boolean enabled() { return enabled.get(); }
            public boolean closeOnClick() { return close.get(); }
            public String tooltip() { return enabled.get() ? "Start" : "Wait"; }
            public void execute(QuickActionContext context) {
                assertFalse(context.playerId().isPresent());
                assertEquals(QueryStatus.NO_SESSION, context.location().status());
                calls.add("play");
            }
        };
        Runnable closePanel = () -> calls.add("close");
        try (Subscription hook = QuickActions.register("music", "play", action)) {
            QuickActions.Entry initial = QuickActions.entries().get(0);
            assertTrue(initial.enabled);
            assertEquals("Start", initial.tooltip);
            enabled.set(false);
            initial.activate(closePanel);
            QuickActions.Entry disabled = QuickActions.entries().get(0);
            assertFalse(disabled.enabled);
            assertEquals("Wait", disabled.tooltip);
            enabled.set(true);
            disabled.activate(closePanel);
            visible.set(false);
            initial.activate(closePanel);
            assertTrue(QuickActions.entries().isEmpty());
            assertTrue(calls.isEmpty());
            visible.set(true);
            initial.activate(closePanel);
            close.set(false);
            initial.activate(closePanel);
            hook.close();
            initial.activate(closePanel);
            assertEquals(Arrays.asList("close", "play", "play"), calls);
        }
    }

    @Test void clientDiagnosticsIncludeHiddenDisabledAndBrokenActionsWithoutExecutingThem() {
        try (Subscription a = QuickActions.register("a", "open", () -> "", () -> fail());
             Subscription b = QuickActions.register("b", "open", () -> "B", () -> fail());
             Subscription c = QuickActions.register("c", "open", () -> { throw new LinkageError(); }, () -> fail());
             Subscription d = QuickActions.register("d", "open", new QuickAction() {
                 public String label() { return "D"; }
                 public boolean enabled() { return false; }
                 public void execute(QuickActionContext context) { fail(); }
             })) {
            Map<String, QuickActionStatus> statuses = AreasHintApi.client().quickActions();
            assertEquals(QuickActionStatus.HIDDEN, statuses.get("a:open"));
            assertEquals(QuickActionStatus.ENABLED, statuses.get("b:open"));
            assertEquals(QuickActionStatus.ERROR, statuses.get("c:open"));
            assertEquals(QuickActionStatus.DISABLED, statuses.get("d:open"));
            assertThrows(UnsupportedOperationException.class, statuses::clear);
            assertTrue(QuickActions.report().contains("d:open=DISABLED"));
            assertEquals(2, QuickActions.entries().size());
        }
    }

    @Test void recursiveClientDiagnosticsAreIsolatedToTheMisbehavingAction() {
        AtomicBoolean nested = new AtomicBoolean();
        try (Subscription bad = QuickActions.register("a", "recursive", () -> {
            // 限制测试自身的递归深度，缺少保护时也能给出明确断言。
            if (nested.compareAndSet(false, true)) AreasHintApi.client().quickActions();
            return "Recursive";
        }, () -> fail());
             Subscription good = QuickActions.register("b", "ok", () -> "OK", () -> fail())) {
            Map<String, QuickActionStatus> states = AreasHintApi.client().quickActions();
            assertEquals(QuickActionStatus.ERROR, states.get("a:recursive"));
            assertEquals(QuickActionStatus.ENABLED, states.get("b:ok"));
            assertEquals(QuickActionStatus.ENABLED, AreasHintApi.client().quickActions().get("a:recursive"));
        }
    }

    @Test void cancellationInsideEnabledDoesNotInvokeFurtherHooks() {
        AtomicReference<Subscription> handle = new AtomicReference<>();
        AtomicBoolean cancel = new AtomicBoolean();
        try (Subscription sub = QuickActions.register("map", "open", new QuickAction() {
            public String label() { return "Open"; }
            public boolean enabled() {
                if (cancel.get()) handle.get().close();
                return true;
            }
            public boolean closeOnClick() { return fail("撤销后不应再询问关闭策略"); }
            public void execute(QuickActionContext context) { fail(); }
        })) {
            handle.set(sub);
            QuickActions.Entry entry = QuickActions.entries().get(0);
            cancel.set(true);
            entry.activate(() -> fail("撤销后不应关闭面板"));
        }
    }

    @Test void panelRefreshesChangedButtonsAndSameNamedReplacementsOnly() {
        AtomicReference<String> label = new AtomicReference<>("A");
        QuickActions.Panel panel = new QuickActions.Panel();
        try (Subscription first = QuickActions.register("a", "open", label::get, () -> fail())) {
            assertEquals("A", panel.rebuild().get(0).label);
            for (int i = 0; i < 10; i++) assertFalse(panel.tick());
            label.set("B");
            assertTrue(changed(panel));
            assertEquals("B", panel.rebuild().get(0).label);
            first.close();
            try (Subscription next = QuickActions.register("a", "open", label::get, () -> {})) {
                assertTrue(changed(panel));
                panel.rebuild().get(0).run();
            }
            assertTrue(changed(panel));
            assertTrue(panel.rebuild().isEmpty());
        }
    }

    private boolean changed(QuickActions.Panel panel) {
        for (int i = 0; i < 5; i++) if (panel.tick()) return true;
        return false;
    }

    @Test void hidesEntriesRevokedDuringLabelEvaluationInEitherOrder() {
        List<String> visible = new ArrayList<>();
        Subscription[] hooks = new Subscription[3];
        try {
            hooks[0] = QuickActions.register("map", "before", () -> "Before", () -> {});
            hooks[1] = QuickActions.register("map", "current", () -> {
                hooks[0].close();
                hooks[2].close();
                return "Current";
            }, () -> {});
            hooks[2] = QuickActions.register("map", "after", () -> fail("撤销后不应再取标题"), () -> {});
            for (QuickActions.Entry entry : QuickActions.entries()) visible.add(entry.label);
            assertEquals(Arrays.asList("Current"), visible);
        } finally {
            for (Subscription hook : hooks) if (hook != null) hook.close();
        }
    }

    @Test void previouslyVisibleLegacyActionChecksItsLabelOnClick() {
        AtomicReference<String> title = new AtomicReference<>("Map");
        try (Subscription hook = QuickActions.register("map", "open", title::get, () -> fail("入口已经隐藏"))) {
            QuickActions.Entry button = QuickActions.entries().get(0);
            title.set("  ");
            button.run();
        }
    }

    @Test void diagnosticsListRegistrationsWithoutCallingClientCode() {
        try (Subscription hook = QuickActions.register("music", "open", () -> fail("诊断不应读取标题"), () -> {})) {
            assertTrue(AreasHintApi.diagnostics().contains("quickActions=1 [music:open]"));
        }
    }

    @Test void rejectsInvalidOwnersKeysAndDuplicateRegistrations() {
        assertTrue(AreasHintApi.supports(ApiFeature.QUICK_ACTIONS));
        assertEquals(ErrorCode.INVALID_QUICK_ACTION, assertThrows(ApiArgumentException.class,
                () -> AreasHintApi.client().registerQuickAction("fake", "edit", () -> "Edit", () -> {})).error());
        assertThrows(ApiArgumentException.class, () -> QuickActions.register("a", "a:b", () -> "x", () -> {}));
        try (Subscription first = QuickActions.register("a", "edit", () -> "Edit", () -> {})) {
            assertEquals(ErrorCode.QUICK_ACTION_ALREADY_REGISTERED, assertThrows(ApiStateException.class,
                    () -> QuickActions.register("a", "edit", () -> "Again", () -> {})).error());
        }
    }

    @Test void snapshotsRespectOrderVisibilityAndUnsubscriptionAcrossWorlds() {
        List<String> calls = new ArrayList<>();
        AtomicReference<String> label = new AtomicReference<>("");
        try (Subscription one = QuickActions.register("one", "open", label::get, () -> calls.add("one"));
             Subscription two = QuickActions.register("two", "open", () -> "Two", () -> calls.add("two"))) {
            assertEquals(1, QuickActions.entries().size());
            label.set("One");
            ApiRuntime.CLIENT.stop();
            List<QuickActions.Entry> buttons = QuickActions.entries();
            assertEquals(Arrays.asList("One", "Two"), buttons.stream().map(b -> b.label).collect(Collectors.toList()));
            assertTrue(calls.isEmpty());
            buttons.get(1).run();
            one.close();
            try (Subscription replacement = QuickActions.register("one", "open", label::get, () -> calls.add("new"))) {
                one.close();
                buttons.get(0).run();
                QuickActions.entries().get(1).run();
                assertEquals(Arrays.asList("two", "new"), calls);
            }
        }
        assertTrue(QuickActions.entries().isEmpty());
    }

    @Test void brokenExtensionsDoNotBlockThePanel() {
        try (Subscription missing = QuickActions.register("a", "a", () -> { throw new NoClassDefFoundError(); }, () -> {});
             Subscription broken = QuickActions.register("a", "b", () -> "B", () -> { throw new IllegalStateException(); });
             Subscription working = QuickActions.register("a", "c", () -> "C", () -> {})) {
            List<QuickActions.Entry> buttons = QuickActions.entries();
            assertEquals(2, buttons.size());
            assertDoesNotThrow(() -> buttons.get(0).run());
            assertEquals("C", buttons.get(1).label);
        }
    }
}
