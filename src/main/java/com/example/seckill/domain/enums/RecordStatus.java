package com.example.seckill.domain.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 秒杀预扣流水状态（本地消息表）
 */
@Getter
@AllArgsConstructor
public enum RecordStatus {
    PENDING(0, "待发送消息"),
    PROCESSED(1, "已消费生成订单"),
    CANCELLED(2, "已取消");

    private final int code;
    private final String desc;
}
