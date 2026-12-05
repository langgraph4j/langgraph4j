package org.bsc.langgraph4j.spring.agent_utils;

import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.springaicommunity.agent.tools.FileSystemTools;
import org.springaicommunity.agent.tools.SkillsTool;
import org.springframework.core.io.ClassPathResource;

import java.io.IOException;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.*;

public class SkillsToolTest {


    @Test
    void installSkill() throws IOException {

        final var destinationDirectory = System.getProperty("java.io.tmpdir");

        final var installer = SkillInstaller.builder()
                .installDirectory( destinationDirectory )
                .build();

        final var path = installer.install("/skills/agent-commit");

        assertNotNull(path);
        assertTrue( path.resolve("SKILL.md").toFile().exists());
        assertTrue( path.resolve("conventional-commit.md").toFile().exists());
    }

    @Test
    void loadSkillResources() {
        final var res = new ClassPathResource("skills/agent-commit");

        final var tool = SkillsTool.builder()
                .addSkillsResource( res )
                .build();


        final var skill = tool.call("""
        {
            "command": "agent-commit"
        }
        """);

        assertNotNull(skill);


    }
    @Test
    void fileSystemToolWithWorkspaces() throws IOException {

        final var res = new ClassPathResource("skills/agent-commit");

        final var tool = FileSystemTools.builder()
                .workingDirectory( res.getFilePath() )
                .build();


        var content = tool.read("conventional-commit.md", 0, Integer.MAX_VALUE);
        assertNotNull(content);
        var lines = content.split("\n");
        assertEquals( "1\t# Conventional Commit guidelines", Arrays.stream(lines)
                .map(String::trim)
                .filter( l -> l.startsWith("1\t"))
                .findFirst().orElse(""));


    }

    @Test
    @Disabled
    void fileSystemTool() throws IOException {


        final var res = new ClassPathResource("skills/agent-commit");
        final var tool = FileSystemTools.builder()
                .workingDirectory( res.getFilePath() )
                .build();


        var content = tool.read("conventional-commit.md", 0, Integer.MAX_VALUE);
        assertNotNull(content);
        var lines = content.split("\n");
        assertEquals( "1\t# Conventional Commit guidelines", Arrays.stream(lines)
                .map(String::trim)
                .filter( l -> l.startsWith("1\t"))
                .findFirst().orElse(""));


        content = tool.read("/Users/bsorrentino/WORKSPACES/GITHUB.langgraph4j/langgraph4j/spring-ai/spring-ai-agent/pom.xml", 0, Integer.MAX_VALUE);
        assertNotNull(content);

        lines = content.split("\n");
        assertEquals( "1\t<?xml version=\"1.0\" encoding=\"UTF-8\"?>", Arrays.stream(lines)
                .map(String::trim)
                .filter( l -> l.startsWith("1\t"))
                .findFirst().orElse(""));

    }
}
