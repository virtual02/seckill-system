package com.example.seckill.domain.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 订单状态机
 */
@Getter
@AllArgsConstructor
public enum OrderStatus {
    PENDING_PAY(0, "待支付"),
    PAID(1, "已支付"),
    CANCELLED(2, "已取消"),
    EXPIRED(3, "已超时关闭");

    private final int code;
    private final String desc;
}
