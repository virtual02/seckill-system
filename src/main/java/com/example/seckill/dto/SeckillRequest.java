package com.example.seckill.dto;

import lombok.Data;

import javax.validation.constraints.NotBlank;
import javax.validation.constraints.NotNull;

/**
 * 秒杀请求：用户身份由网关鉴权后通过 X-User-Id 注入，不信任客户端明文传参
 */
@Data
public class SeckillRequest {
    @NotNull(message = "活动ID不能为空")
    private Long activityId;

    @NotNull(message = "商品ID不能为空")
    private Long skuId;

    @NotBlank(message = "用户ID不能为空")
    private String userId;
}
