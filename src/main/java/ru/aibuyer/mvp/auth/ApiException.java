package ru.aibuyer.mvp.auth;

import java.util.List;

public class ApiException extends RuntimeException {
    final int status;
    final String code;
    final List<ApiError.Detail> details;

    public ApiException(int status, String code, String message) {
        this(status, code, message, List.of());
    }

    private ApiException(int status, String code, String message, List<ApiError.Detail> details) {
        super(message);
        this.status = status;
        this.code = code;
        this.details = details;
    }

    public static ApiException invalidField(String field, String message) {
        return new ApiException(422, "VALIDATION_ERROR", message,
                List.of(new ApiError.Detail(field, "INVALID_VALUE", message)));
    }
}
