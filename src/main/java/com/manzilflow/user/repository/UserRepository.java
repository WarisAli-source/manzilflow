package com.manzilflow.user.repository;


import com.manzilflow.user.entity.User;
import com.manzilflow.user.entity.Role;
import java.util.Optional;
import com.manzilflow.driver.entity.Driver;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import com.manzilflow.company.entity.Company;

public interface UserRepository extends JpaRepository<User, Long> {
    Optional<User> findByEmailIgnoreCase(String email);
    boolean existsByEmailIgnoreCase(String email);
    boolean existsByDriver(Driver driver);
    boolean existsByDriverAndIdNot(Driver driver, Long id);
    Optional<User> findByDriver(Driver driver);
    Optional<User> findByIdAndCompany(Long id, Company company);
    List<User> findAllByCompany(Company company);

    Optional<User> findByCompanyAndPlatformManagedTrue(Company company);
    List<User> findAllByCompanyAndRoleInAndEnabledTrue(Company company, List<Role> roles);
}
