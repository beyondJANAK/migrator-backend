package com.migrator.app.service.migration;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

class IdentityMapServiceTest {

    private final IdentityMapService service = new IdentityMapService(null);

    /**
     * The derived key is the destination's primary key, so a change to how it is derived does not
     * produce different keys - it produces a second copy of every row already migrated under the
     * old derivation. These values are pinned for that reason.
     */
    @Test
    void aDerivedKeyIsStableAcrossRuns() {
        assertEquals("3c84a484-f2dc-5f8f-8a43-6ec99aa10cdf",
                service.deterministicKey("seeker", List.of("1001")));
        assertEquals("f52eda54-514d-5411-9c87-8aa1ae8d7368",
                service.deterministicKey("ref", List.of("EDUCATION_LEVEL", "7")));
    }

    @Test
    void theEntityIsPartOfTheKeySoTwoTablesSharingAnIdDoNotCollide() {
        assertNotEquals(service.deterministicKey("seeker", List.of("1001")),
                service.deterministicKey("consultation", List.of("1001")));
    }

    @Test
    void aNullBusinessKeyValueDerivesAKeyRatherThanFailing() {
        // A nullable business key column is a configuration problem, but it must not take the run
        // down mid-batch: the row fails on the destination's own not-null check instead.
        UUID derived = UUID.fromString(
                service.deterministicKey("seeker", Arrays.asList((String) null)));
        assertEquals(5, derived.version());
    }

    @Test
    void theDerivedValueIsARfc4122Version5Uuid() {
        UUID derived = UUID.fromString(service.deterministicKey("seeker", List.of("1001")));
        assertEquals(5, derived.version());
        assertEquals(2, derived.variant());
    }
}
