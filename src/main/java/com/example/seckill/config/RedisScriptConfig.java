package com.example.seckill.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.script.DefaultRedisScript;

/**
 * 预编译 Lua 脚本：每次执行通过 SHA 缓存复用，避免重复传输脚本体
 */
@Configuration
public class RedisScriptConfig {

    @Bean
    public DefaultRedisScript<Long> seckillScript() {
        return loadLongScript("lua/seckill.lua");
    }

    @Bean
    public DefaultRedisScript<Long> rateLimitScript() {
        return loadLongScript("lua/rate_limit.lua");
    }

    @Bean
    public DefaultRedisScript<Long> releaseStockScript() {
        return loadLongScript("lua/release_stock.lua");
    }

    /**
     * Lettuce 执行 Lua 返回整数时必须使用 Long 结果类型，
     * 使用 Integer 会触发 ValueOutput does not support set(long)
     */
    private DefaultRedisScript<Long> loadLongScript(String location) {
        DefaultRedisScript<Long> script = new DefaultRedisScript<>();
        script.setLocation(new ClassPathResource(location));
        script.setResultType(Long.class);
        return script;
    }
}
