package com.shekhar.ai.studio;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class ShekharAiStudioApplication {

	public static void main(String[] args) {
		SpringApplication.run(ShekharAiStudioApplication.class, args);
	}

}
