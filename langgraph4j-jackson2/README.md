# Jackson 2 serialization implementation for LangGraph4j

`langgraph4j-jackson2` provides JSON serializers for workflow state and execution checkpoints. During graph execution, `JacksonStateSerializer` writes the state's data map as JSON and uses the supplied state factory to reconstruct the state when reading it back.

## Maven dependencies

Set `langgraph4j.version` to the version of LangGraph4j your application uses. The module declares Jackson Databind with `provided` scope, so include Databind if your application does not already supply it.

```xml
<dependency>
    <groupId>org.bsc.langgraph4j</groupId>
    <artifactId>langgraph4j-jackson2</artifactId>
    <version>${langgraph4j.version}</version>
</dependency>
<dependency>
    <groupId>com.fasterxml.jackson.core</groupId>
    <artifactId>jackson-databind</artifactId>
    <version>2.21.8</version>
</dependency>
```

## Workflow state

Pass the serializer to `StateGraph`. For a custom state class, replace `AgentState::new` with that class's state factory.

```java
import org.bsc.langgraph4j.StateGraph;
import org.bsc.langgraph4j.serializer.plain_text.jackson.JacksonStateSerializer;
import org.bsc.langgraph4j.state.AgentState;

// In your workflow setup
var serializer = new JacksonStateSerializer<AgentState>(AgentState::new);
var graph = new StateGraph<>(serializer);
```

To read or write a thread's checkpoint history as JSON, use `serializer.asCheckpointListSerializer()`. It serializes a `LinkedList<Checkpoint>` and uses the same state serializer for each checkpoint's state.
