package com.example.seckill.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 秒杀结果：异步模式下返回 QUEUED，前端凭 orderNo 轮询订单状态
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SeckillResultDTO {
    private String orderNo;
    private Long activityId;
    private Long skuId;
    private String userId;
    private String status;
    private String message;
}
