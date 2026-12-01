package com.complaintplatform.common.error;

/**
 * 비즈니스 규칙 위반을 알리는 예외. GlobalExceptionHandler가 ErrorCode의 상태 코드와 메시지로 응답한다.
 */
public class BusinessException extends RuntimeException {

    private final ErrorCode errorCode;

    public BusinessException(ErrorCode errorCode) {
        super(errorCode.getMessage());
        this.errorCode = errorCode;
    }

    public ErrorCode getErrorCode() {
        return errorCode;
    }
}
