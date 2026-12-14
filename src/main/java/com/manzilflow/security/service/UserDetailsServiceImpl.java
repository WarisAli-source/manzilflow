package com.manzilflow.security.service;


import com.manzilflow.customer.repository.CustomerRepository;
import com.manzilflow.platform.service.PlatformAccess;
import com.manzilflow.user.entity.User;
import com.manzilflow.user.repository.UserRepository;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;

@Service
public class UserDetailsServiceImpl implements UserDetailsService {

    private final UserRepository userRepository;
    private final CustomerRepository customerRepository;
    private final PlatformAccess platformAccess;

    public UserDetailsServiceImpl(UserRepository userRepository,
                                  CustomerRepository customerRepository,
                                  PlatformAccess platformAccess) {
        this.userRepository = userRepository;
        this.customerRepository = customerRepository;
        this.platformAccess = platformAccess;
    }

    @Override
    @Transactional(readOnly = true)
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        if (username.startsWith(PlatformAccess.PRINCIPAL_PREFIX)) {
            if (!platformAccess.isAllowed(
                    username.substring(PlatformAccess.PRINCIPAL_PREFIX.length()))) {
                throw new UsernameNotFoundException("User not found");
            }
            return principal(username, "", true, List.of(PlatformAccess.SUPER_ADMIN_ROLE));
        }
        return userRepository.findByEmailIgnoreCase(username)
                .map(this::staffPrincipal)
                .or(() -> customerRepository.findByPhoneNumber(username)
                        .map(customer -> principal(customer.getPhoneNumber(),
                                customer.getPasswordHash(),
                                customer.isActive() && customer.isPhoneVerified(),
                                List.of("ROLE_CUSTOMER"))))
                .orElseThrow(() -> new UsernameNotFoundException("User not found"));
    }

    private UserDetails staffPrincipal(User user) {
        List<String> authorities = new ArrayList<>(List.of("ROLE_" + user.getRole().name()));
        boolean enabled = user.isEnabled();
        if (user.isPlatformManaged()) {
            // The platform owner can still work inside an inactive company.
            authorities.add(PlatformAccess.OPERATOR_AUTHORITY);
        } else {
            enabled = enabled && user.getCompany().isActive()
                    && (user.getDriver() == null || user.getDriver().isActive());
        }
        return principal(user.getEmail(), user.getPassword(), enabled, authorities);
    }

    private UserDetails principal(String username, String password, boolean enabled,
                                  List<String> authorities) {
        return new org.springframework.security.core.userdetails.User(
                username, password, enabled, true, true, true,
                authorities.stream().map(SimpleGrantedAuthority::new).toList());
    }
}
