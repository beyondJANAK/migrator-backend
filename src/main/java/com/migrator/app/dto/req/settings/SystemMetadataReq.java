package com.migrator.app.dto.req.settings;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

/**
 * The system's identity, as an administrator sets it.
 *
 * <p>Only the name is required - everything else is optional, because an installation that has not
 * filled in a phone number should still be able to export a report. Demanding a full set would make
 * somebody invent values to get past the form, which is worse than a blank line.</p>
 */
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
