package com.exemple.historique;

import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.servers.Server;
import com.exemple.historique.config.HistoriqueParams;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

@SpringBootApplication
@EnableFeignClients
@EnableConfigurationProperties(HistoriqueParams.class)
@OpenAPIDefinition(servers = {
		@Server(url = "/", description = "Direct"),
		@Server(url = "/historique-service", description = "Via Gateway")
})
public class HistoriqueServiceApplication {

	public static void main(String[] args) {
		SpringApplication.run(HistoriqueServiceApplication.class, args);
	}

}
