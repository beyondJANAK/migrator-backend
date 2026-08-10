package com.migrator.app.repo.rbac;

import com.migrator.app.core.base.repository.GenericRepo;
import com.migrator.app.entity.rbac.AppModule;
import com.migrator.app.enums.rbac.ModuleScope;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface AppModuleRepository extends GenericRepo<AppModule, Long> {

    @Query("select m from AppModule m where m.code = :code")
    Optional<AppModule> findByCode(@Param("code") String code);

    @Query("select m from AppModule m where m.scope = :scope and m.isActive = true order by m.displayOrder asc")
    List<AppModule> findActiveByScope(@Param("scope") ModuleScope scope);

    @Query("select m from AppModule m where m.isActive = true order by m.scope asc, m.displayOrder asc")
    List<AppModule> findAllActive();
}
