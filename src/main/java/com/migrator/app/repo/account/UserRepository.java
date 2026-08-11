package com.migrator.app.repo.account;

import com.migrator.app.core.base.repository.GenericRepo;
import com.migrator.app.entity.account.User;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface UserRepository extends GenericRepo<User, Long> {

    /** Login lookup - active users only, so a deactivated account cannot authenticate. */
    @Query(value = "select * from users u where u.username = ?1 and u.is_active = true", nativeQuery = true)
    Optional<User> findByUsername(String username);

    /**
     * Uniqueness checks span inactive rows too: usernames and emails stay reserved after a soft
     * delete, otherwise a new user could inherit a deleted one's audit history.
     */
    @Query(value = "select * from users u where u.username = ?1", nativeQuery = true)
    Optional<User> findAnyByUsername(String username);

    @Query(value = "select * from users u where u.email ilike ?1", nativeQuery = true)
    Optional<User> findAnyByEmail(String email);
}
