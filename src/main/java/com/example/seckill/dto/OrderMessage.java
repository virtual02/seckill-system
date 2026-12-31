package com.example.seckill.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.math.BigDecimal;

/**
 * 异步下单消息体：预扣成功后投递 MQ，消费者幂等创建订单
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class OrderMessage implements Serializable {
    private static final long serialVersionUID = 1L;

    private String messageId;
    private String orderNo;
    private Long activityId;
    private Long skuId;
    private String userId;
    private String skuName;
    private BigDecimal amount;
    private Integer quantity;
    private Long createTime;
}
