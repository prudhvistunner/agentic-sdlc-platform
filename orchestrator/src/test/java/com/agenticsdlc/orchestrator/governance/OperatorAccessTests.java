package com.agenticsdlc.orchestrator.governance;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class OperatorAccessTests {
    @Test void requiresConfiguredTokenAndExactMatch() {
        assertFalse(new OperatorAccess("").permits(""));
        assertFalse(new OperatorAccess("short").configured());
        String token="x".repeat(40);
        var access=new OperatorAccess(token);
        assertTrue(access.configured());
        assertTrue(access.permits(token));
        assertFalse(access.permits(null));
        assertFalse(access.permits(token+"x"));
    }
}
