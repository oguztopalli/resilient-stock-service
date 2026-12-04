package com.oguz.resilientstockservice;

import com.oguz.resilientstockservice.controller.StockController;
import com.oguz.resilientstockservice.service.ExternalStockService;
import com.oguz.resilientstockservice.service.RateLimiterService;
import io.github.bucket4j.distributed.proxy.ProxyManager;
import org.junit.jupiter.api.Test;
import org.redisson.api.RedissonClient;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = "spring.kafka.listener.auto-startup=false")
class ResilientStockServiceApplicationTests {

    @MockitoBean
    private RedissonClient redissonClient;

    @MockitoBean
    private ProxyManager<String> proxyManager;

    @Autowired
    private StockController stockController;

    @Autowired
    private ExternalStockService externalStockService;

    @Autowired
    private RateLimiterService rateLimiterService;

    @Test
    void contextLoads() {
        assertThat(stockController).isNotNull();
        assertThat(externalStockService).isNotNull();
        assertThat(rateLimiterService).isNotNull();
    }
}
