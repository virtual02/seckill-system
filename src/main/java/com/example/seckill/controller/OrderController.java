package com.example.seckill.controller;

import com.example.seckill.common.ApiResponse;
import com.example.seckill.domain.entity.SeckillOrder;
import com.example.seckill.mapper.SeckillOrderMapper;
import com.example.seckill.service.OrderService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 订单查询与模拟支付：前端凭 orderNo 轮询异步下单结果
 */
@Tag(name = "订单接口")
@RestController
@RequestMapping("/api/orders")
@RequiredArgsConstructor
public class OrderController {

    private final OrderService orderService;
    private final SeckillOrderMapper orderMapper;

    @Operation(summary = "根据订单号查询订单状态")
    @GetMapping("/{orderNo}")
    public ApiResponse<SeckillOrder> detail(@PathVariable String orderNo) {
        return ApiResponse.ok(orderService.getByOrderNo(orderNo));
    }

    @Operation(summary = "查询用户订单列表")
    @GetMapping
    public ApiResponse<List<SeckillOrder>> list(@RequestParam String userId) {
        return ApiResponse.ok(orderMapper.selectList(
                new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<SeckillOrder>()
                        .eq(SeckillOrder::getUserId, userId)
                        .orderByDesc(SeckillOrder::getCreateTime)));
    }

    @Operation(summary = "模拟支付")
    @PostMapping("/{orderNo}/pay")
    public ApiResponse<Void> pay(@PathVariable String orderNo) {
        orderService.payOrder(orderNo);
        return ApiResponse.ok();
    }
}
