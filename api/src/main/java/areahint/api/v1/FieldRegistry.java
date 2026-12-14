package areahint.api.v1;


public interface FieldRegistry {
    <T> AreaField<T> register(String key, Class<T> type, FieldVisibility visibility, boolean copyOnSplit);
    default <T> AreaField<T> register(String key, Class<T> type) {
        return register(key, type, FieldVisibility.SERVER_ONLY);
    }
    <T> AreaField<T> register(String key, Class<T> type, FieldVisibility visibility);
}
