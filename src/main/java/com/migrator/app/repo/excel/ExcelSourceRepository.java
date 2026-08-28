package com.migrator.app.repo.excel;

import com.migrator.app.core.base.repository.GenericRepo;
import com.migrator.app.entity.excel.ExcelSource;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface ExcelSourceRepository extends GenericRepo<ExcelSource, Long> {

    @Query(value = """
            select * from excel_sources s
            where s.project_id = ?1 and s.is_active = true
            order by s.id desc
    """, nativeQuery = true)
    List<ExcelSource> findByProject(Long projectId);

    /** Whether any profile still reads from this workbook - checked before it can be removed. */
    @Query(value = """
            select count(*) from migration_profiles p
            where p.excel_source_id = ?1 and p.is_active = true
    """, nativeQuery = true)
    long countProfilesUsing(Long excelSourceId);
}
