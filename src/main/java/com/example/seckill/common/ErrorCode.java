package com.example.seckill.common;

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 统一业务错误码
 */
@Getter
@AllArgsConstructor
public enum ErrorCode {
    SUCCESS(0, "success"),
    PARAM_ERROR(400, "参数校验失败"),
    RATE_LIMITED(429, "请求过于频繁，请稍后重试"),
    ACTIVITY_NOT_FOUND(1001, "秒杀活动不存在"),
    SKU_NOT_FOUND(1002, "秒杀商品不存在"),
    SOLD_OUT(1003, "手慢了，商品已售罄"),
    DUPLICATE_PURCHASE(1004, "每人限购一件，请勿重复下单"),
    ACTIVITY_NOT_STARTED(1005, "活动尚未开始"),
    ACTIVITY_ENDED(1006, "活动已结束"),
    STOCK_NOT_INITIALIZED(1007, "库存尚未预热，请稍后重试"),
    ORDER_NOT_FOUND(1008, "订单不存在"),
    ORDER_CREATE_FAILED(1009, "订单创建失败"),
    SYSTEM_ERROR(500, "系统繁忙，请稍后重试");

    private final int code;
    private final String message;
}
