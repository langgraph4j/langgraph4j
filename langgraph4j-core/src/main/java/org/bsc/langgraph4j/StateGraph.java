package org.bsc.langgraph4j;

import org.bsc.langgraph4j.action.*;
import org.bsc.langgraph4j.hook.EdgeHook;
import org.bsc.langgraph4j.hook.NodeHook;
import org.bsc.langgraph4j.edge.Edge;
import org.bsc.langgraph4j.edge.EdgeCondition;
import org.bsc.langgraph4j.edge.EdgeValue;
import org.bsc.langgraph4j.hook.EdgeHooks;
import org.bsc.langgraph4j.hook.NodeHooks;
import org.bsc.langgraph4j.node.Node;
import org.bsc.langgraph4j.node.SubCompiledGraphNode;
import org.bsc.langgraph4j.node.SubStateGraphNode;
import org.bsc.langgraph4j.serializer.StateSerializer;
import org.bsc.langgraph4j.serializer.std.ObjectStreamStateSerializer;
import org.bsc.langgraph4j.state.AgentState;
import org.bsc.langgraph4j.state.AgentStateFactory;
import org.bsc.langgraph4j.state.Channel;
import org.jspecify.annotations.Nullable;

import java.util.*;
import java.util.function.Function;

import static java.lang.String.format;
import static java.util.Objects.requireNonNull;
import static java.util.concurrent.CompletableFuture.completedFuture;

/**
 * Represents a state graph with nodes and edges.
 *
 * @param <State> the type of the state associated with the graph
 */
