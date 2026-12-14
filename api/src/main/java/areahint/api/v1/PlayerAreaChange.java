package areahint.api.v1;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PlayerAreaChange {
    UUID playerId();
    ChangeCause cause();
    Optional<AreaLocation> before();
    Optional<AreaLocation> after();
    List<AreaView> left();
    List<AreaView> entered();
}
