package areahint.api.internal;

import areahint.api.v1.*;

import java.util.*;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;

/** 跨存档保留的客户端入口。锁只保护注册表，所有联动回调均在锁外执行。 */
public final class QuickActions {
    private static final Map<String, QuickActions> ACTIONS = new LinkedHashMap<>();
    private static final ThreadLocal<Boolean> INSPECTING = new ThreadLocal<>();
    private static final Logger LOG = Logger.getLogger("areas-hint");
    private final String id;
    private final QuickAction action;
    private boolean displayFailed;

    private QuickActions(String id, QuickAction action) {
        this.id = id;
        this.action = action;
    }

    static Subscription register(String owner, String key, Supplier<String> label, Runnable action) {
        if (label == null || action == null)
            throw new ApiArgumentException(ErrorCode.INVALID_QUICK_ACTION, "Missing label or action");
        return register(owner, key, new QuickAction() {
            public String label() { return label.get(); }
            public void execute(QuickActionContext context) { action.run(); }
        });
    }

    static Subscription register(String owner, String key, QuickAction action) {
        if (owner == null || owner.trim().isEmpty() || key == null || !key.matches("[a-zA-Z0-9_.-]{1,128}")
                || action == null)
            throw new ApiArgumentException(ErrorCode.INVALID_QUICK_ACTION, "Invalid quick action or mod container");
        String id = owner + ":" + key;
        QuickActions registration = new QuickActions(id, action);
        synchronized (ACTIONS) {
            if (ACTIONS.putIfAbsent(id, registration) != null)
                throw new ApiStateException(ErrorCode.QUICK_ACTION_ALREADY_REGISTERED, id);
        }
        // 只撤销本次注册，旧订阅不能删除同名的新操作。
        return () -> {
            synchronized (ACTIONS) { ACTIONS.remove(id, registration); }
        };
    }

    private boolean registered() {
        synchronized (ACTIONS) { return ACTIONS.get(id) == this; }
    }

    // 服务端诊断也会走这里，只读标识，不跨线程求值或输出本地标题。
    static String summary() {
        synchronized (ACTIONS) {
            StringBuilder ids = new StringBuilder();
            for (String id : ACTIONS.keySet()) {
                if (ids.length() + id.length() > 1024) {
                    ids.append(" …");
                    break;
                }
                if (ids.length() != 0) ids.append(", ");
                ids.append(id);
            }
            return "quickActions=" + ACTIONS.size() + " [" + ids + "]";
        }
    }

    /** 仅供本地客户端指令使用，逐项检查可见性和可用性。 */
    public static String report() {
        Map<String, QuickActionStatus> states = ApiRuntime.CLIENT.quickActions();
        return "quickActions=" + states.size() + " " + states;
    }

    static Map<String, QuickActionStatus> statuses() {
        Map<String, QuickActionStatus> result = new LinkedHashMap<>();
        for (Entry entry : inspect()) result.put(entry.registration.id, entry.status);
        return Collections.unmodifiableMap(result);
    }

    private String visibleLabel() {
        if (!registered() || !action.visible() || !registered()) return "";
        String text = action.label();
        return text == null || text.trim().isEmpty() ? "" : text;
    }

    private Entry inspectOne() {
        try {
            String label = visibleLabel();
            Entry entry;
            if (label.isEmpty() || !registered()) {
                entry = new Entry(this, QuickActionStatus.HIDDEN, "", "", "", 0);
            } else {
                boolean enabled = action.enabled();
                String group = registered() ? Objects.toString(action.group(), "").trim() : "";
                String tooltip = registered() ? Objects.toString(action.tooltip(), "") : "";
                entry = new Entry(this, enabled ? QuickActionStatus.ENABLED : QuickActionStatus.DISABLED,
                        label, group, tooltip, registered() ? action.priority() : 0);
            }
            displayFailed = false;
            return entry;
        } catch (RuntimeException | LinkageError failure) {
            // 面板会周期性刷新，同一次连续故障只记录一次，恢复后允许再次报告。
            if (!displayFailed) LOG.log(Level.WARNING, "读取快捷操作失败 " + id, failure);
            displayFailed = true;
            return new Entry(this, QuickActionStatus.ERROR, "", "", "", 0);
        }
    }

