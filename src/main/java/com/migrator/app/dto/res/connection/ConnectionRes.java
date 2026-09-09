package com.migrator.app.dto.res.connection;

import com.migrator.app.enums.connection.ConnectionAccessMode;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class ConnectionRes {

    private Long id;

    private Long projectId;

    private Long environmentId;

    private String environmentName;

    private String code;

    private String name;

    private String description;

    private String host;

    private int port;

    private String databaseName;

    private String schemaName;

    private String username;

    private boolean sslEnabled;

    private boolean enabled;

    private ConnectionAccessMode accessMode;

    private boolean production;
}
