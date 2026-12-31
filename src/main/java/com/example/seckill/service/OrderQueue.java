package com.example.seckill.service;

import com.example.seckill.dto.OrderMessage;

/**
 * 异步削峰队列抽象：生产用 RabbitMQ，本地用内存阻塞队列（语义等价）
 */
public interface OrderQueue {

    /**
     * 投递异步下单消息
     */
    void publishOrder(OrderMessage message);

    /**
     * 投递超时关单延迟调度
     */
    void scheduleTimeout(OrderMessage message, long delaySeconds);
}
