package com.example.seckill.common;

import lombok.Getter;

/**
 * 业务异常（携带可预期的错误码，避免用异常做正常秒杀结果分支）
 */
@Getter
public class BizException extends RuntimeException {
    private final ErrorCode errorCode;

    public BizException(ErrorCode errorCode) {
        super(errorCode.getMessage());
        this.errorCode = errorCode;
    }

    public BizException(ErrorCode errorCode, String message) {
        super(message);
        this.errorCode = errorCode;
    }
}
