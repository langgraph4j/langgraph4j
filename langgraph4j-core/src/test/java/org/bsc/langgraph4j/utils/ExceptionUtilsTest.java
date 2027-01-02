package org.bsc.langgraph4j.utils;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;

import static org.bsc.langgraph4j.utils.ExceptionUtils.unwrap;
import static org.junit.jupiter.api.Assertions.assertSame;

class ExceptionUtilsTest {

    @Test
    void unwrapReturnsTheWrappedException() {
        final var failure = new IllegalStateException("failure");

        assertSame(failure, unwrap(new InvocationTargetException(failure)));
        assertSame(failure, unwrap(new CompletionException(failure)));
        assertSame(failure, unwrap(new ExecutionException(failure)));
    }

    @Test
    void unwrapStripsNestedWrappers() {
        final var failure = new IllegalStateException("failure");

        assertSame(failure, unwrap(
                new CompletionException(new ExecutionException(new InvocationTargetException(failure)))));
    }

    @Test
    void unwrapKeepsTheCauseOfTheWrappedException() {
        final var failure = new IllegalStateException("outer", new IOException("inner"));

        assertSame(failure, unwrap(failure));
        assertSame(failure, unwrap(new InvocationTargetException(failure)));
    }

    @Test
    void unwrapReturnsAWrapperWithoutCauseAsIs() {
        final var wrapper = new InvocationTargetException(null);

        assertSame(wrapper, unwrap(wrapper));
    }
}
