package kr.ac.dankook.launch.common.error;

import jakarta.validation.ConstraintViolationException;
import java.util.*;
import org.slf4j.*;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.*;
import org.springframework.web.servlet.resource.NoResourceFoundException;

@RestControllerAdvice
public class GlobalExceptionHandler {
  private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

  private ResponseEntity<ApiError> error(CommonErrorCode code, Map<String, String> fields) {
    return ResponseEntity.status(code.status())
        .body(new ApiError(code.name(), code.message(), Map.of(), fields));
  }

  @ExceptionHandler(BusinessException.class)
  ResponseEntity<ApiError> business(BusinessException e) {
    return ResponseEntity.status(e.code().status())
        .body(new ApiError(e.code().name(), e.getMessage(), e.details(),
            e instanceof InputValidationException input ? input.fields() : Map.of()));
  }

  @ExceptionHandler(MethodArgumentNotValidException.class)
  ResponseEntity<ApiError> validation(MethodArgumentNotValidException e) {
    Map<String, String> fields = new LinkedHashMap<>();
    e.getBindingResult()
        .getFieldErrors()
        .forEach(f -> fields.put(f.getField(), f.getDefaultMessage()));
    return error(CommonErrorCode.INVALID_INPUT, fields);
  }

  @ExceptionHandler(ConstraintViolationException.class)
  ResponseEntity<ApiError> constraint(ConstraintViolationException e) {
    Map<String, String> fields = new LinkedHashMap<>();
    e.getConstraintViolations()
        .forEach(v -> fields.put(v.getPropertyPath().toString(), v.getMessage()));
    return error(CommonErrorCode.INVALID_INPUT, fields);
  }

  @ExceptionHandler({
    HttpMessageNotReadableException.class,
    MethodArgumentTypeMismatchException.class,
    MissingServletRequestParameterException.class
  })
  ResponseEntity<ApiError> invalid(Exception e) {
    return error(CommonErrorCode.INVALID_INPUT, Map.of());
  }

  @ExceptionHandler(PessimisticLockingFailureException.class)
  ResponseEntity<ApiError> busy(Exception e) {
    return error(CommonErrorCode.BUSY, Map.of());
  }

  @ExceptionHandler({NoResourceFoundException.class, NoHandlerFoundException.class})
  ResponseEntity<ApiError> missing(Exception e) {
    return error(CommonErrorCode.NOT_FOUND, Map.of());
  }

  @ExceptionHandler(AccessDeniedException.class)
  ResponseEntity<ApiError> forbidden(Exception e) {
    return error(CommonErrorCode.FORBIDDEN, Map.of());
  }

  @ExceptionHandler(AuthenticationException.class)
  ResponseEntity<ApiError> unauthorized(Exception e) {
    return error(CommonErrorCode.UNAUTHORIZED, Map.of());
  }

  @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
  ResponseEntity<ApiError> method(Exception e) {
    return ResponseEntity.status(405)
        .body(new ApiError("METHOD_NOT_ALLOWED", "지원하지 않는 요청입니다.", Map.of(), Map.of()));
  }

  @ExceptionHandler(Exception.class)
  ResponseEntity<ApiError> unexpected(Exception e) {
    log.error("Unhandled request failure", e);
    return ResponseEntity.internalServerError()
        .body(new ApiError("INTERNAL_ERROR", "서버 오류가 발생했습니다.", Map.of(), Map.of()));
  }
}
