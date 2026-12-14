package areahint.api.v1;

import java.util.List;
import java.util.UUID;

public interface AreaSnapshot {
    UUID sessionId();
    long revision();
    DataSource source();
    DimensionView dimension();
    List<AreaView> areas();
    List<AreaView> findByName(String name);
    AreaLocation locate(double x, double y, double z);
}