    private static List<Entry> inspect() {
        // 只隔离触发递归的联动，避免展示方法通过客户端诊断反复进入自身。
        if (INSPECTING.get() != null)
            throw new ApiStateException(ErrorCode.RECURSIVE_QUICK_ACTION_QUERY, "Recursive quick action query");
        List<QuickActions> snapshot;
        synchronized (ACTIONS) {
            if (ACTIONS.isEmpty()) return new ArrayList<>();
            snapshot = new ArrayList<>(ACTIONS.values());
        }
        List<Entry> result = new ArrayList<>();
        INSPECTING.set(true);
        try {
            for (QuickActions registration : snapshot) {
                if (registration.registered()) result.add(registration.inspectOne());
            }
        } finally {
            INSPECTING.remove();
        }
        // 回调可以撤销自己或本轮已经处理过的其他入口，不能留下失效按钮。
        result.removeIf(entry -> !entry.registration.registered());
        return result;
    }

    public static List<Entry> entries() {
        List<Entry> visible = inspect();
        visible.removeIf(entry -> entry.status == QuickActionStatus.HIDDEN || entry.status == QuickActionStatus.ERROR);
        if (visible.size() < 2) return visible;
        // 稳定排序后按首次出现的位置聚合非空组，独立按钮仍按各自的优先级排列。
        visible.sort(Comparator.comparingInt((Entry entry) -> entry.priority).reversed());
        Map<Object, List<Entry>> groups = new LinkedHashMap<>();
        for (Entry entry : visible) {
            Object key = entry.group.isEmpty() ? entry.registration : entry.group;
            groups.computeIfAbsent(key, ignored -> new ArrayList<>()).add(entry);
        }
        List<Entry> result = new ArrayList<>();
        for (List<Entry> group : groups.values()) result.addAll(group);
        return result;
    }

    /** 每个面板独立跟踪可见按钮。复用检测到变化的快照，避免重建时重复求值。 */
    public static final class Panel {
        private List<Entry> displayed = Collections.emptyList();
        private List<Entry> pending;
        private int ticks;

        public List<Entry> rebuild() {
            displayed = pending == null ? entries() : pending;
            pending = null;
            ticks = 0;
            return displayed;
        }

        public boolean tick() {
            if (++ticks < 5) return false;
            ticks = 0;
            List<Entry> next = entries();
            if (displayed.size() == next.size()) {
                int i = 0;
                while (i < next.size() && displayed.get(i).sameButton(next.get(i))) i++;
                if (i == next.size()) return false;
            }
            pending = next;
            return true;
        }
    }

    public static final class Entry implements Runnable {
        public final String label;
        public final String tooltip;
        public final boolean enabled;
        private final String group;
        private final int priority;
        private final QuickActionStatus status;
        private final QuickActions registration;

        private Entry(QuickActions registration, QuickActionStatus status, String text,
                      String group, String tooltip, int priority) {
            this.registration = registration;
            this.status = status;
            this.label = group.isEmpty() ? text : group + " · " + text;
            this.tooltip = tooltip;
            this.enabled = status == QuickActionStatus.ENABLED;
            this.group = group;
            this.priority = priority;
        }

        private boolean sameButton(Entry other) {
            return registration == other.registration && enabled == other.enabled
                    && label.equals(other.label) && tooltip.equals(other.tooltip);
        }

        @Override public void run() { activate(() -> {}); }

        /** 点击前重新验证，失效按钮不能关闭界面，更不能执行同名替换后的新操作。 */
        public void activate(Runnable closePanel) {
            if (!enabled || !registration.registered()) return;
            QuickAction action = registration.action;
            try {
                if (registration.visibleLabel().isEmpty() || !registration.registered()) return;
                if (!action.enabled() || !registration.registered()) return;
                boolean close = action.closeOnClick();
                if (!registration.registered()) return;
                QuickActionContext context = ApiRuntime.CLIENT.quickActionContext();
                if (close) closePanel.run();
                if (registration.registered()) action.execute(context);
            } catch (RuntimeException | LinkageError failure) {
                LOG.log(Level.WARNING, "快捷操作执行失败 " + registration.id, failure);
            }
        }
    }
}
