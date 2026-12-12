package com.reviewbot;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableAsync;

@SpringBootApplication
@EnableAsync
public class ReviewbotApplication {

	public static void main(String[] args) {
		SpringApplication.run(ReviewbotApplication.class, args);
	}

}
