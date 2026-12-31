package com.example.seckill.config;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * RabbitMQ 拓扑：
 *   下单队列：预扣成功 -> seckill.order.create.queue -> 幂等落订单
 *   延迟队列：TTL + 死信交换机 -> seckill.order.timeout.queue -> 超时关单与库存回补
 */
@Configuration
@ConditionalOnProperty(name = "seckill.mq.backend", havingValue = "rabbitmq")
public class RabbitMqConfig {

    public static final String EXCHANGE = "seckill.order.exchange";
    public static final String CREATE_QUEUE = "seckill.order.create.queue";
    public static final String DELAY_QUEUE = "seckill.order.delay.queue";
    public static final String TIMEOUT_QUEUE = "seckill.order.timeout.queue";
    public static final String CREATE_ROUTING = "seckill.order.create";
    public static final String DELAY_ROUTING = "seckill.order.delay";
    public static final String TIMEOUT_ROUTING = "seckill.order.timeout";

    @Bean
    public DirectExchange seckillOrderExchange() {
        return new DirectExchange(EXCHANGE, true, false);
    }

    @Bean
    public Queue createOrderQueue() {
        return QueueBuilder.durable(CREATE_QUEUE).build();
    }

    @Bean
    public Queue delayOrderQueue(SeckillProperties properties) {
        return QueueBuilder.durable(DELAY_QUEUE)
                .ttl((int) (properties.getOrderTimeoutSeconds() * 1000))
                .deadLetterExchange(EXCHANGE)
                .deadLetterRoutingKey(TIMEOUT_ROUTING)
                .build();
    }

    @Bean
    public Queue timeoutOrderQueue() {
        return QueueBuilder.durable(TIMEOUT_QUEUE).build();
    }

    @Bean
    public Binding createOrderBinding(Queue createOrderQueue, DirectExchange seckillOrderExchange) {
        return BindingBuilder.bind(createOrderQueue).to(seckillOrderExchange).with(CREATE_ROUTING);
    }

    @Bean
    public Binding delayOrderBinding(Queue delayOrderQueue, DirectExchange seckillOrderExchange) {
        return BindingBuilder.bind(delayOrderQueue).to(seckillOrderExchange).with(DELAY_ROUTING);
    }

    @Bean
    public Binding timeoutOrderBinding(Queue timeoutOrderQueue, DirectExchange seckillOrderExchange) {
        return BindingBuilder.bind(timeoutOrderQueue).to(seckillOrderExchange).with(TIMEOUT_ROUTING);
    }
}
