package org.bsc.langgraph4j;

import org.bsc.langgraph4j.action.SubGraphNodeAction;
import org.bsc.langgraph4j.node.ParallelNode;
import org.bsc.langgraph4j.state.AgentState;
import org.bsc.langgraph4j.utils.CollectionsUtils;
import org.bsc.langgraph4j.utils.TypeRef;

import java.util.*;
import java.util.concurrent.Executor;

import static java.util.Objects.requireNonNull;
import static java.util.Optional.ofNullable;

/**
 * A final class representing configuration for a runnable task.
 * This class holds various parameters such as thread ID, checkpoint ID, next node,
 * and stream mode, providing methods to modify these parameters safely
 * without permanently altering the original configuration.
 */
public final class RunnableConfig implements HasMetadata {

    private static class EmptyHolder {
        static final RunnableConfig value = new RunnableConfig();
    }

    /**
     * A builder pattern class for constructing {@link RunnableConfig} objects.
     * This class provides a fluent interface to set various properties of a
     * {@link RunnableConfig} object and then build the final configuration.
     */
    public static class Builder extends HasMetadata.Builder<Builder> {
        private String threadId;
        private String checkPointId;
        private String nextNode;
        private CompiledGraph.StreamMode streamMode = CompiledGraph.StreamMode.VALUES;
        private Integer recursionLimit;
        private Executor emitterExecutor;
        private Executor iteratorExecutor;

        /**
         * Constructs a new instance of the {@link Builder} with default configuration settings.
         * Initializes a new {@link RunnableConfig} object for configuration purposes.
         */
        Builder() {
        }

        /**
         * Initializes a new instance of the {@code Builder} class with the specified {@link RunnableConfig}.
         *
         * @param config The configuration to be used for initialization.
         */
        Builder(RunnableConfig config) {
            super(requireNonNull(config, "config cannot be null!").metadata);
            this.threadId = config.threadId;
            this.checkPointId = config.checkPointId;
            this.nextNode = config.nextNode;
            this.streamMode = config.streamMode;
            this.recursionLimit = config.recursionLimit;
            this.emitterExecutor = config.emitterExecutor;

        }

        public Builder graphId(String graphId) {
            return super.addMetadata(GRAPH_ID, graphId);
        }

        /**
         * Sets the ID of the thread.
         *
         * @param threadId the ID of the thread to set
         * @return a reference to this {@code Builder} object so that method calls can be chained together
         */
        public Builder threadId(String threadId) {
            this.threadId = threadId;
            return this;
        }

        /**
         * Sets the checkpoint ID for the configuration.
         *
         * @param checkPointId - the ID of the checkpoint to be set
         * @return {@literal this} - a reference to the current `Builder` instance
         */
        public Builder checkPointId(String checkPointId) {
            this.checkPointId = checkPointId;
            return this;
        }

        /**
         * Sets the next node in the configuration and returns this builder for method chaining.
         *
         * @param nextNode The next node to be set.
         * @return This builder instance, allowing for method chaining.
         */
        public Builder nextNode(String nextNode) {
            this.nextNode = nextNode;
            return this;
        }

        /**
         * Sets the stream mode of the configuration.
         *
         * @param streamMode The {@link CompiledGraph.StreamMode} to set.
         * @return A reference to this builder for method chaining.
         */
        public Builder streamMode(CompiledGraph.StreamMode streamMode) {
            this.streamMode = streamMode;
            return this;
        }

        /**
         * Sets the maximum number of iterations allowed for this invocation.
         *
         * @param recursionLimit the maximum number of iterations, greater than zero
         * @return this builder
         */
        public Builder recursionLimit(int recursionLimit) {
            if (recursionLimit <= 0) {
                throw new IllegalArgumentException("recursionLimit must be > 0!");
            }
            this.recursionLimit = recursionLimit;
            return this;
        }

