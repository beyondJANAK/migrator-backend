package com.migrator.app.service.migration;

import org.junit.jupiter.api.Test;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

class IdentityEncodingTest {
    @Test void encodingPreservesNullEmptyEscapesAndTupleBoundaries() {
        var service=new IdentityMapService(null);
        var inputs=List.of(List.of("a","b"),List.of("a\u001fb"),List.of("a\\u001fb"),List.of("","a"),List.of("a"),List.of(""),Arrays.asList((String)null),List.<String>of());
        Set<String> hashes=new HashSet<>();
        for(var input:inputs) { assertTrue(hashes.add(service.hash(input))); assertFalse(service.text(input).contains("\u0000")); }
        assertEquals(service.hash(List.of("a","b")),service.hash(List.of("a","b")));
    }
}
