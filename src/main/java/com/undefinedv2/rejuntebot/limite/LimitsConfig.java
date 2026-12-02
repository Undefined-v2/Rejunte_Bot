package com.undefinedv2.rejuntebot.limite;

import java.time.Clock;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration(proxyBeanMethods = false)
class LimitsConfig {

	@Bean
	Clock clock() {
		return Clock.systemUTC();
	}

	@Bean
	WebMvcConfigurer rateLimitConfigurer(RateLimiter rateLimiter) {
		return new WebMvcConfigurer() {
			@Override
			public void addInterceptors(InterceptorRegistry registry) {
				registry.addInterceptor(new RateLimitInterceptor(rateLimiter))
					.addPathPatterns("/api/chat/messages", "/api/chat/messages/stream");
			}
		};
	}

}
