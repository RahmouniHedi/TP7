package com.exemple.assistant;

import com.exemple.assistant.agent.CalculatriceAgent;
import org.junit.jupiter.api.Test;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.ai.tool.definition.ToolDefinition;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "spring.cloud.config.enabled=false",
        "eureka.client.enabled=false",
        "spring.ai.mcp.client.enabled=false",
        "spring.ai.openai.api-key=test-key"
})
@AutoConfigureMockMvc
class AssistantServiceApplicationTests {

    @TestConfiguration
    static class TestMcpConfig {
        @Bean
        ToolCallbackProvider testToolCallbackProvider() {
            ToolCallback sommeTool = mock(ToolCallback.class);
            when(sommeTool.getToolDefinition())
                    .thenReturn(ToolDefinition.builder()
                            .name("somme")
                            .description("Addition")
                            .inputSchema("{}")
                            .build());
            return () -> new ToolCallback[]{sommeTool};
        }
    }

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private CalculatriceAgent agent;

    @Test
    void contextLoads() {
    }

    @Test
    void outilsEndpointReturnsDiscoveredToolNames() throws Exception {
        mockMvc.perform(get("/outils"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0]").value("somme"));
    }

    @Test
    void chatEndpointDelegatesToAgentWithDefaultConversation() throws Exception {
        when(agent.repondre("tp7", "Combien font 8 plus 2 ?")).thenReturn("8 + 2 = 10");

        mockMvc.perform(get("/chat").param("question", "Combien font 8 plus 2 ?"))
                .andExpect(status().isOk())
                .andExpect(content().string("8 + 2 = 10"));
    }
}
