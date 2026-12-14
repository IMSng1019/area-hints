package areahint.api.v1;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AreaLocation {
    UUID sessionId();
    long revision();
    DataSource source();
    DimensionView dimension();
    List<AreaView> path();
    Optional<AreaView> leaf();
    String displayName();
}
