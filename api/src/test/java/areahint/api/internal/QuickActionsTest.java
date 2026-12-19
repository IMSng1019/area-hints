package areahint.api.internal;

import areahint.api.v1.*;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

class QuickActionsTest {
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