        /**
         * Sets the {@link Executor} that runs the graph execution loop for this invocation.
         * <p>
         * Without one, the loop runs on the default executor of the underlying {@code async-generator}
         * dispatcher, whose threads this library neither owns nor shuts down.
         * The loop is submitted from the calling thread, so an executor that captures thread-bound
         * state on submission (tracing context, MDC) carries it into node actions, hooks, edges and
         * retries, but not into parallel branches with their own {@link #addParallelNodeExecutor}
         * executor. Compiled subgraphs inherit it.
         * <p>
         * The loop thread blocks while each node or subgraph completes, so anything scheduled on
         * this executor meanwhile (subgraph loops, parallel branches sharing it, {@code supplyAsync}
         * inside nodes) needs its own free thread: a single-thread or bounded fixed pool can deadlock.
         * Prefer a cached, virtual-thread or {@code ForkJoinPool} executor.
         *
         * @param emitterExecutor the executor that emits output to the graph
         * @return this builder
         * @since 1.9
         */
        public Builder emitterExecutor(Executor emitterExecutor) {
            this.emitterExecutor = requireNonNull(emitterExecutor, "emitterExecutor cannot be null!");
            return this;
        }

        public Builder iteratorExecutor(Executor iteratorExecutor) {
            this.iteratorExecutor = requireNonNull(iteratorExecutor, "iteratorExecutor cannot be null!");
            return this;
        }

        /**
         * Adds a custom {@link Executor} for a specific parallel node.
         * <p>
         * This allows you to control the execution of branches within a parallel node.
         * When a parallel node is executed, it will look for an executor in the
         * {@link RunnableConfig} metadata. If found, it will be used to run the
         * parallel branches concurrently.
         *
         * @param nodeId   the ID of the parallel node.
         * @param executor the {@link Executor} to use for the parallel node.
         * @return this {@code Builder} instance for method chaining.
         */
        public Builder addParallelNodeExecutor(String nodeId, Executor executor) {
            return addMetadata(ParallelNode.formatNodeId(nodeId), requireNonNull(executor, "executor cannot be null!"));
        }

        /**
         * Disables state cloning during graph execution.
         * <p>
         * When state cloning is disabled, state exposed outside the graph boundary is not
         * guaranteed to be immutable and may reflect subsequent mutations.
         *
         * @return this {@code Builder} instance for method chaining
         * @since 1.9
         */
        public Builder disableCloneState() {
            return putMetadata(DISABLE_CLONE_STATE, true);
        }

        /**
         * Constructs and returns the configured {@code RunnableConfig} object.
         *
         * @return the configured {@code RunnableConfig} object
         */
        public RunnableConfig build() {
            return new RunnableConfig(this);
        }
    }

    /**
     * Creates a new instance of the {@link Builder} class.
     *
     * @return A new {@code Builder} object.
     */
    public static Builder builder() {
        return new Builder();
    }

    /**
     * Creates a new {@code Builder} instance with the specified {@link RunnableConfig}.
     *
     * @param config The configuration for the {@code Builder}.
     * @return A new {@code Builder} instance.
     */
    public static Builder builder(RunnableConfig config) {
        return new Builder(config);
    }

    public static RunnableConfig empty() {
        return EmptyHolder.value;
    }

    /**
     * key that contains boolean value to inform that graph is executing in studio environment
     * Warning: it is a RESERVED METADATA KEY don't use it
     */
    public static final String STUDIO_METADATA_KEY = "LG4j_STUDIO_MDK";
    public static final String NODE_ID = "LG4j_NODE_ID";
    public static final String GRAPH_PATH = "LG4j_GRAPH_PATH";
    public static final String GRAPH_NODE_PATH = "LG4j_GRAPH_NODE_PATH";
    public static final String GRAPH_ID = "LG4j_GRAPH_ID";
    public static final String SUBGRAPH_RESUME_UPDATE_DATA = "LG4j_SUBGRAPH_UPDATE_DATA";
    public static final String CUSTOM_DISPATCHER = "LG4J_CUSTOM_DISPATCHER";

