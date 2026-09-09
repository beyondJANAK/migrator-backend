package com.migrator.app.service.maintenance;

import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Opt-in housekeeping; never removes an active run's recovery or retry information. */
@Service
@RequiredArgsConstructor
@ConditionalOnProperty(name="app.retention.enabled", havingValue="true")
public class RetentionService {
    private final JdbcTemplate jdbc;
    @Value("${app.retention.days:90}") private int days;
    @Scheduled(cron="${app.retention.cron:0 0 3 * * *}")
    @Transactional public void purge() {
        if (days<30) throw new IllegalStateException("Retention must be at least 30 days.");
        jdbc.update("delete from query_history where created_date < current_timestamp - (? * interval '1 day')",days);
        jdbc.update("delete from notifications where read_at is not null and created_date < current_timestamp - (? * interval '1 day')",days);
        jdbc.update("""
            delete from migration_id_map m using migration_runs r
            where m.run_id=r.id and r.rolled_back_at < current_timestamp - (? * interval '1 day')
              and r.status in ('COMPLETED','FAILED','CANCELLED')
              and not exists (select 1 from migration_failed_records f where f.run_id=r.id and f.status in ('OPEN','RETRYING'))
            """, days);
        jdbc.queryForObject("select purge_audit_logs(? * interval '1 day')",Long.class,days);
    }
}
