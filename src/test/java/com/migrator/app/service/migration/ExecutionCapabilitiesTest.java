package com.migrator.app.service.migration;

import com.migrator.app.dto.res.connection.SchemaColumnRes;
import com.migrator.app.dto.res.profile.*;
import com.migrator.app.entity.connection.DbConnection;
import com.migrator.app.enums.profile.KeyStrategy;
import com.migrator.app.service.migration.source.SourceHandle;
import org.junit.jupiter.api.Test;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

class ExecutionCapabilitiesTest {
    @Test void expandingJoinIsBlockedButPrimaryKeyJoinIsAllowed() {
        var connection=DbConnection.builder().schemaName("public").build();
        var key=SchemaColumnRes.builder().columnName("id").primaryKey(true).build();
        var schema=Map.of("orders",List.of(key),"countries",List.of(key));
        var join=SourceJoinRes.builder().joinTable("countries").alias("country").joinOn("country_code=code").build();
        var table=TableMappingRes.builder().sourceTable("orders").destinationTable("orders").sourceJoins(List.of(join)).build();
        assertTrue(ExecutionCapabilities.issues(SourceHandle.ofDatabase(connection),connection,table,schema,schema,List.of()).stream().anyMatch(s->s.contains("Expanding joins")));
        join.setJoinOn("country_id=id");
        assertTrue(ExecutionCapabilities.issues(SourceHandle.ofDatabase(connection),connection,table,schema,schema,List.of()).isEmpty());
        table.setEffectiveKeyStrategy(KeyStrategy.DETERMINISTIC_UUID);
        assertTrue(ExecutionCapabilities.issues(SourceHandle.ofDatabase(connection),connection,table,schema,schema,List.of()).stream().anyMatch(s->s.contains("not implemented")));
    }
}