    /**
     * Metadata key used to disable state cloning during graph execution.
     *
     * @since 1.9
     */
    public static final String DISABLE_CLONE_STATE = "LG4j_DISABLE_CLONE_STATE";

    private final String threadId;
    private final String checkPointId;
    private final String nextNode;
    private final CompiledGraph.StreamMode streamMode;
    private final Integer recursionLimit;
    private final Executor emitterExecutor;
    private final Executor iteratorExecutor;
    private final Map<String, Object> metadata;

    private RunnableConfig() {
        this.threadId = null;
        this.checkPointId = null;
        this.nextNode = null;
        this.streamMode = CompiledGraph.StreamMode.VALUES;
        this.recursionLimit = null;
        this.emitterExecutor = null;
        this.iteratorExecutor = null;
        this.metadata = null;
    }

    /**
     * Creates a new instance of {@code RunnableConfig} as a copy of the provided {@code config}.
     *
     * @param builder The configuration builder.
     */
    private RunnableConfig(Builder builder) {
        this.threadId = builder.threadId;
        this.checkPointId = builder.checkPointId;
        this.nextNode = builder.nextNode;
        this.streamMode = builder.streamMode;
        this.recursionLimit = builder.recursionLimit;
        this.emitterExecutor = builder.emitterExecutor;
        this.iteratorExecutor = builder.iteratorExecutor;
        this.metadata = builder.metadata();
    }

    /**
     * Returns the stream mode of the compiled graph.
     *
     * @return {@code StreamMode} representing the current stream mode.
     */
    public CompiledGraph.StreamMode streamMode() {
        return streamMode;
    }

    /**
     * Returns the maximum number of iterations allowed for this invocation.
     *
     * @return an optional recursion limit, or empty when the graph default should be used
     */
    public Optional<Integer> recursionLimit() {
        return ofNullable(recursionLimit);
    }

    /**
     * Returns the {@link Executor} that runs the graph execution loop for this invocation.
     *
     * @return an optional executor, or empty when {@code CompletableFuture}'s default async executor should be used
     * @since 1.9
     */
    public Optional<Executor> emitterExecutor() {
        return ofNullable(emitterExecutor);
    }

    public Optional<Executor> iteratorExecutor() {
        return ofNullable(iteratorExecutor);
    }

    /**
     * Returns the thread ID as an {@link Optional}.
     *
     * @return the thread ID wrapped in an {@code Optional}, or an empty {@code Optional} if no thread ID is set.
     */
    public Optional<String> threadId() {
        return ofNullable(threadId);
    }

    /**
     * Returns the current {@code checkPointId} wrapped in an {@link Optional}.
     *
     * @return an {@link Optional} containing the {@code checkPointId}, or {@link Optional#empty()} if it is null.
     */
    public Optional<String> checkPointId() {
        return ofNullable(checkPointId);
    }

    /**
     * Returns an {@code Optional} describing the next node in the sequence,
     * or an empty {@code Optional} if there is no such node.
     *
     * @return an {@code Optional} describing the next node, or an empty {@code Optional}
     */
    public Optional<String> nextNode() {
        return ofNullable(nextNode);
    }

    /**
     * Create a new RunnableConfig with the same attributes as this one
     * but with a different {@link CompiledGraph.StreamMode}.
     *
     * @param streamMode the new stream mode
     * @return a new RunnableConfig with the updated stream mode
     */
    public RunnableConfig withStreamMode(CompiledGraph.StreamMode streamMode) {
        if (this.streamMode == streamMode) {
            return this;
        }

        return RunnableConfig.builder(this)
                .streamMode(streamMode)
                .build();
    }

    /**
     * Updates the checkpoint ID of the configuration.
     *
     * @param checkPointId The new checkpoint ID to set.
     * @return A new instance of {@code RunnableConfig} with the updated checkpoint ID,
     * or the current instance if no change is needed.
     */
    public RunnableConfig withCheckPointId(String checkPointId) {
        if (Objects.equals(this.checkPointId, checkPointId)) {
            return this;
        }
        return RunnableConfig.builder(this)
                .checkPointId(checkPointId)
                .build();

    }

