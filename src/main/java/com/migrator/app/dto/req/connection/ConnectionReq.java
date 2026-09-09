package com.migrator.app.dto.req.connection;

import com.migrator.app.core.annotation.ValidEnum;
import com.migrator.app.enums.connection.ConnectionAccessMode;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

/**
 * Create/update one database connection. {@code id == null} means create; {@code code} and
 * {@code environmentId} are create-only - moving a connection between environments would silently
 * repoint every profile written against it.
 */
@Getter
@Setter
public class ConnectionReq {

    private Long id;

    @NotNull
    private Long environmentId;

    @NotBlank
    @Size(max = 60)
    @Pattern(regexp = "^[A-Z0-9_]+$", message = "Code may only contain A-Z, 0-9 and underscores.")
    private String code;

    @NotBlank
    @Size(max = 100)
    private String name;

    @Size(max = 500)
    private String description;

    @NotBlank
    @Size(max = 255)
    private String host;

    @Min(1)
    @Max(65535)
    private int port = 5432;

    @NotBlank
    @Size(max = 128)
    private String databaseName;

    @Size(max = 128)
    private String schemaName;

    @NotBlank
    @Size(max = 128)
    private String username;

    @Size(max = 255)
    private String password;

    private boolean sslEnabled;
    @ValidEnum(enumClass = ConnectionAccessMode.class, nullable = true)
    private String accessMode;
}
