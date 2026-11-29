package ru.aibuyer.mvp.imports;

import java.util.*;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

@Component
class ImportWorker {
    private final JdbcTemplate db;
    private final TransactionTemplate tx;
    private final ImportRows writer;
    ImportWorker(JdbcTemplate db,TransactionTemplate tx,ImportRows writer) {
        this.db=db; this.tx=tx; this.writer=writer;
    }

    record Pending(long id,long company,CsvFile.Type type,byte[] contents) {}

    @Scheduled(initialDelayString="${app.import.initial-delay-ms:1000}", fixedDelayString="${app.import.poll-ms:1000}")
    public void poll() {
        var pending = db.query("SELECT id,company_id,import_type,contents FROM import_job WHERE status IN ('QUEUED','RUNNING') ORDER BY id LIMIT 1",
                (r,i)->new Pending(r.getLong(1),r.getLong(2),CsvFile.Type.valueOf(r.getString(3)),r.getBytes(4)));
        if (pending.isEmpty()) return;
        var job = pending.get(0);
        try {
            process(job);
        } catch (CsvFile.Invalid invalid) {
            fail(job.id(),invalid.getMessage());
        } catch (RuntimeException ex) {
            LoggerFactory.getLogger(getClass()).error("CSV import {} failed",job.id(),ex);
            fail(job.id(),"INTERNAL_ERROR");
        }
    }

    private void fail(long id,String code) {
        db.update("UPDATE import_job SET status='FAILED',error_code=?,trace_id=?,finished_at=CURRENT_TIMESTAMP WHERE id=? AND status IN ('QUEUED','RUNNING')",
                code,UUID.randomUUID().toString(),id);
    }

    private void process(Pending job) {
        var csv = CsvFile.parse(job.type(),job.contents());
        db.update("UPDATE import_job SET status='RUNNING',total_rows=? WHERE id=? AND status='QUEUED'",csv.rows().size(),job.id());
        int checkpoint = db.queryForObject("SELECT processed_rows FROM import_job WHERE id=?",Integer.class,job.id());
        var seen = new HashSet<List<String>>();
        for (int index=0; index<csv.rows().size(); index++) {
            var row = csv.rows().get(index);
            var fields = ImportRows.fields(csv,row);
            boolean duplicate = !seen.add(ImportRows.key(job.type(),fields));
            if (index < checkpoint) continue;
            final int expected = index;
            tx.executeWithoutResult(ignored -> {
                // Lock and recheck the cursor: another instance may have committed this row.
                var active = db.queryForList("SELECT processed_rows FROM import_job WHERE id=? AND status='RUNNING' FOR UPDATE",Integer.class,job.id());
                if (active.isEmpty() || active.get(0)!=expected) return;
                String counter;
                try {
                    if (duplicate) throw new ImportRows.Invalid("sku","DUPLICATE_ROW");
                    counter = switch (writer.apply(job.company(),job.type(),fields)) {
                        case CREATED -> "created_count";
                        case UPDATED -> "updated_count";
                        case UNCHANGED -> "unchanged_count";
                    };
                } catch (ImportRows.Invalid invalid) {
                    // All row validation precedes the first catalog mutation.
                    db.update("INSERT INTO import_row_error(job_id,row_number,field,code) VALUES(?,?,?,?)",
                            job.id(),row.number(),invalid.field,invalid.getMessage());
                    counter = "error_count";
                }
                db.update("UPDATE import_job SET processed_rows=processed_rows+1,"+counter+"="+counter+"+1 WHERE id=?",job.id());
            });
        }
        db.update("UPDATE import_job SET status=CASE WHEN error_count=0 THEN 'COMPLETED' ELSE 'COMPLETED_WITH_ERRORS' END,finished_at=CURRENT_TIMESTAMP WHERE id=? AND status='RUNNING' AND processed_rows=total_rows",job.id());
    }
}
