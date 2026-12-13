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

    public CompanyService(CompanyRepository companyRepository,
                          UserRepository userRepository) {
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

    private Company currentCompany(Authentication authentication) {
        String email = authentication.getName();
        User user = userRepository.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new UsernameNotFoundException("User not found"));
        return user.getCompany();
    }
}
