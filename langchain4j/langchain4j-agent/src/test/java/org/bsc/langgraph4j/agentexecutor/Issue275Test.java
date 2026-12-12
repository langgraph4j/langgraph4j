package org.bsc.langgraph4j.agentexecutor;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import dev.langchain4j.agent.tool.Tool;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.openai.OpenAiChatModel;
import org.bsc.langgraph4j.GraphInput;
import org.bsc.langgraph4j.RunnableConfig;
import org.bsc.langgraph4j.agent.ConversationContextPolicy;
import org.bsc.langgraph4j.prebuilt.MessagesState;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.junit.jupiter.api.Assertions.*;

class Issue275Test {

    static class Tools {
        @Tool("Return a greeting")
        String greet() {
            return "hello";
        }
    }

    private static final String TOOL_CALL = """
            {"choices":[{"index":0,"finish_reason":"tool_calls","message":{
              "role":"assistant","content":%s,"tool_calls":[
                {"id":"call_1","type":"function","function":{"name":"greet","arguments":"{}"}}]}}]}
            """;
    private static final String ANSWER = """
            {"choices":[{"index":0,"finish_reason":"stop","message":{"role":"assistant","content":"done"}}]}
            """;

    // Request-only adaptation for servers that require content even when tool_calls is present.
    static class RequireToolCallContent implements ConversationContextPolicy<ChatMessage> {
        @Override
        public <S extends MessagesState<ChatMessage>> List<ChatMessage> filter(S state, RunnableConfig config) {
            return state.messages().stream()
                    .map(message -> message instanceof AiMessage ai && ai.hasToolExecutionRequests() && ai.text() == null
                            ? ai.withText("") : message)
                    .toList();
        }
    }

    @ParameterizedTest
    @CsvSource({"false, , ", "true, , ''", "true, checking, checking"})
    void toolFollowUpPreservesCallAndOnlyAddsMissingContentWhenRequested(
            boolean requireContent, String original, String expected) throws Exception {
        var mapper = new ObjectMapper();
        var toolCall = TOOL_CALL.formatted(mapper.writeValueAsString(original));
        var requests = new CopyOnWriteArrayList<JsonNode>();
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/chat/completions", exchange -> {
            try (exchange) {
                requests.add(mapper.readTree(exchange.getRequestBody()));
                var response = (requests.size() == 1 ? toolCall : ANSWER).getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, response.length);
                exchange.getResponseBody().write(response);
            }
        });
        server.start();
        try {
            var model = OpenAiChatModel.builder()
                    .baseUrl("http://127.0.0.1:" + server.getAddress().getPort() + "/v1")
                    .apiKey("test").modelName("local-model").maxRetries(0).build();
            var builder = AgentExecutor.builder().chatModel(model).toolsFromObject(new Tools());
            if (requireContent) {
                builder.conversationContextPolicy(new RequireToolCallContent());
            }
            var state = builder.build().compile()
                    .invoke(GraphInput.args(Map.of("messages", UserMessage.from("Run my test"))), RunnableConfig.empty()).orElseThrow();

            assertEquals("done", state.finalResponse().orElseThrow());
            assertEquals(2, requests.size());
            var messages = requests.get(1).required("messages");
            var assistant = messages.required(2);
            assertEquals("assistant", assistant.path("role").asText());
            assertEquals("call_1", assistant.at("/tool_calls/0/id").asText());
            assertEquals("greet", assistant.at("/tool_calls/0/function/name").asText());
            if (expected != null) {
                assertEquals(expected, assistant.required("content").textValue());
            } else {
                assertFalse(assistant.has("content"));
            }
            assertEquals("tool", messages.at("/3/role").asText());
            assertEquals("call_1", messages.at("/3/tool_call_id").asText());
            assertEquals("hello", messages.at("/3/content").asText());
            assertEquals(original, assertInstanceOf(AiMessage.class, state.messages().get(1)).text());
        } finally {
            server.stop(0);
        }
    }
}
