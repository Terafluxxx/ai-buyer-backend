package ru.aibuyer.mvp.auth;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;

record ApiProblem(String type, String title, int status, String detail, String code,
                  String message, String traceId, List<ApiError.Detail> details) {
    static ApiProblem of(int status, String code, String detail) {
        return of(status, code, detail, List.of());
    }

    static ApiProblem of(int status, String code, String detail, List<ApiError.Detail> details) {
        return new ApiProblem("about:blank", HttpStatus.valueOf(status).getReasonPhrase(), status,
                detail, code, detail, UUID.randomUUID().toString(), details);
    }

    static void write(HttpServletResponse response, ObjectMapper json, ApiProblem problem) throws IOException {
        response.setStatus(problem.status());
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        if (problem.status() == 401) response.setHeader(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
        json.writeValue(response.getOutputStream(), problem);
    }
}
