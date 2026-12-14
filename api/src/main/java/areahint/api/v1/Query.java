package areahint.api.v1;

import java.util.Optional;

public interface Query<T> {
    QueryStatus status();
    Optional<T> value();
}
