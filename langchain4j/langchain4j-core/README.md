# Utilities for langchain4j to langgraph4j integration

- [x] Serializer ( Java Stream based )
- [x] Tools
- [x] Streaming 


### Adding dependency 

**Maven**
```xml
<dependency>
    <groupId>org.bsc.langgraph4j</groupId>
    <artifactId>langgraph4j-langchain4j</artifactId>
    <version>2.0.0-beta3</version>
</dependency>
```

### Stream tokens and pass the complete answer to the next node

For a graph using `MessagesState.SCHEMA`, return the generator from the node
and let `mapResult` supply the state update. Here `model` is a LangChain4j
`StreamingChatModel`.

```java
NodeAction<MessagesState<ChatMessage>> calculation = state -> {
    var generator = StreamingChatGenerator.<MessagesState<ChatMessage>>builder()
            .startingNode("calculation")
            .startingState(state)
            .mapResult(response -> Map.of("messages", response.aiMessage()))
            .build();

    model.chat(state.messages(), generator.handler());
    return Map.of("_stream", generator);
};
```

Register the action with `addNode("calculation", node_async(calculation))`.
The graph recognizes the generator by its value. The key `_stream` is arbitrary.
If you start the model call and return an empty map, the graph has no generator
to wait for.

While iterating over `graph.stream(input, config)`, read each token from
`StreamingOutput.chunk()`. The node name and state on those events come from
`startingNode` and `startingState`. When the model completes, the messages
channel appends the full `AiMessage` once. A downstream summary node can read
it from `state.lastMessage()` without collecting tokens or pausing the graph.

### Read the final answer from a checkpoint

For `START -> calculation -> END`, retain the thread and use the same thread ID
when reading the checkpoint after completion.

```java
var graph = workflow.compile(CompileConfig.builder()
        .checkpointSaver(new MemorySaver())
        .releaseThread(false)
        .build());
var config = RunnableConfig.builder().threadId("example").build();
var input = GraphInput.args(Map.of("messages", UserMessage.from("What is 6 * 7?")));
graph.invoke(input, config).orElseThrow();

var snapshot = graph.getState(config);
var answer = snapshot.state().lastMessage().orElseThrow();
```

The snapshot belongs to `calculation` and its `nextNodeId()` is `END`.
It already contains the completed answer. If you use `graph.stream`, consume
the stream to completion before reading the snapshot.

[StreamingChatGeneratorTest](src/test/java/org/bsc/langgraph4j/langchain4j/generators/StreamingChatGeneratorTest.java)
runs both examples offline with a controlled response handler.
