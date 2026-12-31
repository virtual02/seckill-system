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
 * 异步下单消费者：手动 ACK，业务异常拒绝入队避免死循环，由本地消息表补偿任务兜底
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "seckill.mq.backend", havingValue = "rabbitmq")
public class SeckillOrderConsumer {

    private final OrderService orderService;

    @RabbitListener(queues = RabbitMqConfig.CREATE_QUEUE)
    public void consume(OrderMessage message, Channel channel,
                        @Header(AmqpHeaders.DELIVERY_TAG) long deliveryTag) throws IOException {
        try {
            orderService.createOrder(message);
            channel.basicAck(deliveryTag, false);
        } catch (Exception e) {
            log.error("下单消息消费失败, orderNo={}", message.getOrderNo(), e);
            channel.basicNack(deliveryTag, false, false);
        }
    }
}
