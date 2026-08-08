package com.migrator.app.feature.account.repo;

import com.migrator.app.common.base.repository.GenericRepo;
import com.migrator.app.feature.account.entity.User;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface UserRepository extends GenericRepo<User, Long> {
    Optional<User> findByUsername(String username);

    boolean existsByUsername(String username);

    boolean existsByEmail(String email);
}