public non-sealed class StateGraph<State extends AgentState> implements GraphDefinition<State>, LG4JLoggable {

    /**
     * Enum representing various error messages related to graph state.
     */
    public enum Errors {
        invalidNodeIdentifier("[%s] is not a valid node id!"),
        invalidEdgeIdentifier("[%s] is not a valid edge sourceId!"),
        duplicateNodeError("node with id: %s already exist!"),
        duplicateEdgeError("edge with id: %s already exist!"),
        duplicateConditionalEdgeError("conditional edge from '%s' already exist!"),
        edgeMappingIsEmpty("edge mapping is empty!"),
        missingEntryPoint("missing Entry Point"),
        entryPointNotExist("entryPoint: %s doesn't exist!"),
        finishPointNotExist("finishPoint: %s doesn't exist!"),
        missingNodeReferencedByEdge("edge sourceId '%s' refers to undefined node!"),
        missingNodeInEdgeMapping("edge mapping for sourceId: %s contains a not existent nodeId %s!"),
        invalidEdgeTarget("edge sourceId: %s has an initialized target value!"),
        duplicateEdgeTargetError("edge [%s] has duplicate targets %s!"),
        unsupportedConditionalEdgeOnParallelNode("parallel node doesn't support conditional branch, but on [%s] a conditional branch on %s have been found!"),
        illegalMultipleTargetsOnParallelNode("parallel node [%s] must have only one target, but %s have been found!"),
        unsupportedNestedParallelNode("parallel node [%s] doesn't support nested parallel branches, but its branch [%s] is itself a parallel node! wrap the nested parallel branches in a subgraph"),
        interruptionNodeNotExist( "node '%s' configured as interruption doesn't exist!"),
        validationError( "validation error: %s")
        ;

        private final String errorMessage;

        Errors(String errorMessage) {
            this.errorMessage = errorMessage;
        }

        /**
         * Creates a new GraphStateException with the formatted error message.
         *
         * @param args the arguments to format the error message
         * @return a new GraphStateException
         */
        public GraphStateException exception(Object... args) {
            return new GraphStateException(format(errorMessage, (Object[]) args));
        }
    }

    final Nodes<State> nodes = new Nodes<>();
    final Edges<State> edges = new Edges<>();
    final NodeHooks<State> nodeHooks = new NodeHooks<>();
    final EdgeHooks<State> edgeHooks = new EdgeHooks<>();

    @Nullable Function<Map<String,Object>, Map<String,Object>> inputMapper;
    @Nullable Function<Map<String,Object>, Map<String,Object>> outputMapper;
    private final AgentState.Schema schema;

    private final StateSerializer<State> stateSerializer;

    /**
     *
     * @param schema the state's schema of the graph
     * @param stateSerializer the serializer to serialize the state
     */
    public StateGraph( AgentState.Schema schema,
                       StateSerializer<State> stateSerializer ) {
        this.schema = requireNonNull(schema, "schema cannot be null");
        this.stateSerializer = Objects.requireNonNull(stateSerializer, "stateSerializer cannot be null");
    }

    /**
     *
     * @param channels the state's schema of the graph
     * @param stateSerializer the serializer to serialize the state
     */
    public StateGraph( Map<String, Channel<?>> channels,
                      StateSerializer<State> stateSerializer ) {
        this.schema = AgentState.Schema.of(channels);
        this.stateSerializer = Objects.requireNonNull(stateSerializer, "stateSerializer cannot be null");
    }

    /**
     * Constructs a new StateGraph with the specified serializer.
     *
     * @param stateSerializer the serializer to serialize the state
     */
    public StateGraph( StateSerializer<State> stateSerializer ) {
        this( AgentState.Schema.empty(), stateSerializer );
    }

    /**
     * Constructs a new StateGraph with the specified state factory.
     *
     * @param stateFactory the factory to create agent states
     */
    public StateGraph( AgentStateFactory<State> stateFactory ) {
        this( AgentState.Schema.empty(), stateFactory );
    }

    /**
     *
     * @param schema the state's schema of the graph
     * @param stateFactory the factory to create agent states
     */
    public StateGraph( AgentState.Schema schema, AgentStateFactory<State> stateFactory ) {
        this( schema, new ObjectStreamStateSerializer<>(stateFactory) );
    }

    /**
     *
     * @param channels the state's schema of the graph
     * @param stateFactory the factory to create agent states
     */
    public StateGraph( Map<String, Channel<?>> channels, AgentStateFactory<State> stateFactory ) {
        this( channels, new ObjectStreamStateSerializer<>(stateFactory) );
    }

    public StateSerializer<State> stateSerializer() {
        return stateSerializer;
    }

    /**
     * @deprecated use {@link #stateSerializer()} instead
     */
    @Deprecated( since = "1.9.8" )
    public StateSerializer<State> getStateSerializer() {
         return stateSerializer;
    }

    /**
     * @deprecated use {@link #stateFactory()} instead
     */
    @Deprecated( since = "1.9.1" )
    public final AgentStateFactory<State> getStateFactory() {
        return stateFactory();
    }

    /**
     * Returns the state factory associated with this graph.
     *
     * @return the state factory
     */
    @Override
    public final AgentStateFactory<State> stateFactory() {
        return stateSerializer.stateFactory();
    }

    /**
     * Returns the channels associated with this graph.
     * @return the channels map
     * @deprecated use {@link #channels()} instead
     */
    @Deprecated
    public Map<String, Channel<?>> getChannels() {
        return schema.channels();
    }

    public Map<String, Channel<?>> channels() {
        return schema.channels();
    }

    public AgentState.Schema schema() {
        return schema;
    }

    /**
     * Sets the input mapper for this state graph.
     * @param inputMapper the input mapper function to be set
     * @return this state graph instance
     * @since 1.9.10
     */
    public StateGraph<State> withInputMapper(@Nullable Function<Map<String,Object>, Map<String,Object>> inputMapper ) {
        this.inputMapper = inputMapper;
        return this;
    }

    /**
     * Sets the output mapper for this state graph.
     * @param outputMapper the output mapper function to be set
     * @return this state graph instance
     * @since 1.9.10
     */
    public StateGraph<State> withOutputMapper(@Nullable Function<Map<String,Object>, Map<String,Object>> outputMapper ) {
        this.outputMapper = outputMapper;
        return this;
    }

    public StateGraph<State> addWrapCallNodeHook(NodeHook.WrapCall<State> wrapCallHook ) {
        nodeHooks.wrapCalls.add( wrapCallHook );
        return this;
    }

    public StateGraph<State> addWrapCallNodeHook( String nodeId, NodeHook.WrapCall<State> wrapCallHook ) {
        nodeHooks.wrapCalls.add( nodeId, wrapCallHook );
        return this;
    }

    public StateGraph<State> addBeforeCallNodeHook(NodeHook.BeforeCall<State> beforeCallHook ) {
        nodeHooks.beforeCalls.add( beforeCallHook );
        return this;
    }

    public StateGraph<State> addBeforeCallNodeHook( String nodeId, NodeHook.BeforeCall<State> beforeCallHook ) {
        nodeHooks.beforeCalls.add( nodeId, beforeCallHook );
        return this;
    }

    public StateGraph<State> addAfterCallNodeHook(NodeHook.AfterCall<State> afterCallHook ) {
        nodeHooks.afterCalls.add( afterCallHook );
        return this;
    }

    public StateGraph<State> addAfterCallNodeHook( String nodeId, NodeHook.AfterCall<State> afterCallHook ) {
        nodeHooks.afterCalls.add( nodeId, afterCallHook );
        return this;
    }

    public StateGraph<State> addWrapCallEdgeHook(EdgeHook.WrapCall<State> wrapCallHook ) {
        edgeHooks.wrapCalls.add( wrapCallHook );
        return this;
    }

    public StateGraph<State> addWrapCallEdgeHook( String nodeId, EdgeHook.WrapCall<State> wrapCallHook ) {
        edgeHooks.wrapCalls.add( nodeId, wrapCallHook );
        return this;
    }

    public StateGraph<State> addBeforeCallEdgeHook(EdgeHook.BeforeCall<State> beforeCallHook ) {
        edgeHooks.beforeCalls.add( beforeCallHook );
        return this;
    }

    public StateGraph<State> addBeforeCallEdgeHook( String nodeId, EdgeHook.BeforeCall<State> beforeCallHook ) {
        edgeHooks.beforeCalls.add( nodeId, beforeCallHook );
        return this;
    }

    public StateGraph<State> addAfterCallEdgeHook(EdgeHook.AfterCall<State> afterCallHook ) {
        edgeHooks.afterCalls.add( afterCallHook );
        return this;
    }

    public StateGraph<State> addAfterCallEdgeHook( String nodeId, EdgeHook.AfterCall<State> afterCallHook ) {
        edgeHooks.afterCalls.add( nodeId, afterCallHook );
        return this;
    }

    /**
     * Adds a node to the graph.
     * @param node the node to be added
     * @return this state graph instance
     * @throws NullPointerException if the node is null
     * @throws GraphStateException if the node identifier is invalid or the node already exists
     * @since 1.9.6
     */
    public final StateGraph<State> add(Node<State> node) throws GraphStateException {
        requireNonNull(node, "node cannot be null");
        if (Objects.equals(node.id(), END)) {
            throw Errors.invalidNodeIdentifier.exception(END);
        }

        if (nodes.elements.contains(node)) {
            throw Errors.duplicateNodeError.exception(node.id());
        }

        nodes.elements.add(node);
        return this;

    }


    public StateGraph<State> addNode(String id, Node.ActionFactory<State> actionFactory) throws GraphStateException {
        return add( new Node<>(id, requireNonNull(actionFactory, "actionFactory cannot be null") ) );
    }

    /**
     * Adds a node to the graph.
     *
     * @param id     the identifier of the node
     * @param action the action to be performed by the node
     * @throws GraphStateException if the node identifier is invalid or the node already exists
     */
    public StateGraph<State> addNode(String id, AsyncNodeAction<State> action) throws GraphStateException {
        return addNode( id,  AsyncNodeActionWithConfig.of(action) );
    }

    /**
     *
     * @param id the identifier of the node
     * @param action the action to be performed by the node
     * @return this
     * @throws GraphStateException if the node identifier is invalid or the node already exists
     */
    public StateGraph<State> addNode(String id, AsyncNodeActionWithConfig<State> action) throws GraphStateException {
        final Node.ActionFactory<State> factory = ( config ) -> action;
        return addNode( id, factory);
    }

    /**
     * Adds node that behave as conditional edges.
     *
     * @param id  the identifier of the  node
     * @param action node action to determine the next target node
     * @param mappings  the mappings of conditions to target nodes
     * @throws GraphStateException if the node identifier is invalid, the mappings are empty, or the node already exists
     */
    public StateGraph<State> addNode(String id, AsyncCommandAction<State> action, Map<String, String> mappings) throws GraphStateException {

        // SIMPLER IMPLEMENTATION
        return addNode( id, ( state, config ) -> completedFuture(Map.of()) )
                .addConditionalEdges( id, action, mappings );

        /*
        // ALTERNATIVE IMPLEMENTATION
        final var nextNodeIdProperty = format("%s_next_node", id );

        return addNode( id, ( state, config ) ->
            action.apply( state, config ).thenApply( command ->
                mergeMap( Map.of( nextNodeIdProperty, command.gotoNode()) , command.update() ) )

        ).addConditionalEdges( id, ( state, config ) ->
            completedFuture(
                    new Command( state.<String>value( nextNodeIdProperty )
                                    .orElseThrow( () -> new IllegalStateException(format("state property '%s' has not been specified! ", nextNodeIdProperty) )),
                            Map.of( nextNodeIdProperty, MARK_FOR_REMOVAL ) ))
        , mappings );
        */
    }

    /**
     * Adds a subgraph to the state graph by creating a node with the specified identifier.
     * This implies that Subgraph share the same state with parent graph
     *
     * @param id the identifier of the node representing the subgraph
     * @param subGraph the compiled subgraph to be added
     * @return this state graph instance
     * @throws GraphStateException if the node identifier is invalid or the node already exists
     */
    public StateGraph<State> addNode(String id, CompiledGraph<State> subGraph) throws GraphStateException {
        return add(new SubCompiledGraphNode<>(id, subGraph));
    }

    /**
     * Adds a subgraph to the state graph by creating a node with the specified identifier.
     * This implies that Subgraph share the same state with parent graph
     *
     * @param id the identifier of the node representing the subgraph
     * @param subGraph the subgraph to be added. it will be compiled on compilation of the parent
     * @return this state graph instance
     * @throws GraphStateException if the node identifier is invalid or the node already exists
     */
    public StateGraph<State> addNode(String id, StateGraph<State> subGraph) throws GraphStateException {
        return add(new SubStateGraphNode<>(id, subGraph));
    }

    /**
     * Adds an edge to the graph.
     *
     * @param newEdge the edge to be added
     * @return this state graph instance
     * @throws GraphStateException if the edge identifier is invalid or the edge already exists
     * @since 1.9.6
     */
    public StateGraph<State> add( Edge<State> newEdge ) throws GraphStateException {

        if (Objects.equals(newEdge.sourceId(), END)) {
            throw Errors.invalidEdgeIdentifier.exception(END);
        }

        final var target = newEdge.target();

        if( target.id() == null ) { // CONDITIONAL EDGE
            final var mappings = target.value().mappings();

            if (mappings == null || mappings.isEmpty()) {
                throw Errors.edgeMappingIsEmpty.exception(newEdge.sourceId());
            }

            if( edges.elements.contains( newEdge ) ) {
                throw Errors.duplicateConditionalEdgeError.exception(newEdge.sourceId());
            }

            edges.elements.add( newEdge );

        }
        else { // SIMPLE EDGE
            int index = edges.elements.indexOf(newEdge);

            if (index >= 0) {
                final var newTargets = new ArrayList<>(edges.elements.get(index).targets());
                newTargets.add(newEdge.target());
                edges.elements.set(index, new Edge<>(newEdge.sourceId(), newTargets));

            } else {
                edges.elements.add(newEdge);
            }
        }

        return this;
    }

    /**
     * Adds an edge to the graph.
     *
     * @param sourceId the identifier of the source node
     * @param targetId the identifier of the target node
     * @throws GraphStateException if the edge identifier is invalid or the edge already exists
     */
    public StateGraph<State> addEdge(String sourceId, String targetId) throws GraphStateException {
        return add(new Edge<>(sourceId, new EdgeValue<State>(targetId)));
    }

    /**
     * Adds conditional edges to the graph.
     *
     * @param sourceId  the identifier of the source node
     * @param condition the condition to determine the target node
     * @param mappings  the mappings of conditions to target nodes
     * @throws GraphStateException if the edge identifier is invalid, the mappings are empty, or the edge already exists
     */
    public StateGraph<State> addConditionalEdges(String sourceId, AsyncCommandAction<State> condition, Map<String, String> mappings) throws GraphStateException {
        return add( new Edge<>(sourceId, new EdgeValue<>( new EdgeCondition<>( condition, mappings)) ));
    }

    /**
     * Adds conditional edges to the graph.
     *
     * @param sourceId  the identifier of the source node
     * @param condition the condition to determine the target node
     * @param mappings  the mappings of conditions to target nodes
     * @throws GraphStateException if the edge identifier is invalid, the mappings are empty, or the edge already exists
     */
    public StateGraph<State> addConditionalEdges(String sourceId, AsyncEdgeAction<State> condition, Map<String, String> mappings) throws GraphStateException {
        return addConditionalEdges( sourceId, AsyncCommandAction.of(condition), mappings);
    }

    void validateGraph( ) throws GraphStateException {
        for( var node : nodes.elements ) {
            node.validate();
        }

        var edgeStart = edges.edgeBySourceId(START)
                .orElseThrow(Errors.missingEntryPoint::exception);

        edgeStart.validate( nodes );

        for (Edge<State> edge : edges.elements) {
            edge.validate(nodes);
        }

        nodeHooks.validate(nodes);
        edgeHooks.validate(edges);
    }


    /**
     * Compiles the state graph into a compiled graph.
     *
     * @param config the compile configuration
     * @return a compiled graph
     * @throws GraphStateException if there are errors related to the graph state
     */
    public CompiledGraph<State> compile( CompileConfig config ) throws GraphStateException {
        Objects.requireNonNull(config, "config cannot be null");

        validateGraph();

        return new CompiledGraph<>(this, config);
    }

    /**
     * Compiles the state graph into a compiled graph.
     *
     * @return a compiled graph
     * @throws GraphStateException if there are errors related to the graph state
     */
    public CompiledGraph<State> compile() throws GraphStateException {
        return compile(CompileConfig.builder().build());
    }


    /**
     * Applies a reducer function to process the nodes and edges of this graph.
     *
     * <p>This method allows external processing of the graph structure by applying a
     * custom reduction function that receives all nodes and edges.
     *
     * @param <Output> the type of output produced by the reducer
     * @param reducer the reducer function to apply
     * @return the output produced by the reducer
     */
    @Override
    public <Output> Output reduce( Reducer<State, Output> reducer ) {
        return reducer.apply( nodes, edges );
    }

}

