package com.migrator.app.repo.account;

import com.migrator.app.core.base.repository.GenericRepo;
import com.migrator.app.entity.account.User;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface UserRepository extends GenericRepo<User, Long> {
    Optional<User> findByUsername(String username);

    boolean existsByUsername(String username);

    boolean existsByEmail(String email);
}
