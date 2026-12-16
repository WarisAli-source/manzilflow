package com.manzilflow.ondemand.service;

import java.math.BigDecimal;
import java.util.List;

import com.manzilflow.common.exception.DataConflictException;
import com.manzilflow.common.exception.ResourceNotFoundException;
import com.manzilflow.customer.entity.Customer;
import com.manzilflow.customer.repository.CustomerRepository;
import com.manzilflow.ondemand.dto.GoProfileDtos.*;
import com.manzilflow.ondemand.entity.GoCustomerProfile;
import com.manzilflow.ondemand.entity.GoSavedPlace;
import com.manzilflow.ondemand.repository.GoCustomerProfileRepository;
import com.manzilflow.ondemand.repository.GoSavedPlaceRepository;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class GoProfileService {

    private static final int MAX_PLACES = 10;

    private final CustomerRepository customers;
    private final GoCustomerProfileRepository profiles;
    private final GoSavedPlaceRepository places;

    public GoProfileService(CustomerRepository customers, GoCustomerProfileRepository profiles, GoSavedPlaceRepository places) {
        this.customers = customers;
        this.profiles = profiles;
        this.places = places;
    }

    @Transactional(readOnly = true)
    public ProfileResponse get(Authentication authentication) {
        return response(customer(authentication));
    }

    @Transactional
    public ProfileResponse save(Authentication authentication, ProfileRequest request) {
        Customer customer = customer(authentication);
        String email = blankToNull(request.email());
        if (email != null && !email.equalsIgnoreCase(customer.getEmail())) {
            if (customers.existsByEmailIgnoreCase(email)) throw new DataConflictException("That email is already used by another account.");
            customer.setEmail(email);
            customers.save(customer);
        }
        GoCustomerProfile profile = profiles.findByCustomerId(customer.getId()).orElseGet(() -> {
            GoCustomerProfile created = new GoCustomerProfile();
            created.setCustomerId(customer.getId());
            return created;
        });
        profile.setFullName(request.fullName().trim());
        profile.setPhotoUrl(blankToNull(request.photoUrl()));
        profile.setEmergencyName(blankToNull(request.emergencyName()));
        profile.setEmergencyPhone(blankToNull(request.emergencyPhone()));
        profiles.save(profile);
        return response(customer);
    }

    @Transactional
    public ProfileResponse savePlace(Authentication authentication, PlaceRequest request) {
        Customer customer = customer(authentication);
        GoSavedPlace place = places.findByCustomerIdAndLabelIgnoreCase(customer.getId(), request.label().trim()).orElse(null);
        if (place == null) {
            if (places.countByCustomerId(customer.getId()) >= MAX_PLACES) throw new DataConflictException("You can save up to " + MAX_PLACES + " places.");
            place = new GoSavedPlace();
            place.setCustomerId(customer.getId());
            place.setLabel(request.label().trim());
        }
        place.setAddress(request.address().trim());
        place.setLat(BigDecimal.valueOf(request.lat()));
        place.setLng(BigDecimal.valueOf(request.lng()));
        places.save(place);
        return response(customer);
    }

    @Transactional
    public ProfileResponse deletePlace(Authentication authentication, Long id) {
        Customer customer = customer(authentication);
        GoSavedPlace place = places.findById(id).filter((p) -> p.getCustomerId().equals(customer.getId()))
                .orElseThrow(() -> new ResourceNotFoundException("Saved place not found."));
        places.delete(place);
        return response(customer);
    }

    private ProfileResponse response(Customer customer) {
        GoCustomerProfile profile = profiles.findByCustomerId(customer.getId()).orElse(null);
        List<PlaceResponse> list = places.findByCustomerIdOrderByLabelAsc(customer.getId()).stream()
                .map((p) -> new PlaceResponse(p.getId(), p.getLabel(), p.getAddress(), p.getLat().doubleValue(), p.getLng().doubleValue())).toList();
        return new ProfileResponse(customer.getPhoneNumber(), customer.getEmail(),
                profile == null ? null : profile.getFullName(), profile == null ? null : profile.getPhotoUrl(),
                profile == null ? null : profile.getEmergencyName(), profile == null ? null : profile.getEmergencyPhone(),
                profile != null, list);
    }

    private Customer customer(Authentication authentication) {
        return customers.findByPhoneNumber(authentication.getName())
                .orElseThrow(() -> new ResourceNotFoundException("Customer not found."));
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
