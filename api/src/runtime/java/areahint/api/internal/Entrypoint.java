package areahint.api.internal;


import areahint.api.v1.*;
import areahint.integration.ApiOwner;

public final class Entrypoint extends AreasHintApi {
    protected ServerAreas serverAccess() { return ApiRuntime.SERVER; }
    protected ClientAreas clientAccess() { return ApiRuntime.CLIENT; }
    protected FieldRegistry registry(Object owner) { return Extensions.registry(ApiOwner.id(owner)); }
}
