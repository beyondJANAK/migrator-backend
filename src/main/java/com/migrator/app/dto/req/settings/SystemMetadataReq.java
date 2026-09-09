package com.migrator.app.dto.req.settings;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class SystemMetadataReq {

    @NotBlank(message = "The system name is required.")
    @Size(max = 150)
    private String name;

    /** One free-text address. Not split into numbered lines — see the entity for why. */
    @Size(max = 500)
    private String address;

    @Email(message = "That is not a valid email address.")
    @Size(max = 150)
    private String email;

    @Size(max = 50)
    private String phone;

    @Size(max = 200)
    private String website;

    @Size(max = 500)
    private String reportFooter;
}
