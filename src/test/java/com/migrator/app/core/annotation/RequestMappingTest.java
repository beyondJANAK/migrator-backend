package com.migrator.app.core.annotation;

import com.migrator.app.dto.req.console.QueryTabReq;
import com.migrator.app.entity.console.QueryTab;
import com.migrator.app.core.utils.common.NullAwareBeanUtils;
import com.migrator.app.dto.req.connection.ConnectionReq;
import com.migrator.app.dto.req.profile.ColumnMappingReq;
import com.migrator.app.dto.req.profile.TableMappingReq;
import com.migrator.app.dto.req.rbac.ModulePermissionReq;
import com.migrator.app.dto.res.profile.ColumnMappingRes;
import com.migrator.app.entity.connection.DbConnection;
import com.migrator.app.entity.profile.ProfileColumnMapping;
import com.migrator.app.enums.connection.ConnectionAccessMode;
import jakarta.validation.Validation;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class RequestMappingTest {
    @Test
    void validatesStringEnumsAndListsIncludingNullElements() {
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            var validator = factory.getValidator();
            var request = new ModulePermissionReq();
            request.setModuleCode("PROJECTS");
            request.setActions(List.of("VIEW", "UPDATE"));
            assertTrue(validator.validate(request).isEmpty());
            request.setActions(List.of("UNKNOWN"));
            assertFalse(validator.validate(request).isEmpty());
            request.setActions(Arrays.asList("VIEW", null));
            assertFalse(validator.validate(request).isEmpty());
            assertTrue(validator.validateProperty(new TableMappingReq(), "keyStrategy").isEmpty());
            var column = new ColumnMappingReq();
            column.setMappingType(null);
            assertFalse(validator.validateProperty(column, "mappingType").isEmpty());
        }
    }

    @Test
    void copyPreservesIdentityAndLeavesStringEnumConversionExplicit() {
        var request = new ConnectionReq();
        request.setId(99L);
        request.setName("New name");
        request.setAccessMode("READ_WRITE");
        var connection = new DbConnection();
        connection.setId(7L);
        connection.setAccessMode(ConnectionAccessMode.READ_ONLY);
        new NullAwareBeanUtils().copyNonNullProperties(request, connection, "id");
        assertEquals(7L, connection.getId());
        assertEquals("New name", connection.getName());
        assertEquals(ConnectionAccessMode.READ_ONLY, connection.getAccessMode());
        connection.setAccessMode(ConnectionAccessMode.valueOf(request.getAccessMode()));
        assertEquals(ConnectionAccessMode.READ_WRITE, connection.getAccessMode());
    }

    @Test
    void partialCopyIncludesZeroEmptyAndFalse() {
        var request = new ColumnMappingReq();
        request.setSplitIndex(0);
        request.setSeparator("");
        request.setIncluded(false);
        var mapping = new ProfileColumnMapping();
        mapping.setSplitIndex(2);
        mapping.setSeparator(",");
        mapping.setIncluded(true);
        new NullAwareBeanUtils().copyNonNullProperties(request, mapping, "id");
        assertEquals(0, mapping.getSplitIndex());
        assertEquals("", mapping.getSeparator());
        assertFalse(mapping.isIncluded());
    }

    @Test
    void completeCopiesPreserveNullsAndClonesResetIdentity() {
        var source = new ProfileColumnMapping();
        source.setId(9L);
        source.setCreatedBy(42L);
        source.setSplitIndex(0);
        source.setSeparator("");
        var utils = new NullAwareBeanUtils();
        var response = utils.copy(source, ColumnMappingRes::new);
        assertEquals(9L, response.getId());
        assertEquals(0, response.getSplitIndex());
        assertEquals("", response.getSeparator());
        var clone = utils.copyForInsert(source, ProfileColumnMapping::new);
        assertNull(clone.getId());
        assertNull(clone.getCreatedBy());
        assertNull(clone.getDefaultValue());
    }
    @Test
    void completeTabCopyClearsNullableFieldsAndPreservesUnspecifiedOrder() {
        QueryTab tab = new QueryTab();
        tab.setId(7L);
        tab.setDisplayOrder(4);
        tab.setContent("old query");
        tab.setConnectionId(9L);
        QueryTabReq request = new QueryTabReq();
        request.setId(7L);
        request.setTitle("New title");
        new NullAwareBeanUtils().copyProperties(request, tab);
        assertEquals(7L, tab.getId());
        assertEquals("New title", tab.getTitle());
        assertNull(tab.getContent());
        assertNull(tab.getConnectionId());
        assertEquals(4, tab.getDisplayOrder());
    }
}
