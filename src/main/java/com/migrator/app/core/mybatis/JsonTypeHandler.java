package com.migrator.app.core.mybatis;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JavaType;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.ibatis.type.BaseTypeHandler;
import org.apache.ibatis.type.JdbcType;

import java.io.IOException;
import java.sql.CallableStatement;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;

/** Maps PostgreSQL JSON projections to typed DTO properties. */
public class JsonTypeHandler<T> extends BaseTypeHandler<T> {
    private static final ObjectMapper JSON = new ObjectMapper().findAndRegisterModules();
    private final JavaType type;

    public JsonTypeHandler(Class<T> type) {
        this.type = JSON.constructType(type);
    }

    protected JsonTypeHandler(TypeReference<T> type) {
        this.type = JSON.constructType(type);
    }

    @Override
    public void setNonNullParameter(PreparedStatement statement, int index, T value, JdbcType jdbcType)
            throws SQLException {
        try {
            statement.setObject(index, JSON.writeValueAsString(value), Types.OTHER);
        } catch (IOException e) {
            throw new SQLException("Cannot serialize JSON parameter", e);
        }
    }

    @Override
    public T getNullableResult(ResultSet resultSet, String column) throws SQLException {
        return read(resultSet.getString(column));
    }

    @Override
    public T getNullableResult(ResultSet resultSet, int column) throws SQLException {
        return read(resultSet.getString(column));
    }

    @Override
    public T getNullableResult(CallableStatement statement, int column) throws SQLException {
        return read(statement.getString(column));
    }

    private T read(String value) throws SQLException {
        if (value == null) return null;
        try {
            return JSON.readValue(value, type);
        } catch (IOException e) {
            throw new SQLException("Cannot map JSON result to " + type, e);
        }
    }
}
