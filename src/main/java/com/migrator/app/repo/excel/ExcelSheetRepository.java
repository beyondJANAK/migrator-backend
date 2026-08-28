package com.migrator.app.repo.excel;

import com.migrator.app.core.base.repository.GenericRepo;
import com.migrator.app.entity.excel.ExcelSheet;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface ExcelSheetRepository extends GenericRepo<ExcelSheet, Long> {

    @Query(value = """
            select * from excel_sheets s
            where s.excel_source_id = ?1 and s.is_active = true
            order by s.sheet_index
    """, nativeQuery = true)
    List<ExcelSheet> findBySource(Long excelSourceId);

    @Query(value = """
            select * from excel_sheets s
            where s.excel_source_id = ?1 and s.sheet_name = ?2 and s.is_active = true
    """, nativeQuery = true)
    Optional<ExcelSheet> findBySourceAndName(Long excelSourceId, String sheetName);

    @Modifying
    @Query(value = "delete from excel_sheets where excel_source_id = ?1", nativeQuery = true)
    void deleteBySource(Long excelSourceId);
}
