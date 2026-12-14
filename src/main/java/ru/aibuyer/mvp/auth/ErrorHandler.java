package ru.aibuyer.mvp.auth;

import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.resource.NoResourceFoundException;

@RestControllerAdvice
public class ErrorHandler {
 private ResponseEntity<ApiProblem> response(ApiProblem problem) {
  var response = ResponseEntity.status(problem.status()).contentType(MediaType.APPLICATION_PROBLEM_JSON);
  if (problem.status() == 401) response.header(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
  return response.body(problem);
 }

 @ExceptionHandler(ApiException.class) ResponseEntity<ApiProblem> business(ApiException e) {
  return response(ApiProblem.of(e.status, e.code, e.getMessage(), e.details));
 }

 @ExceptionHandler(MethodArgumentNotValidException.class) ResponseEntity<ApiProblem> validation(MethodArgumentNotValidException e) {
  var fields = e.getBindingResult().getFieldErrors().stream()
      .map(f -> new ApiError.Detail(f.getField(), "INVALID_VALUE", f.getDefaultMessage())).toList();
  return response(ApiProblem.of(422, "VALIDATION_ERROR", "Проверьте данные запроса", fields));
 }

 @ExceptionHandler(HttpMessageNotReadableException.class) ResponseEntity<ApiProblem> malformed(Exception e) {
  return response(ApiProblem.of(400, "BAD_REQUEST", "Некорректный JSON"));
 }

 @ExceptionHandler(DuplicateKeyException.class) ResponseEntity<ApiProblem> duplicate(Exception e) {
  return response(ApiProblem.of(409, "EMAIL_ALREADY_EXISTS", "Email уже зарегистрирован"));
 }

 @ExceptionHandler(org.springframework.web.HttpMediaTypeNotSupportedException.class) ResponseEntity<ApiProblem> media(Exception e) {
  return response(ApiProblem.of(415, "UNSUPPORTED_MEDIA_TYPE", "Тип содержимого запроса не поддерживается"));
 }

 @ExceptionHandler(org.springframework.web.HttpRequestMethodNotSupportedException.class)
 ResponseEntity<ApiProblem> method(org.springframework.web.HttpRequestMethodNotSupportedException e) {
  var headers = e.getHeaders();
  var problem = ApiProblem.of(405, "BAD_REQUEST", "Метод не поддерживается");
  return ResponseEntity.status(405).headers(headers).contentType(MediaType.APPLICATION_PROBLEM_JSON).body(problem);
 }

 @ExceptionHandler(NoResourceFoundException.class) ResponseEntity<ApiProblem> notFound(Exception e) {
  return response(ApiProblem.of(404, "RESOURCE_NOT_FOUND", "Маршрут API не найден"));
 }

 @ExceptionHandler(org.springframework.web.multipart.MaxUploadSizeExceededException.class) ResponseEntity<ApiProblem> large(Exception e) {
  return response(ApiProblem.of(413, "FILE_TOO_LARGE", "Файл превышает 10 MiB"));
 }

 @ExceptionHandler({org.springframework.web.bind.MissingRequestHeaderException.class,
     org.springframework.web.bind.MissingServletRequestParameterException.class,
     org.springframework.web.multipart.support.MissingServletRequestPartException.class})
 ResponseEntity<ApiProblem> missing(Exception e) {
  return response(ApiProblem.of(400, "BAD_REQUEST", "Отсутствует обязательный параметр"));
 }

 @ExceptionHandler(Exception.class) ResponseEntity<ApiProblem> unexpected(Exception e) {
  var problem = ApiProblem.of(500, "INTERNAL_ERROR", "Внутренняя ошибка");
  LoggerFactory.getLogger(getClass()).error("traceId={}", problem.traceId(), e);
  return response(problem);
 }
}
