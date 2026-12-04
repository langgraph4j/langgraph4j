//DEPS org.bsc.langgraph4j:langgraph4j-bom:1.9-SNAPSHOT@pom
//DEPS org.bsc.langgraph4j:langgraph4j-springai-agentexecutor:1.9-SNAPSHOT
//DEPS org.springframework.ai:spring-ai-bom:2.1.0@pom
//DEPS org.springframework.ai:spring-ai-client-chat
//DEPS org.springframework.ai:spring-ai-openai
//DEPS org.springframework.ai:spring-ai-ollama
//DEPS org.springframework.ai:spring-ai-google-genai
//DEPS org.springaicommunity:spring-ai-agent-utils-bom:0.14.0@pom
//DEPS org.springaicommunity:spring-ai-agent-utils
//SOURCES org/bsc/langgraph4j/spring/ai/AIModel.java

import org.bsc.langgraph4j.CompileConfig;
import org.bsc.langgraph4j.GraphInput;
import org.bsc.langgraph4j.GraphResult;
import org.bsc.langgraph4j.RunnableConfig;
import org.bsc.langgraph4j.checkpoint.FileSystemSaver;
import org.bsc.langgraph4j.spring.ai.AIModel;
import org.bsc.langgraph4j.spring.ai.agentexecutor.AgentExecutorEx;
import org.bsc.langgraph4j.spring.ai.serializer.jackson.SpringAIJacksonStateSerializer;
import org.bsc.langgraph4j.streaming.StreamingOutput;
import org.springaicommunity.agent.tools.FileSystemTools;
import org.springaicommunity.agent.tools.ShellTools;
import org.springaicommunity.agent.tools.SkillsTool;
import org.springframework.ai.chat.messages.UserMessage;

import java.nio.file.Paths;
import java.util.Map;


/**
 * Javelite App
 *
 *
 */
public class JbALMAgent {

    public static void main(String[] args) throws Exception {

        var app = new JbALMAgent();

        app.run();
    }

    public void run() throws Exception {

        final var stateSerializer = new SpringAIJacksonStateSerializer<>(AgentExecutorEx.State::new);
        final var almAgent = AgentExecutorEx.builder()
                .stateSerializer(stateSerializer)
                .chatModel( AIModel.OLLAMA.chatModel("qwen3.5") )
                .streaming(true)
                .tool( SkillsTool.builder()
                        .addSkillsDirectory("/Users/bsorrentino/WORKSPACES/AI/skills")
                        .build())
                // Required for skills to load reference files
                .toolsFromObject(FileSystemTools.builder().build())
                // Required for skills to execute scripts
                .toolsFromObject(ShellTools.builder().build())
                .build();

        final var saver = new FileSystemSaver( Paths.get("target", "checkpoint"), stateSerializer);

        final var compileConfig = CompileConfig.builder()
                .recursionLimit(100)
                .checkpointSaver(saver)
                .build();

        final var runnableConfig = RunnableConfig.builder()
                .threadId("agent-alm-001")
                .build();

        final var input = """
        move to next dev release 1.9-SNAPSHOT
        """;

        final var result = almAgent.compile(compileConfig).stream(
                GraphInput.args(Map.of("messages", new UserMessage(input))),
                runnableConfig)
                .forEachAsync( output -> {
                    if( output instanceof StreamingOutput<AgentExecutorEx.State> streamingOutput ) {
                        if( !streamingOutput.chunk().isBlank())
                            System.out.println(streamingOutput.chunk());
                    } else {
                        System.out.println(output.node());
                        output.state().lastMessage()
                                .ifPresent(System.out::println);
                    }
                })
                .thenApply(GraphResult::from )
                .join();

    }


}
