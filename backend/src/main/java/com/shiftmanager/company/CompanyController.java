package com.shiftmanager.company;

import com.shiftmanager.common.security.CurrentUserProvider;
import com.shiftmanager.company.CompanyDtos.CompanyResponse;
import com.shiftmanager.company.CompanyDtos.UpdateCompanyRequest;
import jakarta.validation.Valid;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.Duration;

/** Siempre opera sobre la empresa activa del usuario autenticado: no recibe company_id. */
@RestController
@RequestMapping("/api/company")
public class CompanyController {
    private final CompanyService service;
    private final BrandingService branding;
    private final CurrentUserProvider currentUser;

    public CompanyController(CompanyService service, BrandingService branding, CurrentUserProvider currentUser) {
        this.service = service;
        this.branding = branding;
        this.currentUser = currentUser;
    }

    @GetMapping
    public CompanyResponse get() {
        return CompanyResponse.from(service.getCurrent(currentUser.get()));
    }

    @PutMapping
    @PreAuthorize("hasRole('MANAGER')")
    public CompanyResponse update(@Valid @RequestBody UpdateCompanyRequest req) {
        return CompanyResponse.from(service.update(currentUser.get(), req));
    }

    /** Apariencia de la empresa (todos los miembros la usan; solo el dueño la cambia). */
    @GetMapping("/branding")
    public BrandingService.Branding branding() {
        return branding.get(currentUser.get());
    }

    @PutMapping("/branding")
    public BrandingService.Branding updateBranding(@Valid @RequestBody BrandingService.UpdateBranding req) {
        return branding.update(currentUser.get(), req);
    }

    /** El logo va como cuerpo crudo (image/png, image/jpeg o image/webp); el tipo real se verifica por su contenido. */
    @PutMapping(value = "/branding/logo", consumes = {"image/png", "image/jpeg", "image/webp", "application/octet-stream"})
    public BrandingService.Branding uploadLogo(@RequestBody byte[] bytes) {
        return branding.setLogo(currentUser.get(), bytes);
    }

    @DeleteMapping("/branding/logo")
    public BrandingService.Branding removeLogo() {
        return branding.removeLogo(currentUser.get());
    }

    @GetMapping("/branding/logo")
    public ResponseEntity<byte[]> logo() {
        BrandingService.Logo l = branding.logo(currentUser.get());
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(l.type()))
                .cacheControl(CacheControl.maxAge(Duration.ofDays(1)).cachePrivate())
                .header("Content-Security-Policy", "default-src 'none'")
                .body(l.bytes());
    }
}
