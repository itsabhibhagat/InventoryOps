package com.InventoryOps.apigateway.config;

import io.netty.channel.ChannelOption;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.reactive.ReactorClientHttpConnector;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.netty.http.client.HttpClient;

import java.time.Duration;

@Configuration
public class WebClientConfig {

    /**
     * Plain direct-URL client for the gateway's own server-to-server call into auth-service
     * ({@code GET /api/v1/me/context}) — not the {@code lb://} load-balanced client used for the
     * proxied routes table. Same reasoning as inventory-service's AuthServiceClient: a bounded
     * connect/read timeout so an unreachable/slow auth-service fails fast (fail-closed) instead of
     * hanging every request indefinitely.
     */
    @Bean
    public WebClient authServiceWebClient(AuthServiceProperties props) {
        HttpClient httpClient = HttpClient.create()
                .option(ChannelOption.CONNECT_TIMEOUT_MILLIS, props.connectTimeoutMs())
                .responseTimeout(Duration.ofMillis(props.readTimeoutMs()));
        return WebClient.builder()
                .baseUrl(props.baseUrl())
                .clientConnector(new ReactorClientHttpConnector(httpClient))
                .build();
    }
}
