package com.shiftmanager.company;

import com.shiftmanager.common.validation.ValidTimeZone;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public final class CompanyDtos {
    private CompanyDtos() {}

    public record CompanyResponse(Long id, String name, String legalName, String timeZone,
                                  String contactEmail, String phone, String address) {
        public static CompanyResponse from(Company c) {
            return new CompanyResponse(c.getId(), c.getName(), c.getLegalName(), c.getTimeZone(),
                    c.getContactEmail(), c.getPhone(), c.getAddress());
        }
    }

    public record UpdateCompanyRequest(
            @NotBlank @Size(max = 150) String name,
            @Size(max = 200) String legalName,
            @NotBlank @ValidTimeZone String timeZone,
            @Email @Size(max = 254) String contactEmail,
            @Size(max = 40) String phone,
            @Size(max = 255) String address) {}
}
