# 🦜🕸️ LangGraph4j Core

This conceptual guide covers graph construction, state updates, execution, and persistence.

## Graphs

At its core, LangGraph4j models agent workflows as graphs. You define the behavior of your agents using three key components:

1. [State](#state): A shared data structure that represents the current snapshot of your application. It is represented by an [AgentState] object.

2. [Nodes](#nodes): A **Functional Interface** ([AsyncNodeAction])  that encode the logic of your agents. They receive the current `State` as input, perform some computation or side-effect, and return a request for  updated `State`.

3. [Edges](#edges): A **Functional Interface**  ([AsyncCommandAction]) that determine which `Node` to execute next based on the current `State`. They can be conditional branches or fixed transitions.
   > It also can equest for  updated `State` 👀.

By composing `Nodes` and `Edges`, you can create complex, looping workflows that evolve the `State` over time. The real power, though, comes from how LangGraph4j manages that `State`.
To emphasize: `Nodes` and `Edges` are like functions - they can contain an LLM or just Java code.

In short: _nodes do the work. edges tell what to do next_.


### StateGraph

The [StateGraph] class is the main graph class to uses. This is parameterized by a user defined `State` object.

 <a id="compiling-your-graph"></a>

### Compile your graph

To build your graph, you first define the [state](#state), you then add [nodes](#nodes) and [edges](#edges), and then you compile it. What exactly is compiling your graph and why is it needed?

Compiling is a pretty simple step. It provides a few basic checks on the structure of your graph (no orphaned nodes, etc). It is also where you can specify runtime args like [checkpointers](#checkpoint-saver) and [Interruptions](#interruptions). You compile your graph by just calling the `.compile` method:

```java
CompileConfig compileConfig = ....
// compile your graph
var graph = graphBuilder.compile( CompileConfig );
```

‼️ You **MUST** compile your graph before you can use it.

#### CompileConfig

The [CompileConfig] class allows you to pass configuration parameters that control runtime behaviors of your graph. You build a configuration using the builder pattern and pass it to the `.compile()` method.

```java
var compileConfig = CompileConfig.builder()
                    .checkpointSaver(mySaver)
                    .recursionLimit(50)
                    .interruptBefore("nodeA", "nodeB")
                    .build();

var graph = graphBuilder.compile(compileConfig);
```

##### Configuration Attributes

| Attribute | Type | Default | Description |
| --------- | ---- | ------- | ----------- |
| **checkpointSaver** | `BaseCheckpointSaver` | `null` | The checkpoint saver implementation for persisting graph state across executions. Required for stateful features like human-in-the-loop workflows and resuming interrupted graphs. See [Checkpointer](#checkpoint-saver) section for more details. |
| **interruptBefore** | `Set<String>` | empty | Node names where the graph should pause **before** executing the node. Useful for inspecting state before a node runs or for getting human approval before proceeding. |
| **interruptsAfter** | `Set<String>` | empty | Node names where the graph should pause **after** executing the node. Useful for inspecting results after a node completes or for user feedback. |
| **interruptBeforeEdge** | `boolean` | `false` | If `true`, interruptions at a node occur **after** it executes but **before** any conditional edges are evaluated. This allows inspecting the state before the graph branches to the next node. |
| **recursionLimit** | `int` | `25` | Default maximum number of execution steps allowed for each graph invocation. Prevents infinite loops by raising an error if the limit is exceeded. A `RunnableConfig` recursion limit overrides this default for one invocation. |
| **releaseThread** | `boolean` | `true` | If `true`, when the graph execution ends the checkpointer releases the current thread: its checkpoints are moved into a [BaseCheckpointSaver.Tag] and are no longer returned by `getState`, `lastStateOf` or `getStateHistory` for that thread. Set it to `false` to keep them, for example to inspect the history or to update the state and run the graph again. |
| **graphId** | `String` | `null` | Optional identifier for the graph. Useful for logging, monitoring, or distinguishing between multiple graph instances. It will available through `RunnableConfig.graphId()`|



### Execute your graph

Once you have compiled your graph, you can execute it in two different modes: **synchronous** and **asynchronous**.

#### Synchronous Execution

For synchronous execution, use the [execute] method to run the graph and get the final result directly:

```java
var config = RunnableConfig.builder()
                          .threadId("thread-1")
                          .build();

Optional<State> state = graph.invoke( GraphInput.noArgs(), config);
System.out.println( state.orElse(null) );

Optional<NodeOutput<State>> output = graph.invokeFinal(GraphInput.noArgs(), config);
System.out.println( output.orElse(null) );

```

The `invoke()` method blocks until the graph completes and returns the final state of the graph.
The `invokeFinal()` method blocks until the graph completes and returns the final node output of the graph.

#### Asynchronous Execution

For more detailed visibility into the execution flow, use the [stream] method which returns an [AsyncGenerator] that allows you to iterate over each step executed in the workflow:

```java
var config = RunnableConfig.builder()
                          .threadId("thread-1")
                          .build();

compiledGraph.stream(inputs, config) // start streaming outputs from the graph execution
        .forEachAsync( output -> // process each output as it is produced
            System.out.println("Step executed: " + output))
        .thenApply( GraphResult::from ) // holds final result in GraphResult
        .thenAccept( result -> { // process the final result
            if (result.isStateDataOrCheckpointSaverTag()) {
                System.out.println("Final state: " + result.asStateDataOrLastCheckpointStateData());
            } else if (result.isInterruptionMetadata()) {
                System.out.println("Graph interrupted: " + result.asInterruptionMetadata());
            }
        });
```

The `stream()` method returns an `AsyncGenerator` that yields the state updates after each node execution. This is particularly useful for:

- **Streaming updates**: Monitor intermediate states as the workflow progresses
- **Real-time feedback**: Display each step to users as it executes
- **Debugging**: Inspect how the state evolves throughout execution
- **Interruption handling**: Access interruption metadata when interruption are triggered

You can also retrieve the final result value from the generator, for details take a look to [GraphResult](#graphresult) section:

#### RunnableConfig

The [RunnableConfig] class carries configuration parameters through graph execution, making runtime information available to both nodes ([AsyncNodeActionWithConfig]) and conditional edges ([AsyncCommandAction]). This allows you to pass context-specific data and control execution behavior at runtime without modifying the graph structure.

You provide a `RunnableConfig` when invoking the graph:

```java
var config = RunnableConfig.builder()
                          .threadId("user-123")
                          .streamMode(CompiledGraph.StreamMode.UPDATES)
                          .recursionLimit(50)
                          .putMetadata("userId", "user-123")
                          .putMetadata("model", "gpt-4")
                          .build();

graph.stream(inputs, config);
```

##### Configuration Builder

| Method |Description |
| --------- | ----------- |
| `threadId( String )` | A unique identifier for the execution thread/session. Essential for checkpoint-based persistence, as it groups related executions together. Allows resuming interrupted graphs or maintaining conversation history. |
| `checkPointId( String ) ` | Specific checkpoint identifier within a thread. Useful for resuming execution from a specific point rather than from the beginning. It is managed by checkpoint saver|
| `nextNode( String )` | Specifies which node should execute next. Primarily used internally by the graph engine when resuming interrupted executions. |
| `streamMode( CompiledGraph.StreamMode )` | Controls how results are streamed during execution. The default is `VALUES`; `SNAPSHOTS` is also available when checkpoint snapshots are required. |
| `recursionLimit( Integer )` | Optional maximum number of execution steps for this invocation. When absent, the graph uses its configured default. The builder rejects values less than or equal to zero. |
| `streamExecutor( Executor )` | Optional executor that runs the graph execution loop, inherited by compiled subgraphs; defaults to `CompletableFuture`'s async executor. An executor that captures thread-bound state on submission (MDC, tracing) carries it into nodes. The loop blocks while subgraphs run on the same executor, so avoid bounded pools: prefer a cached, virtual-thread or `ForkJoinPool` executor. |
| `addParallelNodeExecutor( String nodeId, Executor)` stores an internal executor under a generated key in the form `__PARALLEL__(nodeId)`. Use that helper rather than writing the key directly.|
| `disableCloneState()` | Disables state cloning during graph running|
| `putMetadata( String key, Object value )` | Add or replace a custom metadata entry to the configuration. |
| `addMetadata( String key, Object value )` | Adds a custom metadata entry to the configuration. Raise an error if key already exists. |

##### Reserved attributes' metadata

`RunnableConfig` provides metadata entries that are reserved by the runtime and should not be overwritten:

| Metadata key | Value type | Accessor | Purpose |
| ------------------ | ---- | ---- | ------- |
| `LG4j_STUDIO_MDK` | `Boolean` | `config.isRunningInStudio()` | Internal flag indicating that the graph is running in Studio. |
| `LG4j_NODE_ID` | `String` | `config.nodeId()` | Current executing node ID, injected by the runtime. |
| `LG4j_GRAPH_PATH` | `GraphPath` | `config.graphPath()` *(deprecated)* | Legacy graph/subgraph path for nested executions. Use `nodePath()` for the current node path. |
| `LG4j_GRAPH_NODE_PATH` | `GraphPath` | `config.nodePath()` | Current node path within the graph hierarchy. |
| `LG4j_GRAPH_ID` | `String` | `config.graphId()` | Effective graph ID propagated at runtime for tracing and logging. |
| `LG4j_SUBGRAPH_UPDATE_DATA` | `Map<String, Object>` | Internal | Subgraph resume/update data. Do not use in application metadata. |
| `LG4J_CUSTOM_DISPATCHER` | `GraphDefinition.Dispatcher` | `config.customDispatcher()` | Internal dispatcher used to dispatch custom node output by node action. |
| `LG4j_DISABLE_CLONE_STATE` | `Boolean` | `config.isCloneStateDisabled()` | Disables state cloning when set to `true`; exposed state may then reflect subsequent mutations. |

##### Accessing RunnableConfig in Nodes and Edges

Since nodes and edges are functional interfaces, you can access the configuration through:

**In AsyncNodeActionWithConfig:**

```java
AsyncNodeActionWithConfig<MyState> node = (state, config) -> {
    // Access thread ID
    var threadId = config.threadId().orElse("default");

    // Access metadata
    String userId = (String) config.metadata("userId").orElse("anonymous");
    String model = (String) config.metadata("model").orElse("gpt-3.5");

    // Access optional graph ID
    var graphId = config.graphId();

    // Use configuration in your logic
    System.out.printf("Executing for user: %s with model: %s%n", userId, model);

    return Map.of("result", "processed");
};
```

**In AsyncCommandAction (conditional edges):**

```java
AsyncCommandAction<MyState> router = (state, config) -> {
    String userId = (String) config.metadata("userId").orElse("anonymous");

    // Route based on runtime configuration
    if ("premium-user".equals(userId)) {
        return "premium-path";
    } else {
        return "standard-path";
    }
};
```

##### Common Use Cases

- **User Context**: Pass user ID, tenant ID, or organizational context through execution
- **Feature Flags**: Enable/disable features at runtime via metadata
- **Model Selection**: Choose different LLM models based on metadata
- **Logging & Monitoring**: Use `graphId()` and `threadId()` for tracing and debugging
- **Session Resumption**: Use `threadId()` to fetch and resume previous execution state
- **Concurrent Control**: Configure custom executors for parallel nodes via metadata

##### Building RunnableConfig

```java
// Minimal configuration
var config = RunnableConfig.builder()
                          .threadId("thread-1")
                          .build();

// Rich configuration with metadata
var config = RunnableConfig.builder()
                          .threadId("conversation-user-123")
                          .streamMode(CompiledGraph.StreamMode.UPDATES)
                          .putMetadata("userId", "user-123")
                          .putMetadata("tenantId", "org-456")
                          .putMetadata("llmModel", "gpt-4-turbo")
                          .putMetadata("isVip", true)
                          .build();

```

#### GraphResult

The final result returned by `AsyncGenerator` from the [stream] method is a generic `Object` that can contain different types of values depending on what was yielded during the graph execution. Rather than constantly checking the type with `instanceof`, LangGraph4j provides the [GraphResult] utility class to safely identify and retrieve the correct result type.

##### Result Types

The [GraphResult] class exposes the kind of result through `type()` and can wrap the following types:

| Type | Description |
| ---- | ----------- |
| **STATE_DATA** | A `Map<String, Object>` representing the state snapshot. The data is filtered by the graph's output schema when retrieved with `asStateData()`. |
| **CHECKPOINT_SAVER_TAG** | A [BaseCheckpointSaver.Tag] object representing a checkpoint identifier and metadata. `asStateData()` returns the state of its last checkpoint, so it can be handled like `STATE_DATA`. |
| **INTERRUPTION_METADATA** | An `InterruptionMetadata` object indicating that the graph execution was interrupted. This contains information about why the graph was interrupted and the state at the interruption point. |
| **CANCELLED** | Indicates that the graph execution was cancelled. |
| **EMPTY** | Indicates no result was produced (typically when the stream yields null). |
| **NODE_OUTPUT** | *(deprecated, for removal)* A `NodeOutput` object. The graph doesn't return it anymore: use `STATE_DATA` or `CHECKPOINT_SAVER_TAG` instead. |

##### Using GraphResult

Instead of manually checking types, use [GraphResult] to safely extract the result:

```java
// Get the final result direct from the generator
graph.stream( inputs, config)
     .forEachAsync( output -> System.out.println("Step executed: " + output))
     .thenApply( GraphResult::from ) // holds final result in GraphResult
     .thenAccept( result -> { // process the final result

        if ( result.isEmpty() ) {  // result.type() == GraphResult.Type.EMPTY
            System.out.println("result is empty");
        }
        else if ( result.isCancelled() ) { // result.type() == GraphResult.Type.CANCELLED
            System.out.println("graph execution cancelled");
        }
        else if( result.isInterruptionMetadata() ) { // result.type() == GraphResult.Type.INTERRUPTION_METADATA
            InterruptionMetadata<?> metadata = result.asInterruptionMetadata();
            System.out.printf("Graph completed with interruption: %s%n", metadata);
        }
        else if ( result.isStateData() ) { // result.type() == GraphResult.Type.STATE_DATA || result.type() == GraphResult.Type.CHECKPOINT_SAVER_TAG
            Map<String, Object> state = result.asStateData();
            System.out.printf("Graph completed with state: %s%n", state);
        }
     });
```

The [GraphResult] class provides type-safe methods to check (`isStateData()`, `isCheckpointSaverTag()`, `isInterruptionMetadata()`, `isCancelled()`, `isEmpty()`) and retrieve (`asStateData()`, `asCheckpointSaverTag()`, `asInterruptionMetadata()`, `asLastCheckpointStateData()`) each result type, preventing casting errors and making your code more maintainable.

When the result is created through the graph, `asState()` also builds a typed agent state using the graph's state factory.
```java
    if ( result.isStateData() ) {
        MyCustomState state = result.asState();
        System.out.printf("Graph completed with typed state: %s%n", state);
    }
```

!!! note "Deprecated methods"
> `isStateDataOrCheckpointSaverTag()`, `asStateDataOrLastCheckpointStateData()`, `isNodeOutput()` and `asNodeOutput()` are deprecated since 1.9.8 and marked for removal:
> use `isStateData()` and `asStateData()` instead.

### Input/Output Mapper

Input/output mappers define which state data enters and leaves a graph. They are useful for exposing only an agent's result while keeping its working fields internal, and for controlling which fields pass between a parent graph and a [compiled subgraph](subgraph.md#as-a-compiled-graph).
See [issue #306](https://github.com/langgraph4j/langgraph4j/issues/306) for the feature discussion.

Mappers are available since **1.9.10**. Configure them on `StateGraph` before calling `compile()`. Both `withInputMapper(...)` and `withOutputMapper(...)` accept a `Function<Map<String, Object>, Map<String, Object>>` and return the same `StateGraph` for chaining.
Each function receives state data and returns the complete mapped map, so it can filter keys, add, rename them, or transform values.

| Mapper | When it runs | Effect |
| --- | --- | --- |
| `withInputMapper(...)` | On a new invocation, after initial state creation and before graph execution | Selects or transforms the state available to the graph's nodes. The mapper sees schema defaults as well as supplied input. |
| `withOutputMapper(...)` | On normal completion | Selects or transforms the state returned to the caller or parent graph. Nodes can still use internal fields while executing. |

An unset mapper leaves that direction unchanged. Passing `null` to either setter disables that mapper; returning `null` from a mapper is treated as returning an empty map.
Return a new map without mutating the supplied state, and keep mapper functions free of side effects: output mapping can run for both the final checkpoint and the completion result.

#### Filter input and output

This standalone example accepts only `messages` and `context`, and returns only `result`. The node also writes a `scratchpad` field, which remains available internally but is excluded from the completed result.

```java
var processor = new StateGraph<>(AgentState.Schema.empty(), AgentState::new)
        // Keep only the processor's inputs, including any matching schema defaults.
        .withInputMapper(stateData -> {
            final var keepKeys = Set.of("messages", "context");
            return stateData.entrySet().stream()
                    .filter(entry -> keepKeys.contains(entry.getKey()))
                    .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
        })
        // Expose the answer with a fallback when no result was produced.
        .withOutputMapper(stateData ->
                Map.of("result", stateData.getOrDefault("result", "<none>")))
        // Produce an answer and working data without modifying the input map.
        .addNode("process", node_async(state -> Map.of(
                "result", "done",
                "scratchpad", "internal coordination")))
        .addEdge(START, "process")
        .addEdge("process", END)
        .compile();

// Start a fresh invocation so the input mapper selects the node's initial data.
var result = processor.invokeSync(GraphInput.args(Map.of(
        "messages", "hello",
        "context", "support request",
        "other_data", "caller-only")), RunnableConfig.empty());

System.out.println(result.asStateData()); // {result=done}
```

Here `other_data` is absent from the node's input. `messages`, `context`, and `scratchpad` are absent from the completed result. A schema still defines channels, defaults, and reducers; the mapper defines which entries cross the graph boundary. Because input mapping happens after initialization, include any defaulted keys that the nodes need in the returned input map.

#### Use a mapped graph as a subgraph

The same compiled `processor` can be added directly as a parent node, without a wrapper action:

```java
var parent = new StateGraph<>(AgentState.Schema.empty(), AgentState::new)
        .addNode("processor", processor)
        .addEdge(START, "processor")
        .addEdge("processor", END)
        .compile();

// The child receives only messages and context; keep_me remains in the parent.
var parentResult = parent.invokeSync(GraphInput.args(Map.of(
        "messages", "hello",
        "context", "support request",
        "keep_me", "parent-value")), RunnableConfig.empty());

System.out.println(parentResult.asStateData());
// Contains messages=hello, context=support request, keep_me=parent-value, result=done.
// The child's scratchpad is absent.
```

When a compiled child completes, its output (mapped if configured) is merged into the existing parent state using the parent's schema and reducers. Parent fields omitted from the child's output remain in the parent. For example, `CompiledSubGraphTest.testWithOutputMapper` maps a child's `sent_back` value from `"yes"` to `"no"` and returns `messages=List.of("child")`: the parent retains `keep_me`, receives `sent_back="no"`, and its appender channel accumulates `messages` as `["parent", "child", "after"]` after the next parent node runs.

!!! warning "BREAKING CHANGE: removals must cross the subgraph boundary explicitly"

    Previously, the completed child state replaced the parent state as-is. It is now merged, so omitting a key no longer removes its parent value. A child's local `MARK_FOR_REMOVAL` is consumed inside the child. To propagate that removal, reinsert the marker in the child's output mapper with `AgentState.markKeysForRemoval(state, keys...)`. See [the subgraph migration example](subgraph.md#breaking-change-propagate-removals-explicitly) and [issue #260](https://github.com/langgraph4j/langgraph4j/issues/260).

Use `addNode("processor", processor)` with the **compiled** child to retain this mapping boundary. Adding an uncompiled `StateGraph` merges its nodes into the parent during compilation; the child's mappers are not applied as a separate invocation boundary.

#### Persistence, streaming, and interruptions

The input mapper is not reapplied when resuming from a checkpoint. The output mapper applies to normal completion and to the checkpoint whose next node is `END`. Earlier checkpoints retain the graph's internal state, and interruptions are not treated as completed output. Intermediate streamed node states can also contain internal fields; use the completed [GraphResult](#graphresult) to obtain the mapped result. Output mapping does not filter all checkpoint history or every streamed event.

## State

The first thing you do when you define a graph is define the `State` of the graph. The `State` consists of the [schema of the graph](#schema) as well as [reducer](#reducers) functions which specify how to apply updates to the state. The schema of the `State` will be the input schema to all `Nodes` and `Edges` in the graph, and should be defined using a map of  [`Channel`] object. All `Nodes` will emit updates to the `State` which are then applied using the specified `reducer` function.

### Schema

The way to specify the schema of a graph is by defining map of [Channel] objects where each key is an item in the state.
If no [Channel] is specified for an item then it is assumed that all updates to that item should override it.

### Reducers

[Reducers][reducer] are key to understanding how updates from nodes are applied to the `State`. Each key in the `State` has its own independent reducer function. If no reducer function is explicitly specified then it is assumed that all updates to that key should override it. Let's take a look at a few examples to understand them better.

**Example A:**

```java
static class MessagesState extends AgentState {

    static Map<String, Channel<?>> SCHEMA = Map.of(
            "messages", Channels.appender(ArrayList::new)
    );
}

var graphBuilder = new StateGraph<>( MessagesState.SCHEMA, MessagesState::new)

```

### AppenderChannel

In the example above we specify for `messages` property a built-in channel [AppenderChannel] which use a [Reducer] implementation to accumulate values.

<a id="remove-messages"></a>
#### Remove Messages

[AppenderChannel] supports the message deletion throught its nested functional interface [RemoveIdentifier]. Inheriting such interface you can create a particular value that when will be put inside a State's property, with [AppenderChannel] schema, instrucs the [Reducer] to remove the  element that match the specified conditions in [RemoveIdentifier] throught `compareTo( element, index )` method.

##### RemoveByHash

Langgraph4j provides a Built in [AppederChannel.RemoveIdentifier] named [RemoveByHash] that allow to remove messages comparing their `hashCode`, below an example of its usage:

```java

var workflow = new StateGraph<>(MessagesState.SCHEMA, MessagesState::new)
        .addNode("agent_1", node_async(state -> Map.of("messages", "message1")))
        .addNode("agent_2", node_async(state -> Map.of("messages", List.of("message2", "message2.1"))))
        .addNode("agent_3", node_async(state ->
            Map.of("messages", RemoveByHash.of("message2.1")) // this remove "message2.1" from messages values
        ))
        .addEdge("agent_1", "agent_2")
        .addEdge("agent_2", "agent_3")
        .addEdge(START, "agent_1")
        .addEdge("agent_3", END);

```
##### ReplaceAllWith

Langgraph4j provides a built in [AppederChannel.ReplaceAllWith]  that allow to replace all elements with new ones, below an example of its usage:

```java
var workflow = new StateGraph<>(MessagesState.SCHEMA, MessagesState::new)
        .addNode("agent_1", node_async(state -> Map.of("messages", "message1")))
        .addNode("agent_2", node_async(state -> Map.of("messages", List.of("message2", "message2.1"))))
        .addNode("agent_3", node_async(state ->
            Map.of("messages", ReplaceAllWith.of( List.of("a1", "a2"))) // this replace current messages values with ["a1", "a2"]
        ))
        .addEdge("agent_1", "agent_2")
        .addEdge("agent_2", "agent_3")
        .addEdge(START, "agent_1")
        .addEdge("agent_3", END);

```

### Custom Reducer

You can also specify a custom reducer for a particular state property

**Example B:**

```java
static class MyState extends AgentState {

    static Map<String, Channel<?>> SCHEMA = Map.of(
            "property", Channel.<String>of( ( oldValue, newValue ) -> newValue.toUpperCase() )
    );
}

var graphBuilder = new StateGraph<>( MessagesState.SCHEMA, MyState::new)

```

### Serializer

During graph execution, a state is serialized to create independent copies and to persist checkpoints for later executions. LangGraph4j exposes this through the [Serializer] interface; a `StateSerializer` couples a serialization format with the factory used to rebuild the concrete `AgentState` from its data map. A serializer can also mark individual state attributes as transient with `declareTransientAttributes(...)`. Those attributes are retained for in-process cloning but are omitted from the serialized payload.

#### Why create a new Serialization framework ?

1. Doesn't rely on unsafe standard serialization framework.
1. Allow to implement serialization also to third-party (non serializable) classes
1. Avoid as much as possible class loading problem
1. Manage nullable value in serialization process

#### Features

- [x] Built-in binary serialization, including `Map<String, Object>`, `List<Object>`, `Set<Object>`, and nullable values
- [x] Pluggable serializers for third-party types that do not implement `java.io.Serializable`
- [x] Text serializers, including the JSON implementation based on [Jackson]
- [x] Round-trip cloning through `Serializer.cloneObject(...)`

`ObjectStreamStateSerializer` is the default binary implementation used by `StateGraph` when no serializer is supplied. It uses object streams for the enclosing state data and a serializer registry for values such as third-party message objects. `PlainTextStateSerializer` is the base abstraction for textual formats such as JSON or YAML.

#### JSON with Jackson

`JacksonStateSerializer` is the JSON base implementation. It serializes the state data map with a [Jackson] `ObjectMapper`, reports the content type as `application/json`, and installs map/list deserializers that reconstruct nested values. Integration modules register supported third-party types in a `TypeMapper`; their JSON representation carries an `@type` discriminator, allowing values stored as `Object` in the state map to be restored to their original type. The mapper is available through `objectMapper()` and the type registry through `typeMapper()` when an application needs to add its own [Jackson] modules or supported types.

LangGraph4j provides both major Jackson integrations. Use
`langgraph4j-jackson2` with the `com.fasterxml.jackson` namespace or
`langgraph4j-jackson3` with the `tools.jackson` namespace. Select the integration
whose `ObjectMapper` type and Jackson Databind dependency already match the rest
of the application.

```xml
<dependency>
    <groupId>org.bsc.langgraph4j</groupId>
    <artifactId>langgraph4j-jackson3</artifactId>
    <version>${langgraph4j.version}</version>
</dependency>
<dependency>
    <groupId>tools.jackson.core</groupId>
    <artifactId>jackson-databind</artifactId>
    <version>3.1.8</version>
</dependency>
```

```java
var serializer =
        new org.bsc.langgraph4j.serializer.jackson3.JacksonStateSerializer<AgentState>(
                AgentState::new);
var graph = new StateGraph<>(serializer);
```

Use the serializer that matches the AI integration in use:

```java
var graph = new StateGraph<>(
        MyState.SCHEMA,
        new LC4jJacksonStateSerializer<>(MyState::new));
```

```java
var graph = new StateGraph<>(
        MyState.SCHEMA,
        new SpringAIJacksonStateSerializer<>(MyState::new));
```

The [Jackson] serializers preserve `null` values and ordinary JSON scalar, map, and list values. For arbitrary application objects stored in state, register a [Jackson] serializer/deserializer and a corresponding `TypeMapper.Reference`; otherwise an object value without a registered discriminator is read as a generic [Jackson] value.

<a id="seriliazer-out-of-box"></a>
#### Out of the Box

The core binary serializer provides serializers for `Map<String, Object>`, `List<Object>`, and `Set<Object>`. The following integration serializers support both the binary state serializer and their module-specific [Jackson] state serializer.

| Module | State serializer | Serializable classes |
| ----- | ----- | ----- |
| `langchain4j/langchain4j-core` | `LC4jStateSerializer` (binary), `LC4jJacksonStateSerializer` (JSON) | `ChatMessage` and its supported implementations: `AiMessage`, `UserMessage`, `SystemMessage`, and `ToolExecutionResultMessage`; `ToolExecutionRequest`; and `Content` values `TextContent` and `ImageContent` (including `Image`). |
| `spring-ai/spring-ai-core` | `SpringAIStateSerializer` (binary), `SpringAIJacksonStateSerializer` (JSON) | `Message` and its supported implementations: `AssistantMessage`, `UserMessage`, `SystemMessage`, and `ToolResponseMessage`; `AssistantMessage.ToolCall`; `ToolResponseMessage.ToolResponse`; and `Media`. |

The class lists above are the types explicitly handled by each module. In particular, the LangChain4j JSON serializer supports text and image content; another `Content` subtype must be added to the module's [Jackson] handler and type mapper before it can be round-tripped.


## Nodes

In LangGraph4j, nodes are typically a **Functional Interface** ([AsyncNodeAction])  where the argument is the [state](#state), you add these nodes to a graph using the [addNode] method:

```java
public class State extends AgentState {

  public State(Map<String, Object> initData) {
    super( initData  );
  }

  Optional<String> input() { return value("input"); }
  Optional<String> results() { return value("results"); }

}

AsyncNodeAction<State> myNode = node_async(state -> {
    System.out.println( "In myNode: " );
    return Map.of( results: "Hello " + state.input().orElse( "" ) );
});

AsyncNodeAction<State> myOtherNode = node_async(state -> state);

var builder = new StateGraph( State::new )
  .addNode("myNode", myNode)
  .addNode("myOtherNode", myOtherNode)

```

Since [AsyncNodeAction] is designed to work with [CompletableFuture], you can use `node_async` static method that adapt it to a simpler syncronous scenario.

<a id="start-node"></a>
### `START` Node

The `START` Node is a special node that represents the node sends user input to the graph. The main purpose for referencing this node is to determine which nodes should be called first.

```java
import static org.bsc.langgraph4j.StateGraph.START;

graph.addEdge(START, "nodeA");
```
<a id="end-node"></a>
### `END` Node

The `END` Node is a special node that represents a terminal node. This node is referenced when you want to denote which edges have no actions after they are done.

```java
import static org.bsc.langgraph4j.StateGraph.END;

graph.addEdge("nodeA", END);
```

## Edges

Edges define how the logic is routed and how the graph decides to stop. This is a big part of how your agents work and how different nodes communicate with each other. There are a few key types of edges:

- **Normal Edges**:
  > Go directly from one node to the next.
- **Conditional Edges**:
  > Call a function to determine which node(s) to go to next.
- **Entry Point**:
  > Which node to call first when user input arrives.
- **Conditional Entry Point**:
  > Call a function to determine which node(s) to call first when user input arrives.


<a id="normal-edges"></a>
### Normal Edges

If you **always** want to go from node A to node B, you can use the [addEdge] method directly.

```java
// add a normal edge
graph.addEdge("nodeA", "nodeB");
```

<a id="conditional-edges"></a>
### Conditional Edges

If you want to **optionally** route to 1 or more edges (or optionally terminate), you can use the [addConditionalEdges] method. This method accepts the name of a node and a **Functional Interface** ([AsyncCommandAction]) that will be used as " routing function" to call after that node is executed:

```java
graph.addConditionalEdges("nodeA", routingFunction,
        EdgeMapping.builder()
          .to( "nodeB", "first")
          .to( "nodeC", "second" )
          .build());
```

Similar to nodes, the `routingFunction` accept the current `state` of the graph and return a string value.

You must provide an object that maps the `routingFunction`'s output to the name of the next node.

<a id="entry-point"></a>
### Entry Point

The entry point is the first node(s) that are run when the graph starts. You can use the [addEdge] method from the virtual `START` node to the first node to execute to specify where to enter the graph.

```java
import static org.bsc.langgraph4j.StateGraph.START;

graph.addEdge(START, "nodeA");
```
<a id="conditional-entry-point"></a>
### Conditional Entry Point

A conditional entry point lets you start at different nodes depending on custom logic. You can use [addConditionalEdges] from the virtual `START` node to accomplish this.

```java
import static org.bsc.langgraph4j.StateGraph.START;
import static org.bsc.langgraph4j.utils.CollectionsUtils.mapOf;

graph.addConditionalEdges(START, routingFunction,
      EdgeMapping.builder()
          .to( "nodeB", "first")
          .to( "nodeC", "second" )
          .build());
```

You must provide an object that maps the `routingFunction`'s output to the name of the next node.

## Graph execution context persistence

### Checkpoint Saver

LangGraph4j has a built-in persistence layer, implemented through [CheckpointSaver]. When you use a `CheckpointerSaver` with a graph, you can interact with the state of that graph. The `checkpointerSaver` saves a _checkpoint_ of the graph state at every step, enabling several powerful capabilities:

First, checkpoints facilitate **human-in-the-loop** workflows by allowing humans to inspect, interrupt, and approve steps. `CheckpointerSaver` is need for these workflows as the human has to be able to view the state of a graph at any point in time, and the graph has to be to resume execution after the human has made any updates to the state.

Second, checkpoints preserve state between interactions. You can use `checkpointSaver` to create threads and save the state of a thread after a graph executes. In the case of repeated human interactions (like conversations) any follow up messages can be sent to that checkpoint, which will retain its memory of previous ones.

See [this guide](../how-tos/persistence.ipynb) for how to add a `CheckpointSaver` to your graph.

### Threads

Threads enable the checkpointing of multiple different runs, making them essential for multi-tenant chat applications and other scenarios where maintaining separate states is necessary. A thread is a unique session ID assigned to a series of checkpoints saved by a `ChechpointSaver` so when using a checkpointer, you must specify a `thread_id` when running the graph.

You must pass these when invoking the graph as part of the configurable part of the config.

```java

var config = RunnableConfig.builder()
                                  .threadId("<unique execute session id>")
                                  .build();
graph.invoke(inputs, config);
```

See [this guide](../how-tos/persistence.ipynb) for how to use threads.

#### 👉 Thread ID Uniqueness & Checkpoint Persistence

When a persistent CheckpointSaver is in use, the thread_id acts as the primary key of the checkpoint storage so keep the following in mind:

A thread_id identifies one conversation timeline: reuse the same id to continue that conversation, and generate a fresh one to start a new conversation.
Generate ids programmatically, e.g. UUID.randomUUID(), optionally prefixed with a tenant/session qualifier (<tenant>-<session>-<uuid>) when several clients share the same storage.
Reusing a thread_id that already has checkpoints does not start a clean conversation: persistent savers will reject the conflicting insert (typically a primary-key violation).
Note that UI tooling (such as LangGraph Studio) may reuse default thread names like default or thread_1 across restarts: when running against a persistent saver, always provide a freshly generated thread_id in your RunnableConfig.

<!-- ===== MUST RIELABORATE =======

<a id="checkpointer-state"></a>

### Checkpointer state

When interacting with the checkpointer state, you must specify a [thread identifier](#threads). Each checkpoint saved by the checkpointer has two properties:

- **state**: This is the value of the state at this point in time.
- **nextNodeId**: This is the Idenfier of the node to execute next in the graph.


<a id="get-state"></a>

### Get state

You can get the state of a checkpointer by calling [graph.getState(config)]. The config should contain `thread_id`, and the state will be fetched for that thread.

<a id="get-state-history"></a>

### Get state history

You can also call [graph.getStateHistory(config)] to get a list of the history of the graph. The config should contain `thread_id`, and the state history will be fetched for that thread.

!!! note
    By default (`releaseThread` is `true` in [CompileConfig]) the thread is released when the graph execution ends, so `getStateHistory(config)` returns an empty list once the graph has completed.
    To keep the history of a completed thread, compile the graph with `releaseThread(false)`:

    ```java
    var compileConfig = CompileConfig.builder()
            .checkpointSaver(new MemorySaver())
            .releaseThread(false)
            .build();
    ```

<a id="Update-state"></a>
### Update state

You can also interact with the state directly and update it using [graph.updateState(config,values,asNode)].  This takes three different components:

- `config`
- `values`
- `asNode`

**`config`**

The config should contain `thread_id` specifying which thread to update.

**`values`**

These are the values that will be used to update the state. Note that this update is treated exactly as any update from a node is treated. This means that these values will be passed to the [reducer](#reducers) functions that are part of the state. So this does NOT automatically overwrite the state.

**`asNode`**

The final thing you specify when calling `updateState` is `asNode`. This update will be applied as if it came from node `asNode`. If `asNode` is null, it will be set to the last node that updated the state.

===== MUST RIELABORATE ======= -->

## Interruptions

In langgraph4j, a graph's execution can be paused at any node. This is particularly useful for implementing features like human-in-the-loop approvals, where the graph needs to
wait for external input before proceeding.

To set interruptions before or after certain nodes execute. This can be used to wait for human approval before continuing. These can be set when you ["compile" a graph](#compiling-your-graph).

### Static definition

You can set Interruptions either _before_ a node executes (using `interruptBefore`) or _after_ a node executes (using `interruptAfter`) adding them on `CompileConfig`.

```java
var compileConfig = CompileConfig.builder()
                    .checkpointSaver(saver)
                    .interruptBefore( "tools")
                    .build();
```

### Dynamic definition

The `org.bsc.langgraph4j.action.InterruptibleAction<State>` interface is the core component that enables this functionality. Any node action that implements this interface can conditionally interrupt the graph's execution.

The heart of the interface is the interrupt method:

```java
public interface InterruptibleAction<State extends AgentState> {
   /**
    * Determines whether the graph execution should be interrupted at the current node.
    *
    * @param nodeId The identifier of the current node being processed.
    * @param state  The current state of the agent.
    * @return An {@link Optional} containing {@link InterruptionMetadata} if the execution
    *         should be interrupted. Returns an empty {@link Optional} to continue execution.
   */
   Optional<InterruptionMetadata<State>> interrupt(String nodeId, State state, RunnableConfig config );
}
```

**Here’s how it works**:

 * When the graph is about to execute a node, it first checks if the node's action implements InterruptibleAction.
 * If it does, the interrupt(String nodeId, State state) method is called.
 * If the method returns a non-empty Optional<InterruptionMetadata>, the graph's execution is paused. The InterruptionMetadata object contains information about the interruption, which can be sent to an external system or user for review.
 * If the method returns an empty Optional, the node executes normally, and the graph continues its execution without interruption.

### Use the GraphInterruptException

`GraphInterruptException` is a built-in exception that a node action can raise when it needs to stop graph execution intentionally. The runtime does not treat this exception as a graph error. Instead, it converts the exception into an `InterruptionMetadata` result so the execution can be inspected and resumed later.

This is useful when the decision to interrupt happens inside the node body, for example after validating external input, detecting that user approval is required, or receiving a response that must be reviewed before the graph continues.

```java
// From a sync NodeAction
public Map<String, Object> apply(State state, RunnableConfig config) throws Exception {
    throw new GraphInterruptException(config, "Interrupting with exception!");
}

// From an async NodeAction
public CompletableFuture<Map<String, Object>> apply(State state, RunnableConfig config) {
    return failedFuture(new GraphInterruptException(config, "Interrupting with exception!"));
}
```

**Here’s how it works**:

 * The graph engine executes the current node action.
 * If the action throws an exception, or returns a failed `CompletableFuture`, the engine checks the cause.
 * If no `GraphInterruptException` is found, the exception is handled as a normal execution error and the stream completes with an error.
 * If a `GraphInterruptException` is found, the engine resolves the interrupted node id.
 * The engine builds an `InterruptionMetadata` object with the node id, the state, and the exception message as the interruption reason.
 * The stream is completed, so the interruption is available as the final graph result instead of an error.
 * The graph execution loop stops. You can then read the `Interruption Metadata` from the stream result and resume the graph using `Graph Input.resume()` or `GraphInput.resume(Map)` as usual.

----

You **MUST** use a [checkpointer](#checkpoint-saver) when using interruption. This is because your graph needs to be able to resume execution.

### Resume execution

In order to resume execution, you can just invoke your graph with `GraphInput.resume()`, `GraphInput.resume(Map)` or `GraphInput.resume(Checkpoint)` as the input.

```java
// Initial run of graph
graph.stream(inputs, config);

// Let's assume it hit an interruption somewhere, you can then resume it no passing new state data
graph.stream(GraphInput.resume(), config);

// Let's assume it hit an interruption somewhere, you can then resume it passing new state data
graph.stream(GraphInput.resume( Map.of( "key", "value")), config);


// Let's assume it hit an interruption somewhere, you can then resume it passing the checkpoint from which you want resume
final var checkpoint = saver.get(config)
graph.stream(GraphInput.resume(checkpoint), config);

```

### Achieve InterruptionMetadata object after interruption

It is most important understand that the **nodes iterator holds the final result of graph execution**. In the case of interruption the `InterruptionMetadata` instance will be set as iterator's result so you can achieve it using : [GraphResult](#graphresult) as shown below

```java
var generator = app.stream( inputs );
for (var step : iterator) {
   ...
}

var finalResult =  GraphResult.from(generator);

if( finalResult.isInterruptionMetadata()) {
    var interruptionMetadata = finalResult.asInterruptionMetadata();

    ....
}

```
> `resultValue` is a generic `Object` that in case of interruptions is an instance of InterruptionMetadata



See [Wait for user Input (HITL)](../how-tos/wait-user-input.ipynb) for a full walkthrough of how to add interruptions.

### Resuming compiled subgraphs

When the parent pauses before a compiled subgraph, resuming starts the child with the updated parent state.
If the child itself pauses, keep its checkpoint available so the next resume can continue inside it.
A new run on the same thread can reuse persisted state, but an unfinished child from an earlier run does not turn a parent pause into a child resume.

## Visualization

It's often nice to be able to visualize graphs, especially as they get more complex. LangGraph4j comes with several built-in ways to visualize graphs using diagram-as-code tools such as [PlantUML] and [Mermaid] through the [graph.getGraph] method.

```java
// for PlantUML
GraphRepresentation result = app.getGraph(GraphRepresentation.Type.PLANTUML);

System.out.println(result.getContent());

// for Mermaid
GraphRepresentation result = app.getGraph(GraphRepresentation.Type.MERMAID);
System.out.println(result.getContent());

```
## Specific Features

For examples of specific features, see the following guides.

- [Graph hooks](hooks.md) shows how to intercept node and edge execution and retry failed nodes.
- [Parallel branches](parallel-branch.md) explains how to run nodes concurrently and use subgraphs for nested branches.
- [Streaming](streaming.md) covers graph outputs and model responses from LangChain4j and Spring AI.
- [Custom output](emit-custom-output.md) shows how to emit and read custom events from nodes and hooks.
- [Subgraphs](subgraph.md) explains how to embed a graph and map state between parent and child.
- [Cancellation](cancellation.md) covers stopping a running graph and how cancellation affects checkpoints.
- [Annotations](annotations.md) shows how to register Java methods as node actions and edge conditions.




[Mermaid]: https://mermaid.js.org
[java-async-generator]: https://github.com/bsorrentino/java-async-generator

[PlainTextStateSerializer]: https://langgraph4j.github.io/langgraph4j/apidocs/org/bsc/langgraph4j/serializer/plain_text/PlainTextStateSerializer.html
[ObjectStreamStateSerializer]: https://langgraph4j.github.io/langgraph4j/apidocs/org/bsc/langgraph4j/serializer/std/ObjectStreamStateSerializer.html
[RemoveByHash]: https://langgraph4j.github.io/langgraph4j/apidocs/org/bsc/langgraph4j/state/RemoveByHash.html
[RemoveIdentifier]: https://langgraph4j.github.io/langgraph4j/apidocs/org/bsc/langgraph4j/state/AppenderChannel.RemoveIdentifier.html
[Serializer]: https://langgraph4j.github.io/langgraph4j/apidocs/org/bsc/langgraph4j/serializer/Serializer.html
[Reducer]: https://langgraph4j.github.io/langgraph4j/apidocs/org/bsc/langgraph4j/state/Reducer.html
[AgentState]: https://langgraph4j.github.io/langgraph4j/apidocs/org/bsc/langgraph4j/state/AgentState.html
[StateGraph]: https://langgraph4j.github.io/langgraph4j/apidocs/org/bsc/langgraph4j/StateGraph.html
[Channel]: https://langgraph4j.github.io/langgraph4j/apidocs/org/bsc/langgraph4j/state/Channel.html
[AsyncNodeAction]: https://langgraph4j.github.io/langgraph4j/apidocs/org/bsc/langgraph4j/action/AsyncNodeActionWithConfig.html
[AsyncCommandAction]: https://langgraph4j.github.io/langgraph4j/apidocs/org/bsc/langgraph4j/action/AsyncCommandAction.html
[AppenderChannel]: https://langgraph4j.github.io/langgraph4j/apidocs/org/bsc/langgraph4j/state/AppenderChannel.html
[addNode]: https://langgraph4j.github.io/langgraph4j/apidocs/org/bsc/langgraph4j/StateGraph.html#addNode(java.lang.String,org.bsc.langgraph4j.action.AsyncNodeAction)
[addEdge]: https://langgraph4j.github.io/langgraph4j/apidocs/org/bsc/langgraph4j/StateGraph.html#addEdge(java.lang.String,java.lang.String)
[addConditionalEdges]: https://langgraph4j.github.io/langgraph4j/apidocs/org/bsc/langgraph4j/StateGraph.html#addConditionalEdges(java.lang.String,org.bsc.langgraph4j.action.AsyncCommandAction,java.util.Map)
[CompletableFuture]: https://docs.oracle.com/javase/8/docs/api/java/util/concurrent/CompletableFuture.html
[CheckpointSaver]: https://langgraph4j.github.io/langgraph4j/apidocs/org/bsc/langgraph4j/checkpoint/BaseCheckpointSaver.html
[graph.updateState(config,values,asNode)]: https://langgraph4j.github.io/langgraph4j/apidocs/org/bsc/langgraph4j/CompiledGraph.html#updateState(org.bsc.langgraph4j.RunnableConfig,java.util.Map,java.lang.String)
[graph.getStateHistory(config)]: https://langgraph4j.github.io/langgraph4j/apidocs/org/bsc/langgraph4j/CompiledGraph.html#getStateHistory(org.bsc.langgraph4j.RunnableConfig)
[CompileConfig]: https://langgraph4j.github.io/langgraph4j/apidocs/org/bsc/langgraph4j/CompileConfig.html
[BaseCheckpointSaver]: https://langgraph4j.github.io/langgraph4j/apidocs/org/bsc/langgraph4j/checkpoint/BaseCheckpointSaver.html
[graph.getGraph]: https://langgraph4j.github.io/langgraph4j/apidocs/org/bsc/langgraph4j/CompiledGraph.html#getGraph(org.bsc.langgraph4j.GraphRepresentation.Type(java.lang.String)
[GraphResult]: https://langgraph4j.github.io/langgraph4j/apidocs/org/bsc/langgraph4j/GraphResult.html
[NodeOutput]: https://langgraph4j.github.io/langgraph4j/apidocs/org/bsc/langgraph4j/NodeOutput.html
[BaseCheckpointSaver.Tag]: https://langgraph4j.github.io/langgraph4j/apidocs/org/bsc/langgraph4j/checkpoint/BaseCheckpointSaver.Tag.html
[execute]: https://langgraph4j.github.io/langgraph4j/apidocs/org/bsc/langgraph4j/CompiledGraph.html#execute(java.util.Map,org.bsc.langgraph4j.RunnableConfig)
[stream]: https://langgraph4j.github.io/langgraph4j/apidocs/org/bsc/langgraph4j/CompiledGraph.html#stream(java.util.Map,org.bsc.langgraph4j.RunnableConfig)
[RunnableConfig]: https://langgraph4j.github.io/langgraph4j/apidocs/org/bsc/langgraph4j/RunnableConfig.html
[AsyncNodeActionWithConfig]: https://langgraph4j.github.io/langgraph4j/apidocs/org/bsc/langgraph4j/action/AsyncNodeActionWithConfig.html
[Jackson]: https://github.com/FasterXML/jackson
