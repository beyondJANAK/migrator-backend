package com.migrator.app.mapper.account;

import com.migrator.app.dto.res.init.InitRes;
import org.apache.ibatis.executor.Executor;
import org.apache.ibatis.executor.resultset.DefaultResultSetHandler;
import org.apache.ibatis.session.Configuration;
import org.apache.ibatis.session.RowBounds;
import org.junit.jupiter.api.Test;

import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.Statement;
import java.sql.Types;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class InitMapperTest {
    @Test
    void mapsTypedNestedJsonWithEmptyCollections() throws Exception {
        InitRes init = read("{\"id\":7,\"username\":\"alice\",\"email\":\"alice@example.com\",\"systemRoles\":[\"Admin\",\"Operator\"]}",
                "[{\"code\":\"PROJECTS\",\"name\":\"Projects\",\"displayOrder\":0,\"permissions\":[\"UPDATE\",\"VIEW\"]}]");
        assertEquals(7L, init.getUser().getId());
        assertEquals(List.of("Admin", "Operator"), init.getUser().getSystemRoles());
        assertEquals("PROJECTS", init.getModules().getFirst().getCode());
        assertEquals(List.of("UPDATE", "VIEW"), init.getModules().getFirst().getPermissions());
        InitRes empty = read("{\"id\":7,\"systemRoles\":[]}", "[]");
        assertTrue(empty.getUser().getSystemRoles().isEmpty());
        assertTrue(empty.getModules().isEmpty());
    }

    @Test
    void annotationMappersRetainParameterNamesWithoutParamAnnotations() {
        Configuration configuration = new Configuration();
        configuration.addMappers("com.migrator.app.mapper");
        assertTrue(configuration.hasStatement(InitMapper.class.getName() + ".getInit"));
        for (Class<?> mapper : configuration.getMapperRegistry().getMappers()) {
            for (var method : mapper.getDeclaredMethods()) {
                for (var parameter : method.getParameters()) assertTrue(parameter.isNamePresent());
            }
        }
    }

    private InitRes read(String user, String modules) throws Exception {
        Configuration configuration = new Configuration();
        configuration.addMapper(InitMapper.class);
        var rows = mock(ResultSet.class);
        var metadata = mock(ResultSetMetaData.class);
        when(metadata.getColumnCount()).thenReturn(2);
        when(metadata.getColumnLabel(1)).thenReturn("current_user");
        when(metadata.getColumnLabel(2)).thenReturn("modules");
        when(metadata.getColumnName(1)).thenReturn("current_user");
        when(metadata.getColumnName(2)).thenReturn("modules");
        when(metadata.getColumnType(anyInt())).thenReturn(Types.VARCHAR);
        when(metadata.getColumnClassName(anyInt())).thenReturn(String.class.getName());
        when(rows.getMetaData()).thenReturn(metadata);
        when(rows.next()).thenReturn(true, false);
        when(rows.getString("current_user")).thenReturn(user);
        when(rows.getString("modules")).thenReturn(modules);
        Statement statement = mock(Statement.class);
        when(statement.getResultSet()).thenReturn(rows);
        when(statement.getUpdateCount()).thenReturn(-1);
        var mapped = configuration.getMappedStatement(InitMapper.class.getName() + ".getInit");
        var results = new DefaultResultSetHandler(mock(Executor.class), mapped, null, null,
                mapped.getBoundSql(7L), RowBounds.DEFAULT).handleResultSets(statement);
        assertEquals(1, results.size());
        return (InitRes) results.getFirst();
    }
}
