package areahint.api.v1;

/** 监听器、编辑入口或快捷操作的注册凭据。停用联动时关闭以释放引用。 */
public interface Subscription extends AutoCloseable {
    /** 取消本次注册，可重复调用。 */
    @Override void close();
}
