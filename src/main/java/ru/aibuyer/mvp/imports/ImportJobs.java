package ru.aibuyer.mvp.imports;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.aibuyer.mvp.auth.ApiError;
import ru.aibuyer.mvp.auth.ApiException;

@Service
class ImportJobs {
    record Job(String id, String type, String status, String fileName, int totalRows, int processedRows,
               int createdCount, int updatedCount, int unchangedCount, int errorCount, ApiError error,
               Instant createdAt, Instant finishedAt) {
        Job accepted() {
            return new Job(id,type,"QUEUED",fileName,0,0,0,0,0,0,null,createdAt,null);
        }
    }
    static final String COLUMNS = "id, import_type, status, file_name, total_rows, processed_rows, created_count, updated_count, unchanged_count, error_count, error_code, trace_id, created_at, finished_at";
    private final JdbcTemplate db;
    private final boolean postgres;
    ImportJobs(JdbcTemplate db) {
        this.db = db;
        postgres = Boolean.TRUE.equals(db.execute((org.springframework.jdbc.core.ConnectionCallback<Boolean>)
                c -> "PostgreSQL".equals(c.getMetaData().getDatabaseProductName())));
    }

    private static Job job(ResultSet r,int index) throws SQLException {
        var finished = r.getTimestamp("finished_at");
        String code = r.getString("error_code");
        return new Job(r.getString("id"),r.getString("import_type"),r.getString("status"),r.getString("file_name"),
                r.getInt("total_rows"),r.getInt("processed_rows"),r.getInt("created_count"),r.getInt("updated_count"),
                r.getInt("unchanged_count"),r.getInt("error_count"),code==null ? null : new ApiError(code,code,r.getString("trace_id"),List.of()),
                r.getTimestamp("created_at").toInstant(),finished==null ? null : finished.toInstant());
    }

    Job get(long company,long id) {
        return db.query("SELECT "+COLUMNS+" FROM import_job WHERE company_id=? AND id=?",ImportJobs::job,company,id)
                .stream().findFirst().orElseThrow(()->new ApiException(404,"RESOURCE_NOT_FOUND","Задание не найдено"));
    }

    @Transactional
    public Job submit(long company,long user,UUID key,CsvFile.Type type,String name,byte[] contents) {
        String digest;
        try { digest = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(contents)); }
        catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
        if (postgres) {
            long lockKey = UUID.nameUUIDFromBytes((company+"/"+user+"/imports/"+key)
                    .getBytes(java.nio.charset.StandardCharsets.UTF_8)).getMostSignificantBits();
            if (!Boolean.TRUE.equals(db.queryForObject("SELECT pg_try_advisory_xact_lock(?)",Boolean.class,lockKey)))
                throw new ApiException(409,"REQUEST_IN_PROGRESS","Повторите запрос через секунду");
        }
        db.queryForObject("SELECT id FROM company WHERE id=? FOR UPDATE",Long.class,company);
        var previous = db.queryForList("SELECT id, digest, import_type FROM import_job WHERE company_id=? AND user_id=? AND request_key=?",company,user,key);
        if (!previous.isEmpty()) {
            var first = previous.get(0);
            if (!digest.equals(first.get("digest")) || !type.name().equals(first.get("import_type")))
                throw new ApiException(409,"IDEMPOTENCY_KEY_REUSED","Ключ использован для другого импорта");
            return get(company,((Number)first.get("id")).longValue()).accepted();
        }
        db.update("INSERT INTO import_job(company_id,user_id,request_key,digest,import_type,file_name,contents) VALUES(?,?,?,?,?,?,?)",
                company,user,key,digest,type.name(),name,contents);
        long id = db.queryForObject("SELECT id FROM import_job WHERE company_id=? AND user_id=? AND request_key=?",Long.class,company,user,key);
        return get(company,id);
    }

    Object errors(long company,long id,int page,int size) {
        var job = get(company,id);
        var items = db.query("SELECT row_number,field,code FROM import_row_error WHERE job_id=? ORDER BY row_number LIMIT ? OFFSET ?",
                (r,i)->Map.of("row",r.getInt(1),"field",r.getString(2),"code",r.getString(3),"message",r.getString(3)),id,size,(long)page*size);
        return Map.of("items",items,"page",page,"size",size,"totalElements",job.errorCount(),"totalPages",(job.errorCount()+size-1)/size);
    }
}
