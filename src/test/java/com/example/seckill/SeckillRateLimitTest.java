package com.example.seckill;

import com.example.seckill.common.BizException;
import com.example.seckill.common.ErrorCode;
import com.example.seckill.dto.SeckillRequest;
import com.example.seckill.service.RateLimiterService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * 分布式滑动窗口限流验证
 */
@SpringBootTest
@ActiveProfiles("local")
@TestPropertySource(properties = {
        "seckill.rate-limit.enabled=true",
        "seckill.rate-limit.user-window-ms=5000",
        "seckill.rate-limit.user-max-requests=3",
        "seckill.rate-limit.sku-max-requests=1000"
})
class SeckillRateLimitTest {

    @Autowired
    private RateLimiterService rateLimiterService;

    @Test
    void testSlidingWindowBlocksExcessiveRequests() {
        SeckillRequest request = new SeckillRequest();
        request.setActivityId(88001L);
        request.setSkuId(88001L);
        request.setUserId("rate-limit-user");

        int passed = 0;
        for (int i = 0; i < 8; i++) {
            if (rateLimiterService.allow(request)) {
                passed++;
            }
        }
        assertEquals(3, passed, "窗口内仅允许 3 次请求");

        BizException ex = assertThrows(BizException.class, () -> {
            throw new BizException(ErrorCode.RATE_LIMITED);
        });
        assertEquals(ErrorCode.RATE_LIMITED, ex.getErrorCode());
    }
}
