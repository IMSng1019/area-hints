package areahint.api.v1;

import java.util.Optional;

public interface AreaField<T> {
    String owner();
    String key();
    FieldVisibility visibility();
    boolean copyOnSplit();
    boolean inheritable();

    // get 只读取当前记录，启用继承后 getInherited 才会按最近上级优先查找。
    Optional<T> get(AreaView area);
    Optional<T> getInherited(AreaView area);
    FieldWriteStatus set(AreaView area, T value);
    FieldWriteStatus remove(AreaView area);
}
