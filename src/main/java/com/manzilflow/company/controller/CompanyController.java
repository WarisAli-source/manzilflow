package com.manzilflow.company.controller;


import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.PostMapping;
import com.manzilflow.company.dto.request.UpdateCompanyRequest;
import com.manzilflow.company.dto.response.CompanyResponse;
import com.manzilflow.company.service.CompanyService;
import jakarta.validation.Valid;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/company")
@SecurityRequirement(name = "bearerAuth")
public class CompanyController {

    private final CompanyService companyService;

    public CompanyController(CompanyService companyService) {
        this.companyService = companyService;
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('COMPANY_ADMIN','DISPATCHER','DRIVER')")
    public ResponseEntity<CompanyResponse> getCompany(Authentication authentication) {
        return ResponseEntity.ok(companyService.getCurrentCompany(authentication));
    }

    record Branding(String brandColor) {}

    @PutMapping("/branding")
    @PreAuthorize("hasRole('COMPANY_ADMIN')")
    public ResponseEntity<CompanyResponse> branding(Authentication authentication,
                                                    @RequestBody Branding body) {
        return ResponseEntity.ok(companyService.setBranding(authentication, body.brandColor()));
    }

    @PostMapping(value = "/logo", consumes = "multipart/form-data")
    @PreAuthorize("hasRole('COMPANY_ADMIN')")
    public ResponseEntity<CompanyResponse> uploadLogo(
            Authentication authentication,
            @RequestParam("file") org.springframework.web.multipart.MultipartFile file) {
        return ResponseEntity.ok(companyService.setLogo(authentication, file));
    }

    @GetMapping("/logo")
    @PreAuthorize("hasAnyRole('COMPANY_ADMIN','DISPATCHER','DRIVER')")
    public ResponseEntity<byte[]> logo(Authentication authentication) {
        byte[] bytes = companyService.logo(authentication);
        boolean png = bytes.length > 3 && bytes[1] == 'P';
        return ResponseEntity.ok()
                .contentType(png ? org.springframework.http.MediaType.IMAGE_PNG
                        : org.springframework.http.MediaType.IMAGE_JPEG)
                .body(bytes);
    }

    @PutMapping
    @PreAuthorize("hasRole('COMPANY_ADMIN')")
    public ResponseEntity<CompanyResponse> updateCompany(
            Authentication authentication,
            @Valid @RequestBody UpdateCompanyRequest request) {
        return ResponseEntity.ok(
                companyService.updateCurrentCompany(authentication, request));
    }
}
