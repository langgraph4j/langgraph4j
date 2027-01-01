package org.bsc.langgraph4j.test;

import org.bsc.langgraph4j.CompiledGraph;
import org.bsc.langgraph4j.StateGraph;
import org.bsc.langgraph4j.edge.EdgeValue;
import org.bsc.langgraph4j.node.Node;
import org.bsc.langgraph4j.node.ParallelNode;
import org.bsc.langgraph4j.node.SubCompiledGraphNode;
import org.bsc.langgraph4j.node.SubStateGraphNode;
import org.bsc.langgraph4j.state.AgentState;
import org.bsc.langgraph4j.utils.TryFunction;

import java.util.Set;
import java.util.stream.Stream;

import static java.util.Objects.requireNonNull;
import static java.util.stream.Collectors.toUnmodifiableSet;

/**
 * The node ids of a graph, its subgraphs included.
 *
 * @param all all the node ids
 * @param parallelBranches the ids of the nodes that run inside a parallel step, whose visit is not visible
 */
public record GraphNodes(Set<String> all, Set<String> parallelBranches) {

    public GraphNodes {
        all = Set.copyOf(requireNonNull(all, "all cannot be null"));
        parallelBranches = Set.copyOf(requireNonNull(parallelBranches, "parallelBranches cannot be null"));
    }

    <State extends AgentState> GraphNodes(CompiledGraph<State> graph) {
        this(graphsIn(graph).flatMap(GraphNodes::idsIn).collect(toUnmodifiableSet()),
                graphsIn(graph).flatMap(GraphNodes::parallelBranchesIn).collect(toUnmodifiableSet()));
    }

    /** The graph and its compiled subgraphs, at every level. A merged subgraph is already part of its parent. */
    private static <State extends AgentState> Stream<CompiledGraph<State>> graphsIn(CompiledGraph<State> graph) {
        return Stream.concat(Stream.of(graph), compiledSubgraphsIn(graph.stateGraph).flatMap(GraphNodes::graphsIn));
    }

    private static <State extends AgentState> Stream<CompiledGraph<State>> compiledSubgraphsIn(StateGraph<State> graph) {
        return graph.reduce((nodes, edges) -> nodes.elements.stream()
                .flatMap(node -> node instanceof SubStateGraphNode<State> merged ? compiledSubgraphsIn(merged.subGraph()) : compiledSubgraph(node)));
    }

    private static <State extends AgentState> Stream<CompiledGraph<State>> compiledSubgraph(Node<State> node) {
        return Stream.of(node)
                .filter(SubCompiledGraphNode.class::isInstance)
                .map(subgraph -> ((SubCompiledGraphNode<State>) subgraph).subGraph())
                .map(TryFunction.Try(StateGraph::compile));
    }

    private static <State extends AgentState> Stream<String> idsIn(CompiledGraph<State> graph) {
        return graph.reduce((nodes, edges) -> Stream.concat(
                nodes.elements.stream().map(Node::id),
                edges.elements.stream().filter(edge -> edge.isParallel()).map(edge -> ParallelNode.formatNodeId(edge.sourceId()))));
    }

    private static <State extends AgentState> Stream<String> parallelBranchesIn(CompiledGraph<State> graph) {
        return graph.reduce((nodes, edges) -> edges.elements.stream()
                .filter(edge -> edge.isParallel())
                .flatMap(edge -> edge.targets().stream())
                .map(EdgeValue::id)
                .flatMap(branch -> nodes.elements.stream().filter(node -> node.id().equals(branch)))
                .flatMap(branch -> Stream.concat(
                        Stream.of(branch.id()),
                        compiledSubgraph(branch).flatMap(GraphNodes::graphsIn).flatMap(GraphNodes::idsIn))));
    }
}
