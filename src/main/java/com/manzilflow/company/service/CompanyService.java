package com.manzilflow.company.service;


import com.manzilflow.company.dto.request.UpdateCompanyRequest;
import com.manzilflow.company.dto.response.CompanyResponse;
import com.manzilflow.company.entity.Company;
import com.manzilflow.company.repository.CompanyRepository;
import com.manzilflow.user.entity.User;
import com.manzilflow.user.repository.UserRepository;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;

@Service
public class CompanyService {

    private final CompanyRepository companyRepository;
    private final UserRepository userRepository;

    private final com.manzilflow.document.service.DocumentStorage storage;
    private final com.manzilflow.document.service.DocumentFileValidator fileValidator;

    public CompanyService(CompanyRepository companyRepository,
                          UserRepository userRepository,
                          com.manzilflow.document.service.DocumentStorage storage,
                          com.manzilflow.document.service.DocumentFileValidator fileValidator) {
        this.storage = storage;
        this.fileValidator = fileValidator;
        this.companyRepository = companyRepository;
        this.userRepository = userRepository;
    }

    @Transactional(readOnly = true)
    public CompanyResponse getCurrentCompany(Authentication authentication) {
        return CompanyResponse.from(currentCompany(authentication));
    }

    @Transactional
    public CompanyResponse updateCurrentCompany(Authentication authentication,
                                                UpdateCompanyRequest request) {
        Company company = currentCompany(authentication);
        String email = request.email().trim().toLowerCase(Locale.ROOT);
        if (!company.getEmail().equalsIgnoreCase(email)
                && companyRepository.existsByEmailIgnoreCaseAndIdNot(email, company.getId())) {
            throw new IllegalArgumentException("Company email already registered");
        }
        company.setName(request.companyName());
        company.setEmail(email);
        company.setPhone(request.phone());
        company.setGstNumber(request.gstNumber());
        company.setAddress(request.address());
        return CompanyResponse.from(companyRepository.save(company));
    }

    @Transactional
    public CompanyResponse setBranding(Authentication authentication, String color) {
        Company company = currentCompany(authentication);
        if (color != null && !color.isBlank() && !color.matches("#[0-9a-fA-F]{6}")) {
            throw new IllegalArgumentException("Brand colour must look like #1a2b3c");
        }
        company.setBrandColor(color == null || color.isBlank() ? null : color.toLowerCase());
        return CompanyResponse.from(companyRepository.save(company));
    }

    @Transactional
    public CompanyResponse setLogo(Authentication authentication,
                                   org.springframework.web.multipart.MultipartFile file) {
        Company company = currentCompany(authentication);
        var validated = fileValidator.validate(file);
        if (validated.extension().equals(".pdf")) {
            throw new IllegalArgumentException("The logo must be a JPG or PNG image");
        }
        String previous = company.getLogoStorageName();
        company.setLogoStorageName(storage.store(
                company.getId(), validated.extension(), validated.content()));
        companyRepository.save(company);
        if (previous != null) {
            storage.delete(company.getId(), previous);
        }
        return CompanyResponse.from(company);
    }

    @Transactional(readOnly = true)
    public byte[] logo(Authentication authentication) {
        Company company = currentCompany(authentication);
        if (company.getLogoStorageName() == null) {
            throw new com.manzilflow.common.exception.ResourceNotFoundException("No logo uploaded");
        }
        try {
            return storage.load(company.getId(), company.getLogoStorageName())
                    .getContentAsByteArray();
        } catch (java.io.IOException exception) {
            throw new com.manzilflow.document.exception.DocumentStorageException(
                    "Logo is unavailable", exception);
        }
    }

    private Company currentCompany(Authentication authentication) {
        String email = authentication.getName();
        User user = userRepository.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new UsernameNotFoundException("User not found"));
        return user.getCompany();
    }
}
