package com.migrator.app.repo.profile;

import com.migrator.app.core.base.repository.GenericRepo;
import com.migrator.app.entity.profile.ProfileMember;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

@Repository
public interface ProfileMemberRepository extends GenericRepo<ProfileMember, Long> {

    @Query(value = """
            select exists(select 1 from profile_members pm
                           where pm.user_id = ?1 and pm.profile_id = ?2 and pm.is_active = true)
    """, nativeQuery = true)
    boolean isAssigned(Long userId, Long profileId);

    @Modifying
    @Query(value = "delete from profile_members where profile_id = ?1 and user_id = ?2", nativeQuery = true)
    void deleteByProfileAndUser(Long profileId, Long userId);

    @Modifying
    @Query(value = "delete from profile_members where profile_id = ?1", nativeQuery = true)
    void deleteAllByProfile(Long profileId);
}
