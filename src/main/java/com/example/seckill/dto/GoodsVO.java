package com.example.seckill.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 商品详情视图（多级缓存对象）
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class GoodsVO {
    private Long skuId;
    private Long activityId;
    private String activityName;
    private String skuCode;
    private String skuName;
    private BigDecimal price;
    private BigDecimal originalPrice;
    private Integer totalStock;
    private Integer stock;
    private LocalDateTime startTime;
    private LocalDateTime endTime;
}
