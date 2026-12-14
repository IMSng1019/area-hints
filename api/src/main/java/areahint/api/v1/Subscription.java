package areahint.api.v1;


public interface Subscription extends AutoCloseable {
    @Override void close();
}
