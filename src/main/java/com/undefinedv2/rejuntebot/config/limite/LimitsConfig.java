package com.undefinedv2.rejuntebot.config.limite;

import java.time.Clock;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
class LimitsConfig {

	@Bean
	Clock clock() {
		return Clock.systemUTC();
	}

}
