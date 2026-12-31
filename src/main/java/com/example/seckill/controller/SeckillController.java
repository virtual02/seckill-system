package com.example.seckill.controller;

import com.example.seckill.common.ApiResponse;
import com.example.seckill.dto.SeckillRequest;
import com.example.seckill.dto.SeckillResultDTO;
import com.example.seckill.metrics.SeckillMetrics;
import com.example.seckill.service.SeckillService;
import com.example.seckill.service.StockGateway;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import javax.validation.Valid;
import java.util.Map;

/**
 * 秒杀入口：同步只做限流与 Redis 原子预扣，异步返回 QUEUED
 */
@Tag(name = "秒杀接口")
@RestController
@RequestMapping("/api/seckill")
@RequiredArgsConstructor
public class SeckillController {

    private final SeckillService seckillService;
    private final StockGateway stockGateway;
    private final SeckillMetrics metrics;

    @Operation(summary = "执行秒杀")
    @PostMapping("/execute")
    public ApiResponse<SeckillResultDTO> execute(
            @Valid @RequestBody SeckillRequest request,
            @RequestHeader(value = "X-User-Id", required = false) String gatewayUserId) {
        // 生产环境以网关鉴权注入的用户身份为准，不接受客户端自行声明 userId
        if (gatewayUserId != null && !gatewayUserId.trim().isEmpty()) {
            request.setUserId(gatewayUserId.trim());
        }
        return ApiResponse.ok(seckillService.seckill(request));
    }

    @Operation(summary = "查询 Redis 实时剩余库存")
    @GetMapping("/stock")
    public ApiResponse<Map<String, Object>> stock(
            @RequestParam Long activityId, @RequestParam Long skuId) {
        return ApiResponse.ok(java.util.Collections.singletonMap("availableStock",
                stockGateway.getAvailableStock(activityId, skuId)));
    }

    @Operation(summary = "查看秒杀实时指标漏斗")
    @GetMapping("/metrics")
    public ApiResponse<Map<String, Long>> metrics() {
        return ApiResponse.ok(metrics.snapshot());
    }
}
