package com.migrator.app.entity.project;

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

@Getter
@Setter
@Builder
@Entity
@Table(name = "project_members")
@AllArgsConstructor
@NoArgsConstructor
public class ProjectMember extends AuditActiveEntity {

    @Id
    @SequenceGenerator(name = "project_member_seq_gen", sequenceName = "project_member_seq", allocationSize = 1)
    @GeneratedValue(generator = "project_member_seq_gen", strategy = GenerationType.SEQUENCE)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "project_id", nullable = false)
    private Long projectId;

    /** null = every environment in the project. */
    @Column(name = "environment_id")
    private Long environmentId;
}
