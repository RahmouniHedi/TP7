package com.exemple.calcul;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(properties = {
        "calcul.max-operande=123",
        "calcul.message=test config",
        "calculatrice.equipe=test team",
        "spring.cloud.config.enabled=false",
        "eureka.client.enabled=false",
        "spring.grpc.server.enabled=false"
})
@AutoConfigureMockMvc
class CalculServiceApplicationTests {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private RequestMappingHandlerMapping requestMappingHandlerMapping;

    @Test
    void contextLoads() {
    }

    @Test
    void configRoutesAreRegisteredWithAndWithoutServicePrefix() {
        var paths = requestMappingHandlerMapping.getHandlerMethods().keySet().stream()
                .flatMap(mapping -> mapping.getPatternValues().stream())
                .toList();

        assertTrue(paths.contains("/calcul-service/calcul/config"));
        assertTrue(paths.contains("/calcul/config"));
    }

    @Test
    void configIsAvailableDirectlyAndThroughTheGatewayPrefix() throws Exception {
        mockMvc.perform(get("/calcul/config"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.service").value("calcul-service"));

        mockMvc.perform(get("/calcul-service/calcul/config"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.service").value("calcul-service"));
    }

    @Test
    void openApiAdvertisesDirectAndGatewayServers() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.servers[0].url").value("/"))
                .andExpect(jsonPath("$.servers[1].url").value("/calcul-service"))
                .andExpect(jsonPath("$.paths['/calcul/config'].get").exists());
    }
}
