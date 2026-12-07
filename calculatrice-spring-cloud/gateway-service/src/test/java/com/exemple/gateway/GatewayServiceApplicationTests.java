package com.exemple.gateway;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.cloud.gateway.discovery.DiscoveryLocatorProperties;
import org.springframework.context.ApplicationContext;
import org.springframework.core.env.Environment;
import org.springframework.test.web.reactive.server.WebTestClient;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
        "management.endpoint.gateway.access=unrestricted",
        "management.endpoints.web.exposure.include=gateway,health,info",
        "eureka.client.enabled=false"
    })
class GatewayServiceApplicationTests {

    @LocalServerPort
    private int port;

    @Autowired
    private ApplicationContext applicationContext;

    @Autowired
    private DiscoveryLocatorProperties discoveryLocatorProperties;

    @Autowired
    private Environment environment;

    @Test
    void testActuatorRoutes() {
        try {
            Class<?> endpoint = Class.forName("org.springframework.cloud.gateway.actuate.GatewayControllerEndpoint");
            System.out.println("Is GatewayControllerEndpoint bean present: " + applicationContext.getBeanNamesForType(endpoint).length);
        } catch (ClassNotFoundException e) {
            System.out.println("GatewayControllerEndpoint NOT found: " + e.getMessage());
        }

        WebTestClient client = WebTestClient.bindToServer()
                .baseUrl("http://localhost:" + port)
                .build();

        client.get()
                .uri("/actuator")
                .exchange()
                .expectBody(String.class)
                .consumeWith(response -> {
                    System.out.println("Actuator /actuator response: " + response.getResponseBody());
                });

        client.get()
                .uri("/actuator/gateway/routes")
                .exchange()
                .expectStatus().isOk();
    }

    @Test
    void dynamicDiscoveryAndSwaggerUrlsAreConfigured() {
        assertTrue(discoveryLocatorProperties.isEnabled());
        assertTrue(discoveryLocatorProperties.isLowerCaseServiceId());
        assertEquals("/calcul-service/v3/api-docs",
                environment.getProperty("springdoc.swagger-ui.urls[0].url"));
        assertEquals("/historique-service/v3/api-docs",
                environment.getProperty("springdoc.swagger-ui.urls[1].url"));
        assertEquals("/assistant-service/v3/api-docs",
                environment.getProperty("springdoc.swagger-ui.urls[2].url"));
    }
}
