package areahint.api.internal;

import areahint.api.v1.ApiArgumentException;
import areahint.api.v1.ApiStateException;
import areahint.api.v1.ErrorCode;
import areahint.api.v1.Subscription;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;

/** 只保留客户端入口，按注册顺序展示，不依赖当前域名、世界或网络连接。 */
public final class QuickActions {
    private static final Map<String, QuickActions> ACTIONS = new LinkedHashMap<>();
    private static final Logger LOG = Logger.getLogger("areas-hint");
    private final String id;
    private final Supplier<String> label;
    private final Runnable action;

    private QuickActions(String id, Supplier<String> label, Runnable action) {
        this.id = id;
        this.label = label;
        this.action = action;
    }

    static Subscription register(String owner, String key, Supplier<String> label, Runnable action) {
        if (owner == null || owner.trim().isEmpty() || key == null || !key.matches("[a-zA-Z0-9_.-]{1,128}")
                || label == null || action == null)
            throw new ApiArgumentException(ErrorCode.INVALID_QUICK_ACTION, "Invalid quick action or mod container");
        String id = owner + ":" + key;
        QuickActions entry = new QuickActions(id, label, action);
        synchronized (ACTIONS) {
            if (ACTIONS.putIfAbsent(id, entry) != null)
                throw new ApiStateException(ErrorCode.QUICK_ACTION_ALREADY_REGISTERED, id);
        }
        // 只撤销本次注册，旧订阅不能删除同名的新操作。
        return () -> {
            synchronized (ACTIONS) { ACTIONS.remove(id, entry); }
        };
    }

    /** 在锁外求值，允许联动模组在回调中撤销或注册其他操作。 */
    public static List<Entry> entries() {
        List<QuickActions> snapshot;
        synchronized (ACTIONS) { snapshot = new ArrayList<>(ACTIONS.values()); }
        List<Entry> buttons = new ArrayList<>();
        for (QuickActions entry : snapshot) {
            try {
                String text = entry.label.get();
                if (text != null && !text.trim().isEmpty()) buttons.add(new Entry(text, entry));
            } catch (RuntimeException | LinkageError failure) {
                LOG.log(Level.WARNING, "快捷操作标题获取失败 " + entry.id, failure);
            }
        }
        return buttons;
    }

    public static final class Entry implements Runnable {
        public final String label;
        private final QuickActions registration;

        private Entry(String label, QuickActions registration) {
            this.label = label;
            this.registration = registration;
        }

        @Override public void run() {
            // 面板打开期间可能已撤销或替换入口，旧按钮不能调用新旧任一操作。
            synchronized (ACTIONS) {
                if (ACTIONS.get(registration.id) != registration) return;
            }
            try {
                registration.action.run();
            } catch (RuntimeException | LinkageError failure) {
                LOG.log(Level.WARNING, "快捷操作执行失败 " + registration.id, failure);
            }
        }
    }
}
