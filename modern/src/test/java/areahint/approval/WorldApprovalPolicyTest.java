package areahint.approval;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WorldApprovalPolicyTest {
    @Test void openingTheSameWorldToLanRestoresItsConfiguredReviewRules() {
        WorldApprovalPolicy privateWorld = WorldApprovalPolicy.forWorld(false, true, true);
        assertFalse(privateWorld.enabledFor("easyadd"));
        assertFalse(privateWorld.enabledFor("applyurbanarea"));

        WorldApprovalPolicy publishedWorld = WorldApprovalPolicy.forWorld(true, true, true);
        assertTrue(publishedWorld.enabledFor("easyadd"));
        assertTrue(publishedWorld.enabledFor("applyurbanarea"));
    }

    @Test void multiplayerHonorsTheTwoIndependentSwitches() {
        WorldApprovalPolicy urbanOnly = WorldApprovalPolicy.forWorld(true, false, true);
        assertFalse(urbanOnly.enabledFor("vizedit"));
        assertTrue(urbanOnly.enabledFor("applyurbanarea"));

        WorldApprovalPolicy editsOnly = WorldApprovalPolicy.forWorld(true, true, false);
        assertTrue(editsOnly.enabledFor("vizedit"));
        assertFalse(editsOnly.enabledFor("applyurbanarea"));
    }
}
