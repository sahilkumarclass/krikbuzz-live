package com.sahilkumar.krikbuzz.websocket;

import com.sahilkumar.krikbuzz.config.AppProperties;
import com.sahilkumar.krikbuzz.config.ConditionalOnRole;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;
import org.springframework.web.socket.server.standard.ServletServerContainerFactoryBean;

@Configuration
@EnableWebSocket
@ConditionalOnRole("api")
@RequiredArgsConstructor
class WebSocketConfig implements WebSocketConfigurer {

    private final MatchWebSocketHandler handler;
    private final AppProperties props;

    /** Browsers must come from an allowed origin. Clients that send no Origin header are not browsers and may connect. */
    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry handlers) {
        handlers.addHandler(handler, "/ws").setAllowedOrigins(props.frontendOrigins().toArray(String[]::new));
    }

    @Bean
    ServletServerContainerFactoryBean webSocketContainer() {
        ServletServerContainerFactoryBean container = new ServletServerContainerFactoryBean();
        container.setMaxTextMessageBufferSize(1024);
        container.setMaxBinaryMessageBufferSize(1024);
        return container;
    }
}
