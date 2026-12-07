package com.exemple.historique;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
		"historique.max-operations=3",
		"historique.message=test historique",
		"calculatrice.equipe=test team",
		"spring.cloud.config.enabled=false",
		"eureka.client.enabled=false"
})
@AutoConfigureMockMvc
class HistoriqueServiceApplicationTests {

	@Autowired
	private MockMvc mockMvc;

	@Test
	void contextLoads() {
	}

	@Test
	void configIsAvailableDirectly() throws Exception {
		mockMvc.perform(get("/operations/config"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.service").value("historique-service"));
	}

	@Test
	void openApiAdvertisesDirectAndGatewayServers() throws Exception {
		mockMvc.perform(get("/v3/api-docs"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.servers[0].url").value("/"))
				.andExpect(jsonPath("$.servers[1].url").value("/historique-service"))
				.andExpect(jsonPath("$.paths['/operations/config'].get").exists());
	}

}
