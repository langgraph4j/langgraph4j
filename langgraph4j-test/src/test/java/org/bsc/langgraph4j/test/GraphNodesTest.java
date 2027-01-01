package org.bsc.langgraph4j.test;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;
import static org.bsc.langgraph4j.action.AsyncNodeAction.node_async;
import static org.bsc.langgraph4j.action.AsyncNodeActionWithConfig.of;
import static org.bsc.langgraph4j.test.TestGraphs.approval;
import static org.bsc.langgraph4j.test.TestGraphs.parallelSearch;
import static org.bsc.langgraph4j.test.TestGraphs.singleNode;
import static org.bsc.langgraph4j.test.TestGraphs.withCompiledSubgraph;
import static org.bsc.langgraph4j.test.TestGraphs.withMergedSubgraph;
import static org.bsc.langgraph4j.test.TestGraphs.withSubgraphAsBranch;

class GraphNodesTest {

    @Test
    void shouldThrowWhenAllIsNull() {
        assertThatNullPointerException().isThrownBy(() -> new GraphNodes(null, Set.of())).withMessage("all cannot be null");
    }

    @Test
    void shouldThrowWhenParallelBranchesIsNull() {
        assertThatNullPointerException().isThrownBy(() -> new GraphNodes(Set.of(), null)).withMessage("parallelBranches cannot be null");
    }

    @Test
    void shouldListTheNodesWhenTheGraphHasNoSubgraph() throws Exception {
        assertThat(new GraphNodes(approval()).all()).containsExactlyInAnyOrder("ask", "pay");
    }

    @Test
    void shouldListEveryNodeWhenTheGraphHasAParallelStep() throws Exception {
        assertThat(new GraphNodes(parallelSearch()).all())
                .containsExactlyInAnyOrder("search", "web", "documents", "merge", "__PARALLEL__(search)");
    }

    @Test
    void shouldKeepTheIdsWhenTheSubgraphIsCompiled() throws Exception {
        assertThat(new GraphNodes(withCompiledSubgraph(parallelSearch())).all())
                .containsExactlyInAnyOrder("agent", "search", "web", "documents", "merge", "__PARALLEL__(search)");
    }

    @Test
    void shouldPrefixTheIdsWhenTheSubgraphIsMerged() throws Exception {
        assertThat(new GraphNodes(withMergedSubgraph(parallelSearch())).all())
                .containsExactlyInAnyOrder("agent-search", "agent-web", "agent-documents", "agent-merge", "__PARALLEL__(agent-search)");
    }

    @Test
    void shouldPrefixTheIdsWhenTheMergedSubgraphIsInsideACompiledOne() throws Exception {
        assertThat(new GraphNodes(withCompiledSubgraph(withMergedSubgraph(parallelSearch()))).all())
                .containsExactlyInAnyOrder("agent", "agent-search", "agent-web", "agent-documents", "agent-merge", "__PARALLEL__(agent-search)");
    }

    @Test
    void shouldListItsNodesWhenTheCompiledSubgraphIsInsideAMergedOne() throws Exception {
        assertThat(new GraphNodes(withMergedSubgraph(withCompiledSubgraph(parallelSearch()))).all())
                .containsExactlyInAnyOrder("agent-agent", "search", "web", "documents", "merge", "__PARALLEL__(search)");
    }

    @Test
    void shouldFindTheBranchesWhenTheGraphHasAParallelStep() throws Exception {
        assertThat(new GraphNodes(parallelSearch()).parallelBranches()).containsExactlyInAnyOrder("web", "documents");
    }

    @Test
    void shouldFindTheBranchesWhenTheyAreInACompiledSubgraph() throws Exception {
        assertThat(new GraphNodes(withCompiledSubgraph(parallelSearch())).parallelBranches()).containsExactlyInAnyOrder("web", "documents");
    }

    @Test
    void shouldPrefixTheBranchesWhenTheyAreInAMergedSubgraph() throws Exception {
        assertThat(new GraphNodes(withMergedSubgraph(parallelSearch())).parallelBranches()).containsExactlyInAnyOrder("agent-web", "agent-documents");
    }

    @Test
    void shouldPrefixTheBranchesWhenTheMergedSubgraphIsInsideACompiledOne() throws Exception {
        assertThat(new GraphNodes(withCompiledSubgraph(withMergedSubgraph(parallelSearch()))).parallelBranches())
                .containsExactlyInAnyOrder("agent-web", "agent-documents");
    }

    @Test
    void shouldHideItsNodesWhenTheBranchIsASubgraph() throws Exception {
        assertThat(new GraphNodes(withSubgraphAsBranch(singleNode("model", of(node_async(state -> Map.of()))))).parallelBranches())
                .containsExactlyInAnyOrder("agent", "model", "documents");
    }

    @Test
    void shouldStayTheSameWhenTheOriginalSetsAreModified() {
        var ids = new HashSet<>(Set.of("search"));
        var graphNodes = new GraphNodes(ids, ids);

        ids.add("other");

        assertThat(graphNodes).isEqualTo(new GraphNodes(Set.of("search"), Set.of("search")));
        assertThat(graphNodes.all()).isUnmodifiable();
        assertThat(graphNodes.parallelBranches()).isUnmodifiable();
    }
}
