package com.example.seckill.domain.enums;

import com.example.seckill.common.ErrorCode;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * Redis Lua 原子预扣脚本返回码
 */
@Getter
@AllArgsConstructor
public enum SeckillCode {
    SUCCESS(1, ErrorCode.SUCCESS),
    SOLD_OUT(0, ErrorCode.SOLD_OUT),
    DUPLICATE(-1, ErrorCode.DUPLICATE_PURCHASE),
    OUT_OF_WINDOW(-2, ErrorCode.ACTIVITY_NOT_STARTED),
    NOT_INITIALIZED(-3, ErrorCode.STOCK_NOT_INITIALIZED);

    private final int code;
    private final ErrorCode errorCode;

    public static SeckillCode of(int code) {
        for (SeckillCode value : values()) {
            if (value.code == code) {
                return value;
            }
        }
        throw new IllegalArgumentException("未知的秒杀返回码: " + code);
    }
}
