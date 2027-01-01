package org.bsc.langgraph4j.test.samples;

import org.bsc.langgraph4j.RunnableConfig;
import org.bsc.langgraph4j.action.NodeAction;
import org.bsc.langgraph4j.state.AgentState;
import org.bsc.langgraph4j.test.GraphTester;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.bsc.langgraph4j.test.GraphRunAssert.assertThat;
import static org.bsc.langgraph4j.test.samples.RefundGraph.ASK_MANAGER_APPROVAL;
import static org.bsc.langgraph4j.test.samples.RefundGraph.CHECK_AMOUNT;
import static org.bsc.langgraph4j.test.samples.RefundGraph.PAY_CUSTOMER;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** How to test a graph with {@link GraphTester}. */
class RefundGraphTest {

    private GraphTester<AgentState> graphTester;

    @BeforeEach
    void setUp() throws Exception {
        graphTester = new GraphTester<>(RefundGraph.build());
    }

    @Test
    void shouldPayCustomerWhenRefundIsSmall() {
        assertThat(graphTester.run(Map.of("amount", 30)))
                .isCompleted()
                .visitedExactly(CHECK_AMOUNT, PAY_CUSTOMER)
                .hasState("answer", "Refund paid");
    }

    @Test
    void shouldNotPayCustomerWhenManagerHasNotApproved() {
        assertThat(graphTester.run(Map.of("amount", 500))).isInterrupted().didNotVisit(PAY_CUSTOMER);
    }

    @Test
    void shouldPayCustomerWhenManagerApproves() {
        graphTester.run(Map.of("amount", 500));

        assertThat(graphTester.resume(Map.of("approvedBy", "manager")))
                .isCompleted()
                .visitedExactly(ASK_MANAGER_APPROVAL, PAY_CUSTOMER)
                .hasState("approvedBy", "manager");
    }

    @Test
    void shouldKeepCustomersApartWhenThreadIdsDiffer() {
        graphTester.withConfig(thread("customer-1")).run(Map.of("amount", 500));
        graphTester.withConfig(thread("customer-2")).run(Map.of("amount", 30));

        assertThat(graphTester.withConfig(thread("customer-1")).resume())
                .isCompleted()
                .hasState("amount", 500);
    }

    @Test
    void shouldReportTheErrorWhenPaymentFails() throws Exception {
        NodeAction<AgentState> payCustomer = mock();
        when(payCustomer.apply(any())).thenThrow(new IllegalStateException("bank unavailable"));

        assertThat(new GraphTester<>(RefundGraph.build(payCustomer)).run(Map.of("amount", 30))).failure()
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("bank unavailable");
    }

    private static RunnableConfig thread(String threadId) {
        return RunnableConfig.builder().threadId(threadId).build();
    }
}
