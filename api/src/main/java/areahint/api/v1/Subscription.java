package areahint.api.v1;

/** 监听器或编辑入口的注册凭据。停用联动时关闭以释放引用。 */
public interface Subscription extends AutoCloseable {
    /** 取消本次注册，可重复调用。 */
    @Override void close();
}
