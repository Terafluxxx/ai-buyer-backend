package ru.aibuyer.mvp.imports;

import java.io.IOException;
import java.net.URI;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import jakarta.servlet.http.HttpServletRequest;
import ru.aibuyer.mvp.auth.ApiException;
import ru.aibuyer.mvp.catalog.CatalogService;

@RestController
@RequestMapping("/api/v1/imports")
class ImportController {
    private final ImportJobs jobs;
    ImportController(ImportJobs jobs) { this.jobs = jobs; }

    @PostMapping(consumes="multipart/form-data")
    ResponseEntity<ImportJobs.Job> submit(@AuthenticationPrincipal Jwt jwt,
            @RequestHeader("Idempotency-Key") String key,@RequestParam String type,@RequestParam MultipartFile file,
            org.springframework.web.multipart.MultipartHttpServletRequest request) throws IOException {
        if (request.getQueryString()!=null || request.getParameterMap().size()!=1
                || request.getParameterValues("type").length!=1 || request.getMultiFileMap().size()!=1
                || request.getFiles("file").size()!=1 || java.util.Collections.list(request.getHeaders("Idempotency-Key")).size()!=1)
            throw new ApiException(400,"BAD_REQUEST","Ожидаются поля type и file и один ключ запроса");
        if (file.getSize()>CsvFile.MAX_BYTES) throw new ApiException(413,"FILE_TOO_LARGE","Файл превышает 10 MiB");
        String name = file.getOriginalFilename();
        if (name==null || name.isBlank() || name.indexOf(0)>=0 || name.codePointCount(0,name.length())>255)
            throw ApiException.invalidField("file","Некорректное имя файла");
        UUID uuid;
        CsvFile.Type kind;
        try {
            uuid = UUID.fromString(key);
            if (!uuid.toString().equalsIgnoreCase(key)) throw new IllegalArgumentException();
            kind = CsvFile.Type.valueOf(type);
        } catch (IllegalArgumentException ex) { throw new ApiException(400,"BAD_REQUEST","Некорректный тип импорта или ключ"); }
        var job = jobs.submit(company(jwt),CatalogService.id(jwt.getSubject()),uuid,kind,name,file.getBytes());
        return ResponseEntity.accepted().location(URI.create("/api/v1/imports/"+job.id())).body(job);
    }

    @GetMapping("/{id}")
    ImportJobs.Job get(@AuthenticationPrincipal Jwt jwt,@PathVariable String id,HttpServletRequest request) {
        if (!request.getParameterMap().isEmpty()) throw new ApiException(400,"BAD_REQUEST","Неизвестный параметр");
        return jobs.get(company(jwt),CatalogService.id(id));
    }

    @GetMapping("/{id}/errors")
    Object errors(@AuthenticationPrincipal Jwt jwt,@PathVariable String id,HttpServletRequest request) {
        request.getParameterMap().forEach((key,values)->{
            if ((!key.equals("page") && !key.equals("size")) || values.length!=1) throw new ApiException(400,"BAD_REQUEST","Некорректный параметр");
        });
        int page=CatalogService.number(request.getParameter("page"),0), size=CatalogService.number(request.getParameter("size"),20);
        if (size<1 || size>100) throw new ApiException(400,"BAD_REQUEST","Некорректный размер страницы");
        return jobs.errors(company(jwt),CatalogService.id(id),page,size);
    }

    private long company(Jwt jwt) { return CatalogService.id(jwt.getClaimAsString("companyId")); }
}
