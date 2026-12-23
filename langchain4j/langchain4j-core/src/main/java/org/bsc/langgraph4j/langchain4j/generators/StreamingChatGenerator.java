package org.bsc.langgraph4j.langchain4j.generators;

import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.model.chat.response.ChatResponseMetadata;
import dev.langchain4j.model.chat.response.StreamingChatResponseHandler;
import org.bsc.async.AsyncGenerator;
import org.bsc.async.v5.AsyncGeneratorFlow;
import org.bsc.async.v5.BlockingQueueProcessor;
import org.bsc.langgraph4j.HasMetadata;
import org.bsc.langgraph4j.LG4JLoggable;
import org.bsc.langgraph4j.state.AgentState;
import org.bsc.langgraph4j.streaming.StreamingOutput;
import org.bsc.langgraph4j.streaming.StreamingOutputEnd;

import java.util.*;
import java.util.concurrent.Executor;
import java.util.function.Function;

import static java.util.Optional.ofNullable;


public class StreamingChatGenerator<State extends AgentState> implements AsyncGenerator<StreamingOutput<State>>, AsyncGenerator.HasResultValue, LG4JLoggable {

    private static class Metadata implements HasMetadata {

        public static Metadata of( ChatResponse response ) {
            return new Metadata( response );
        }

        private final ChatResponseMetadata responseMetadata;
        private final Map<String,Object> aiMessageAttributes;

        private Metadata(ChatResponse response) {

            this.responseMetadata = response.metadata();
            this.aiMessageAttributes = response.aiMessage().attributes();

        }

        @Override
        public Optional<Object> metadata(String key) {
            if( Objects.equals(key, "chatResponseMetadata") ) {
                return Optional.of( responseMetadata );
            }
            return ofNullable(aiMessageAttributes).map( m -> m.get(key));
        }

        @Override
        public Set<String> metadataKeys() {
            final var keys = new HashSet<String>();
            keys.add( "chatResponseMetadata" );
            if( aiMessageAttributes != null ) {
                keys.addAll( aiMessageAttributes.keySet() );
            }
            return keys;
        }

    }
    /**
     * Builder class for constructing instances of LLMStreamingGenerator.
     *
     * @param <State> the type of the state extending AgentState
     */
    public static class Builder<State extends AgentState> {
        private Function<ChatResponse,  Map<String,Object>> mapResult;
        private String startingNode;
        private State startingState;
        private boolean emitStreamingOutputEnd;

        public Builder<State> emitStreamingOutputEnd( boolean emitStreamingOutputEnd ) {
            this.emitStreamingOutputEnd = emitStreamingOutputEnd;
            return this;
        }

        /**
         * Sets the mapping function for the builder.
         *
         * @param mapResult a function to map the response to a result
         * @return the builder instance
         */
        public Builder<State> mapResult(Function<ChatResponse, Map<String,Object>> mapResult ) {
            this.mapResult = mapResult;
            return this;
        }

        /**
         * Sets the starting node for the builder.
         *
         * @param node the starting node
         * @return the builder instance
         */
        public Builder<State> startingNode(String node ) {
            this.startingNode = node;
            return this;
        }

        /**
         * Sets the starting state for the builder.
         *
         * @param state the initial state
         * @return the builder instance
         */
        public Builder<State> startingState(State state ) {
            this.startingState = state;
            return this;
        }

        /**
         * Builds and returns an instance of LLMStreamingGenerator.
         *
         * @return a new instance of LLMStreamingGenerator
         */
        public StreamingChatGenerator<State> build() {
            return new StreamingChatGenerator<>( this );
        }
    }

    /**
     * Creates a new Builder instance for LLMStreamingGenerator.
     *
     * @param <State> the type of the state extending AgentState
     * @return a new Builder instance
     */
    public static <State extends AgentState> StreamingChatGenerator.Builder<State> builder() {
        return new StreamingChatGenerator.Builder<>();
    }

    final StreamingChatResponseHandler handler;
    final AsyncGeneratorFlow.Generator<StreamingOutput<State>> delegate;

    /**
     * Constructs an LLMStreamingGenerator with the specified parameters.
     *
     * @param builder a builder for constructing the  async generator
     */
    private StreamingChatGenerator( Builder<State> builder) {

        final var processor = new BlockingQueueProcessor<StreamingOutput<State>>();

        this.delegate = AsyncGeneratorFlow.builder()
                            .processor(processor)
                            .emitterExecutor(Runnable::run)
                            .build();

        this.handler = new StreamingChatResponseHandler() {

            @Override
            public void onPartialResponse(String token) {
                log.trace("onNext: {}", token);
                final var output = new StreamingOutput<>( token,
                        builder.startingNode,
                        builder.startingState,
                        null );
                processor.dispatcher().dispatchAsync( AsyncGenerator.Data.of( output ) );

            }

            @Override
            public void onCompleteResponse(ChatResponse chatResponse) {
                log.trace("onComplete: {}", chatResponse);

                if( builder.emitStreamingOutputEnd ) {

                    final var output = new StreamingOutputEnd<>(
                            chatResponse.aiMessage().text(),
                            builder.startingNode,
                            builder.startingState,
                            Metadata.of( chatResponse ) );

                    processor.dispatcher().dispatchAsync( AsyncGenerator.Data.of(output));
                }
                processor.dispatcher().dispatchAsync( AsyncGenerator.Data.done( builder.mapResult.apply(chatResponse) ));

            }

            @Override
            public void onError(Throwable error) {
                log.trace("onError", error);
                processor.dispatcher().dispatchAsync( AsyncGenerator.Data.error(error) );
            }
        };
    }

    @Override
    public final  Data<StreamingOutput<State>> next() {
        return delegate.next();
    }

    @Override
    public final Executor executor() {
        return delegate.executor();
    }

    @Override
    public final Optional<Object> resultValue() {
        return delegate.resultValue();
    }

    /**
     * Returns the StreamingResponseHandler associated with this generator.
     *
     * @return the handler for streaming responses
     */
    public StreamingChatResponseHandler handler() {
        return handler;
    }

}