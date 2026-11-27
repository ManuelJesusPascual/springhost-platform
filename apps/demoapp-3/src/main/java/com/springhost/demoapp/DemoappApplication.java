package com.springhost.demoapp;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.Map;

@SpringBootApplication
@RestController
public class DemoappApplication {

	public static void main(String[] args) {
		SpringApplication.run(DemoappApplication.class, args);
	}

	@GetMapping("/")
	public Map<String, Object> home() {
		return Map.of(
				"message", "Hello from SpringHost Demo App 3! ⚡",
				"timestamp", LocalDateTime.now(),
				"java_version", System.getProperty("java.version"),
				"spring_boot_version", "4.0.1"
		);
	}

	@GetMapping("/health")
	public Map<String, String> health() {
		return Map.of(
				"status", "UP",
				"timestamp", LocalDateTime.now().toString()
		);
	}

}
