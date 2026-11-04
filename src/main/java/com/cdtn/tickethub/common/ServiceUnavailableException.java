package com.cdtn.tickethub.common;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

/** Trả về 503 dạng ProblemDetail, ví dụ khi không gửi được message lên SQS. */
public class ServiceUnavailableException extends ErrorResponseException {

    public ServiceUnavailableException(String detail, Throwable cause) {
        super(HttpStatus.SERVICE_UNAVAILABLE,
                ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE, detail), cause);
    }
}
