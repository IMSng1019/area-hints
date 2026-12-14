package areahint.api.internal;

import areahint.api.v1.AreaEdit;
import areahint.api.v1.ErrorCode;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class EditErrorsTest {
    @Test void preservesKnownReasonsAndHidesUnknownText() {
        assertEquals(ErrorCode.INVALID_VERTICES, EditErrors.code("vizedit.error.geometry_self_intersection", AreaEdit.Kind.CREATE));
        assertEquals(ErrorCode.INVALID_ALTITUDE, EditErrors.code("vizedit.error.altitude", AreaEdit.Kind.CREATE));
        assertEquals(ErrorCode.INVALID_HIERARCHY, EditErrors.code("vizedit.error.parent", AreaEdit.Kind.CREATE));
        assertEquals(ErrorCode.INVALID_NAME, EditErrors.code("vizedit.error.invalid", AreaEdit.Kind.DIMENSION_NAME));
        assertEquals(ErrorCode.INVALID_DESCRIPTION, EditErrors.code("vizedit.error.invalid", AreaEdit.Kind.DESCRIPTION));
        assertEquals(ErrorCode.INVALID_COLOR, EditErrors.code("vizedit.error.color", AreaEdit.Kind.DIMENSION_COLOR));
        assertEquals(ErrorCode.SYNC_TOO_LARGE, EditErrors.code("vizedit.error.size", AreaEdit.Kind.DESCRIPTION));
        assertEquals(ErrorCode.EDIT_CONFLICT, EditErrors.code("vizedit.error.description_conflict", AreaEdit.Kind.RENAME));
        assertEquals(ErrorCode.INVALID_EDIT, EditErrors.code("unknown failure", AreaEdit.Kind.RENAME));
    }
}
