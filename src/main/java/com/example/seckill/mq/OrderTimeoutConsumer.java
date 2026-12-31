package com.example.seckill.mq;

import com.example.seckill.config.RabbitMqConfig;
import com.example.seckill.dto.OrderMessage;
import com.example.seckill.service.OrderService;
import com.rabbitmq.client.Channel;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.support.AmqpHeaders;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.stereotype.Component;

import java.io.IOException;

/**
 * 死信队列消费者：订单超时未支付，关闭订单并回补库存
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "seckill.mq.backend", havingValue = "rabbitmq")
public class OrderTimeoutConsumer {

    private final OrderService orderService;

    @RabbitListener(queues = RabbitMqConfig.TIMEOUT_QUEUE)
    public void consume(OrderMessage message, Channel channel,
                        @Header(AmqpHeaders.DELIVERY_TAG) long deliveryTag) throws IOException {
        try {
            orderService.closeExpiredOrder(message);
            channel.basicAck(deliveryTag, false);
        } catch (Exception e) {
            log.error("超时关单消息消费失败, orderNo={}", message.getOrderNo(), e);
            channel.basicNack(deliveryTag, false, false);
        }
    }
}
