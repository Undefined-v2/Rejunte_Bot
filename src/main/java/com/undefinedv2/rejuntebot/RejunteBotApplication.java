package com.undefinedv2.rejuntebot;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class RejunteBotApplication {

	public static void main(String[] args) {
		SpringApplication.run(RejunteBotApplication.class, args);
	}

}
