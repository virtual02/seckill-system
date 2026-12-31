package com.example.seckill.controller;

import com.example.seckill.common.ApiResponse;
import com.example.seckill.dto.GoodsVO;
import com.example.seckill.mapper.SeckillSkuMapper;
import com.example.seckill.service.CacheService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 商品详情查询：走 Caffeine + Redis 多级缓存
 */
@Tag(name = "商品接口")
@RestController
@RequestMapping("/api/goods")
@RequiredArgsConstructor
public class GoodsController {

    private final CacheService cacheService;
    private final SeckillSkuMapper skuMapper;

    @Operation(summary = "查询商品详情（多级缓存）")
    @GetMapping("/{skuId}")
    public ApiResponse<GoodsVO> detail(@PathVariable Long skuId) {
        return ApiResponse.ok(cacheService.getGoods(skuId));
    }

    @Operation(summary = "查询秒杀商品列表")
    @GetMapping
    public ApiResponse<List<com.example.seckill.domain.entity.SeckillSku>> list() {
        return ApiResponse.ok(skuMapper.selectList(null));
    }
}
