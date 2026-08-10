package com.migrator.app.repo.rbac;

import com.migrator.app.core.base.repository.GenericRepo;
import com.migrator.app.entity.rbac.AppModule;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface AppModuleRepository extends GenericRepo<AppModule, Long> {

    @Query(value = "select * from app_modules m where m.code = ?1", nativeQuery = true)
    Optional<AppModule> findByCode(String code);

    /**
     * @param scope the {@code ModuleScope} name; the service passes {@code scope.name()} so the
     *              query stays plain SQL with no expression language in it.
     */
    @Query(value = """
            select * from app_modules m
            where m.is_active = true
              and (cast(?1 as varchar) is null or m.scope = ?1)
            order by m.scope, m.display_order
    """, nativeQuery = true)
    List<AppModule> findActive(String scope);
}
