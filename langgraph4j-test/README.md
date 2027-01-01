# LangGraph4j Test

Run a graph in a unit test and check what it did with [AssertJ]: the nodes it visited, its final state, an interruption or a failure.

## Requirements

- Java 17+
- Any test framework: the examples use JUnit 5

## Install

```xml
<dependency>
  <groupId>org.bsc.langgraph4j</groupId>
  <artifactId>langgraph4j-test</artifactId>
  <version>1.9.17</version>
  <scope>test</scope>
</dependency>
```

## Usage

The examples test a refund graph: above 100, a manager has to approve before the customer is paid.

```java
import static org.bsc.langgraph4j.test.GraphRunAssert.assertThat;

var graphTester = new GraphTester<>(refundGraph);
```

### Check the path and the final state

```java
@Test
void shouldPayCustomerWhenRefundIsSmall() {
    assertThat(graphTester.run(Map.of("amount", 30)))
            .isCompleted()
            .visitedExactly(CHECK_AMOUNT, PAY_CUSTOMER)
            .hasState("answer", "Refund paid");
}
```

### Check an interruption, then resume

The graph needs a checkpoint saver, for example `MemorySaver`. After `resume`, the run contains only the nodes visited since the interruption.

```java
@Test
void shouldPayCustomerWhenManagerApproves() {
    assertThat(graphTester.run(Map.of("amount", 500))).isInterrupted();

    assertThat(graphTester.resume(Map.of("approvedBy", "manager")))
            .isCompleted()
            .visitedExactly(ASK_MANAGER_APPROVAL, PAY_CUSTOMER);
}
```

Use `graphTester.withConfig(config)` to run with another `RunnableConfig`, for example another thread id.

### Check a failure

A failure of the graph is not thrown by `run`: it is part of the result.

```java
assertThat(graphTester.run(Map.of("amount", 30)))
        .failure()
        .isInstanceOf(IllegalStateException.class)
        .hasMessage("bank unavailable");
```

The complete example is in [`samples`](src/test/java/org/bsc/langgraph4j/test/samples).

## Checks

| Check | Passes when |
|---|---|
| `isCompleted()` | the graph ran to its end |
| `isInterrupted()` | the graph waits to be resumed |
| `failure()` | the graph failed; continues with the checks of the exception |
| `visitedExactly(nodes)` | the graph visited exactly these nodes, in this order |
| `visitedInOrder(nodes)` | the graph visited these nodes in this order, with other nodes allowed in between |
| `visited(nodes)` | the graph visited at least these nodes, in any order |
| `didNotVisit(nodes)` | the graph visited none of these nodes |
| `hasState(key, value)` | the final state contains this value |

A misspelled node id fails the test and lists the nodes of the graph.

## Good to know

- `START` and `END` are not part of the visited nodes, and a streaming node counts once.
- The nodes of a compiled subgraph keep their ids. Those of a subgraph merged into its parent are prefixed: `agent-search`.
- A parallel step is a single node, `__PARALLEL__(source)`. The visit of its branches is not visible, so checking one of them fails with an explanation.
- Known limit: when a branch is a compiled subgraph, itself inside a merged subgraph, its nodes are not recognized as hidden, and `didNotVisit` passes even if they ran.

[AssertJ]: https://assertj.github.io/doc/
