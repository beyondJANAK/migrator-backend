package com.migrator.app.dto.req.connection;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class ConnectionTestReq {

    /** Set when testing an existing connection, so its stored password can be reused. */
    private Long id;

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
}
