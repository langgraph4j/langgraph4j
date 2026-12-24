package org.bsc.langgraph4j.langchain4j.generators;

import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.model.chat.response.StreamingChatResponseHandler;
import org.bsc.langgraph4j.CompileConfig;
import org.bsc.langgraph4j.GraphInput;
import org.bsc.langgraph4j.RunnableConfig;
import org.bsc.langgraph4j.StateGraph;
import org.bsc.langgraph4j.checkpoint.MemorySaver;
import org.bsc.langgraph4j.langchain4j.serializer.std.LC4jStateSerializer;
import org.bsc.langgraph4j.prebuilt.MessagesState;
import org.bsc.langgraph4j.streaming.StreamingOutput;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

import static org.bsc.langgraph4j.GraphDefinition.END;
import static org.bsc.langgraph4j.GraphDefinition.START;
import static org.bsc.langgraph4j.action.AsyncNodeAction.node_async;
import static org.junit.jupiter.api.Assertions.*;

@Timeout(10)
class StreamingChatGeneratorTest {

    private static final UserMessage QUESTION = UserMessage.from("What is 6 * 7?");
    private static final AiMessage ANSWER = AiMessage.from("42");
    private static final ChatResponse RESPONSE = ChatResponse.builder().aiMessage(ANSWER).build();

    private StateGraph<MessagesState<ChatMessage>> calculation(Consumer<StreamingChatResponseHandler> model)
            throws Exception {
        var serializer = new LC4jStateSerializer<MessagesState<ChatMessage>>(MessagesState::new);
        return new StateGraph<>(MessagesState.SCHEMA, serializer)
                .addNode("calculation", node_async(state -> {
                    var generator = StreamingChatGenerator.<MessagesState<ChatMessage>>builder()
                            .startingNode("calculation")
                            .startingState(state)
                            .mapResult(response -> Map.of("messages", response.aiMessage()))
                            .build();
                    model.accept(generator.handler());
                    return Map.of("_stream", generator);
                }))
                .addEdge(START, "calculation");
    }

    @Test
    void summaryWaitsForTheCompleteResponse() throws Exception {
        var pending = new AtomicReference<StreamingChatResponseHandler>();
        var summaryInput = new AtomicReference<List<ChatMessage>>();
        var graph = calculation(handler -> {
            pending.set(handler);
            handler.onPartialResponse("4");
        })
                .addNode("summary", node_async(state -> {
                    summaryInput.set(List.copyOf(state.messages()));
                    return Map.of();
                }))
                .addEdge("calculation", "summary")
                .addEdge("summary", END)
                .compile();

        var input = GraphInput.args(Map.of("messages", QUESTION));
        var chunks = new ArrayList<String>();
        for (var output : graph.stream(input, RunnableConfig.empty())) {
            if (output instanceof StreamingOutput<?> chunk) {
                assertEquals("calculation", chunk.node());
                assertEquals(List.of(QUESTION), output.state().messages());
                if( !chunk.isStreamingEnd() ) {
                    chunks.add(chunk.chunk());
                }
                if (chunks.size() == 1) {
                    // Keep the model open until the consumer actually sees the first token.
                    assertNull(summaryInput.get());
                    pending.get().onPartialResponse("2");
                    pending.get().onCompleteResponse(RESPONSE);
                }
            }
        }
        assertEquals(List.of("4", "2"), chunks);
        assertEquals(List.of(QUESTION, ANSWER), summaryInput.get());
    }

    @Test
    void lastStreamingNodeCheckpointsTheCompletedMessageBeforeEnd() throws Exception {
        var graph = calculation(handler -> {
            handler.onPartialResponse("4");
            handler.onPartialResponse("2");
            handler.onCompleteResponse(RESPONSE);
        })
                .addEdge("calculation", END)
                .compile(CompileConfig.builder().checkpointSaver(new MemorySaver()).releaseThread(false).build());

        var config = RunnableConfig.builder().threadId("example").build();
        var input = GraphInput.args(Map.of("messages", QUESTION));
        var result = graph.invoke(input, config).orElseThrow();
        var checkpoint = graph.getState(config);

        assertEquals("calculation", checkpoint.node());
        assertEquals(END, checkpoint.nextNodeId());
        assertEquals(List.of(QUESTION, ANSWER), checkpoint.state().messages());
        assertEquals(result.messages(), checkpoint.state().messages());
        assertFalse(checkpoint.state().data().containsKey("_stream"));
    }
}
