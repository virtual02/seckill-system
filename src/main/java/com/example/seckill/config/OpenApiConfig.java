package com.example.seckill.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Springdoc / OpenAPI 3 接口文档
 */
@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI seckillOpenAPI() {
        return new OpenAPI().info(new Info()
                .title("高并发秒杀系统 API")
                .version("1.0.0")
                .description("Redis Lua 原子预扣 + MQ 异步削峰 + 幂等下单 + 超时关单"));
    }
}