    /**
     * Updates the metadata of the configuration with the provided new metadata.
     *
     * @param newMetadata The map containing the new metadata to be merged.
     * @return A new {@code RunnableConfig} instance with updated metadata, or the current instance if no changes are needed.
     */
    public RunnableConfig updateMetadata(Map<String, Object> newMetadata) {

        if (newMetadata == null || newMetadata.isEmpty()) return this;

        return new RunnableConfig.Builder(this)
                .putMetadata(newMetadata)
                .build();
    }

    public RunnableConfig removeMetadata(String... keys) {
        if (metadata == null || metadata.isEmpty()) return this;

        final var resultBuilder = new RunnableConfig.Builder(this);
        for (String key : keys) {
            resultBuilder.removeMetadata(key);
        }
        return resultBuilder.build();
    }

    @Override
    public Set<String> metadataKeys() {
        return ofNullable(metadata).map(Map::keySet).orElseGet(Set::of);
    }

    /**
     * return metadata value for key
     *
     * @param key given metadata key
     * @return metadata value for key if any
     */
    @Override
    public Optional<Object> metadata(String key) {
        if (key == null) {
            return Optional.empty();
        }
        return ofNullable(metadata).map(m -> m.get(key));
    }

    /**
     * Checks if the graph is running within a studio environment.
     *
     * @return {@code true} if the {@link #STUDIO_METADATA_KEY} metadata key is present and its value is {@code true}, {@code false} otherwise.
     */
    public boolean isRunningInStudio() {
        return (Boolean) metadata(STUDIO_METADATA_KEY).orElse(false);
    }

    public String nodeId() {
        return (String) metadata(NODE_ID).orElseThrow();
    }

    public Optional<String> graphId() {
        return metadata(GRAPH_ID).map(Object::toString);
    }

    @Deprecated(since = "1.9")
    public GraphPath graphPath() {
        return metadata(GRAPH_PATH, new TypeRef<GraphPath>() {
        })
                .orElseGet(GraphPath::empty);
    }

    /**
     * Returns the path of the currently executing node within the graph hierarchy.
     *
     * @return the current node path, or an empty {@link GraphPath} when no node path is set
     * @since 1.9
     */
    public GraphPath nodePath() {
        return metadata(GRAPH_NODE_PATH, new TypeRef<GraphPath>() {
        })
                .orElseGet(GraphPath::empty);
    }

    /**
     * Returns whether state cloning is disabled for this runnable configuration.
     *
     * @return {@code true} if state cloning is disabled, {@code false} otherwise
     * @since 1.9
     */
    public boolean isCloneStateDisabled() {
        return (Boolean) metadata(DISABLE_CLONE_STATE).orElse(false);
    }

    public boolean isResumeSubgraph() {
        final var nodeDepth = nodePath().elementCount();
        if (nodeDepth < 2) {
            return false;
        }
        final var subGraphId = nodePath().elementAt(nodeDepth - 2);
        return metadata(SubGraphNodeAction.resumeSubGraphId(subGraphId)).isPresent();
    }

    public <State extends AgentState, Output extends NodeOutput<State>> GraphDefinition.Dispatcher<State, Output> customDispatcher() {
        return metadata(CUSTOM_DISPATCHER, new TypeRef<GraphDefinition.Dispatcher<State, Output>>() {
        })
                .orElseThrow(() -> new IllegalStateException("Custom dispatcher not set"));
    }

    @Override
    public String toString() {
        return "RunnableConfig{ threadId=%s, checkPointId=%s, nextNode=%s, streamMode=%s, recursionLimit=%s } metadata: %s".formatted(
                threadId,
                checkPointId,
                nextNode,
                streamMode,
                recursionLimit,
                CollectionsUtils.toString(metadata)
        );
    }

}
