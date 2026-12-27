package com.aboff.core.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.orm.jpa.support.OpenEntityManagerInViewInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Keeps the database session open until a request is answered, for every address but those that answer
 * slowly.
 * <p>
 * An open session keeps its database connection. An answer that takes as long as the reader's network
 * needs, or that stays open for half an hour, would take one of few connections away from everybody else. Behind an address in
 * {@link #SLOW_ANSWERS} nothing can be loaded lazily once the service has returned.
 * </p>
 * <p>
 * Spring Boot would do this for every address. It leaves it to this class altogether because the
 * interceptor is declared here, so {@code spring.jpa.open-in-view} has no effect.
 * </p>
 */
@Configuration
public class WebConfig implements WebMvcConfigurer {

    private static final String[] SLOW_ANSWERS = {
            "/api/dh/campaigns/*/journal/pictures/**",
            "/api/dh/campaigns/*/journal/stream"};

    /**
     * Creates the interceptor that opens a database session for a request and closes it at the end.
     *
     * @return the interceptor
     */
    @Bean
    public OpenEntityManagerInViewInterceptor openEntityManagerInViewInterceptor() {
        return new OpenEntityManagerInViewInterceptor();
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addWebRequestInterceptor(openEntityManagerInViewInterceptor()).excludePathPatterns(SLOW_ANSWERS);
    }
}
