package com.migrator.app.entity.profile;

import com.migrator.app.core.base.entity.AuditActiveEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.SequenceGenerator;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Who may run and manage one profile. */
@Getter
@Setter
@Builder
@Entity
@Table(name = "profile_members")
@AllArgsConstructor
@NoArgsConstructor
public class ProfileMember extends AuditActiveEntity {

    @Id
    @SequenceGenerator(name = "profile_member_seq_gen", sequenceName = "profile_member_seq", allocationSize = 1)
    @GeneratedValue(generator = "profile_member_seq_gen", strategy = GenerationType.SEQUENCE)
    private Long id;

    @Column(name = "profile_id", nullable = false)
    private Long profileId;

    @Column(name = "user_id", nullable = false)
    private Long userId;
}
