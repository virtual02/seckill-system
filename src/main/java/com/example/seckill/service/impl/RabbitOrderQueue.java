package com.example.seckill.service.impl;

import com.example.seckill.config.RabbitMqConfig;
import com.example.seckill.dto.OrderMessage;
import com.example.seckill.service.OrderQueue;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

/**
 * RabbitMQ 削峰实现：
 *   - 下单消息走 confirm 机制，发送失败由本地消息表补偿任务重投
 *   - 超时消息走 TTL + 死信队列，避免轮询扫描数据库
 */
@Slf4j
@Service
@RequiredArgsConstructor
@ConditionalOnProperty(name = "seckill.mq.backend", havingValue = "rabbitmq")
public class RabbitOrderQueue implements OrderQueue {

    private final RabbitTemplate rabbitTemplate;

    @Override
    public void publishOrder(OrderMessage message) {
        rabbitTemplate.convertAndSend(
                RabbitMqConfig.EXCHANGE,
                RabbitMqConfig.CREATE_ROUTING,
                message,
                msg -> {
                    msg.getMessageProperties().setMessageId(message.getMessageId());
                    return msg;
                },
                new CorrelationData(message.getMessageId()));
        log.debug("下单消息已投递, orderNo={}", message.getOrderNo());
    }

    @Override
    public void scheduleTimeout(OrderMessage message, long delaySeconds) {
        rabbitTemplate.convertAndSend(RabbitMqConfig.EXCHANGE, RabbitMqConfig.DELAY_ROUTING, message);
        log.debug("超时关单延迟消息已投递, orderNo={}, delay={}s", message.getOrderNo(), delaySeconds);
    }
}
