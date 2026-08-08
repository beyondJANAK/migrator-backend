package com.migrator.app.common.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.List;

@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class AuthenticatedDetail {
    private Long id;
    private String userType;
    private Long userTypeId;
    private String accessToken;
    private String username;
    private String email;
    private String fullName;
    private String role;
    private List<String> scopes;
}
