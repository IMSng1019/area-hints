package areahint.api.v1;

import java.util.Optional;

public interface AreaField<T> {
    Optional<T> get(AreaView area);
    FieldWriteStatus set(AreaView area, T value);
    FieldWriteStatus remove(AreaView area);
}
