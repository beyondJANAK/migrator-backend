package com.migrator.app.dto.req.connection;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

/**
 * Tests connection details before they are saved (Project_Requirement.md §4, "Test Connection").
 *
 * <p>Carries the details rather than an id so the form can be verified while it is still being
 * filled in. When {@link #id} is set and {@link #password} is blank, the stored password is used -
 * that is what makes "test" work on an edit form, where the password was never sent to the client.</p>
 */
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
