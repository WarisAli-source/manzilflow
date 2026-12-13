package com.manzilflow.security.service;

import java.util.List;

import com.manzilflow.user.entity.User;
import com.manzilflow.user.repository.UserRepository;
import com.manzilflow.customer.entity.Customer;
import com.manzilflow.customer.repository.CustomerRepository;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

@Service
public class UserDetailsServiceImpl implements UserDetailsService {

    private final UserRepository userRepository;
    private final CustomerRepository customerRepository;

    public UserDetailsServiceImpl(UserRepository userRepository,
                                  CustomerRepository customerRepository) {
        this.userRepository = userRepository;
        this.customerRepository = customerRepository;
    }

    @Override
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        return userRepository.findByEmailIgnoreCase(username)
                .<UserDetails>map(user -> principal(user.getEmail(), user.getPassword(),
                        user.isEnabled(), user.getRole().name()))
                .or(() -> customerRepository.findByPhoneNumber(username)
                        .map(customer -> principal(customer.getPhoneNumber(),
                                customer.getPasswordHash(),
                                customer.isActive() && customer.isPhoneVerified(), "CUSTOMER")))
                .orElseThrow(() -> new UsernameNotFoundException("User not found"));
    }

    private UserDetails principal(String username, String password, boolean enabled, String role) {
        return new org.springframework.security.core.userdetails.User(
                username, password, enabled, true, true, true,
                List.of(new SimpleGrantedAuthority("ROLE_" + role)));
    }
}
