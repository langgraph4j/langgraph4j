package org.bsc.langgraph4j.agent.skill;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class SkillParserTest {

    private static List<String> allowedToolsOf(String allowedToolsValue) {
        final var markdown = """
                ---
                name: drawio
                description: Generate draw.io diagrams as .drawio files
                allowed-tools: %s
                ---
                # Body
                """.formatted(allowedToolsValue);

        return SkillParser.of(markdown)
                .getFrontMatter()
                .getStringList("allowed-tools")
                .orElseThrow();
    }

    @ParameterizedTest
    @ValueSource(strings = {"\n", "\r\n"})
    void preservesDashesInsideFrontMatterValues(String newline) {
        String markdown = String.join(newline,
                "---",
                "name: demo-skill",
                "description: compare before---after",
                "allowed-tools: Read",
                "---",
                "# Body");

        final var parser = SkillParser.of(markdown);

        assertEquals("compare before---after", parser.getFrontMatter().values().get("description"));
        assertEquals(List.of("Read"), parser.getFrontMatter().getStringList("allowed-tools").orElseThrow());
        assertEquals("# Body", parser.getContent());
    }

    @Test
    void preservesDashesInsideMultilineFrontMatter() {
        String markdown = """
                ---
                name: demo-skill
                description: |
                  Compare before---after
                  Keep the next line
                ---
                # Body
                """;

        final var parser = SkillParser.of(markdown);

        assertEquals("""
        Compare before---after
        Keep the next line""", parser.getFrontMatter().values().get("description"));
        assertEquals("# Body", parser.getContent());
    }

    @ParameterizedTest
    @ValueSource(strings = {"----", "--- note"})
    void preservesMarkdownWithoutAnOpeningDelimiter(String firstLine) {
        final var markdown = """
        %s
        
        Note: keep this text.
        
        ---
        # More text
        """.formatted(firstLine);

        final var parser = SkillParser.of(markdown);

        assertTrue(parser.getFrontMatter().values().isEmpty());
        assertEquals(markdown, parser.getContent());
    }

    @Test
    void requiresAClosingDelimiterLine() {
        String markdown = """
                ---
                name: demo-skill
                description: before---after
                """;

        final var parser = SkillParser.of(markdown);

        assertTrue(parser.getFrontMatter().values().isEmpty());
        assertEquals(markdown, parser.getContent());
    }

    @Test
    void parsesYamlMultilineDescriptionBlock() {
        String markdown = """
                ---
                name: demo-skill
                description: |
                  First line
                  Second line

                  Fourth line
                ---
                # Body
                line1
                line2
                """;

        final var parser = SkillParser.of(markdown);

        assertEquals("demo-skill", parser.getFrontMatter().values().get("name"));
        assertEquals("""
        First line
        Second line

        Fourth line""", parser.getFrontMatter().values().get("description"));
        assertEquals("""
                # Body
                line1
                line2""", parser.getContent());
    }

    private static Map<String, Object> frontMatterOf(String blockHeader) {
        return SkillParser.of("""
                ---
                name: demo-skill
                description: %s
                  Use this skill when: the user asks
                  for a diagram

                  Other cases:
                    - flowchart
                    - sequence
                  as needed
                allowed-tools: Read
                ---
                # Body
                """.formatted(blockHeader)).getFrontMatter().values();
    }

    @ParameterizedTest
    @ValueSource(strings = {"|", "|-", "|+", "|2", "|2-", "|-2", "| # comment"})
    void parsesYamlLiteralBlock(String blockHeader) {
        assertEquals(Map.of(
                "name", "demo-skill",
                "description", """
                        Use this skill when: the user asks
                        for a diagram

                        Other cases:
                          - flowchart
                          - sequence
                        as needed""",
                "allowed-tools", "Read"), frontMatterOf(blockHeader));
    }

    @ParameterizedTest
    @ValueSource(strings = {">", ">-", ">+", ">2", ">2-", ">-2", "> # comment"})
    void parsesYamlFoldedBlock(String blockHeader) {
        assertEquals(Map.of(
                "name", "demo-skill",
                "description", """
                        Use this skill when: the user asks for a diagram
                        Other cases:
                          - flowchart
                          - sequence
                        as needed""",
                "allowed-tools", "Read"), frontMatterOf(blockHeader));
    }

    @ParameterizedTest
    @ValueSource(strings = {"|x", ">= 2 files", "> quoted", "|-|"})
    void keepsValuesThatOnlyLookLikeABlock(String value) {
        final var parser = SkillParser.of("---\nname: demo-skill\ndescription: " + value + "\n---\nbody");

        assertEquals(value, parser.getFrontMatter().values().get("description"));
    }

    @Test
    void preservesSingleLineFrontMatterValues() {
        String markdown = """
                ---
                name: demo-skill
                description: "Single line"
                ---
                body
                line1
                line2
                """;

        final var parser = SkillParser.of(markdown);

        assertEquals("Single line", parser.getFrontMatter().values().get("description"));
        assertEquals("""
                    body
                    line1
                    line2""", parser.getContent());
    }

    @Test
    void parsesYamlAllowedToolsBlock() {
        String markdown = """
                ---
                name: demo-skill
                description: this is a allowed-tools demo
                allowed-tools: a b c
                ---
                # Body
                line1
                line2
                """;

        final var parser = SkillParser.of(markdown);

        assertEquals("demo-skill", parser.getFrontMatter().values().get("name"));
        assertEquals("this is a allowed-tools demo", parser.getFrontMatter().values().get("description"));
        assertEquals("a b c", parser.getFrontMatter().values().get("allowed-tools"));
        final var allowedTools = parser.getFrontMatter().getStringList("allowed-tools");
        assertTrue(allowedTools.isPresent());
        assertEquals(List.of( "a", "b", "c"), allowedTools.get());
        assertEquals("""
                # Body
                line1
                line2""", parser.getContent());

    }

    @Test
    void parsesYamlArraySyntax() {
        String markdown = """
                ---
                name: demo-skill
                description: |
                    this is an array demo
                allowed-tools:
                  - Bash:grep
                  - Bash:curl
                  - Read
                ---
                # Body
                line1
                line2
                """;

        final var parser = SkillParser.of(markdown);

        assertEquals("demo-skill", parser.getFrontMatter().values().get("name"));
        assertEquals("this is an array demo", parser.getFrontMatter().values().get("description"));
        final var expectedAllowedTools = List.of("Bash:grep", "Bash:curl", "Read");
        assertEquals(expectedAllowedTools, parser.getFrontMatter().values().get("allowed-tools"));
        final var allowedTools = parser.getFrontMatter().getStringList("allowed-tools");
        assertTrue(allowedTools.isPresent());
        assertEquals(expectedAllowedTools, allowedTools.get());
        assertEquals("""
                # Body
                line1
                line2""", parser.getContent());
    }

    @Test
    void removesQuotesFromYamlArrayItems() {
        String markdown = """
                ---
                name: demo-skill
                description: this is a quoted array demo
                allowed-tools:
                  - "Bash(npx brandmd *)"
                  - 'Read'
                  - Write
                ---
                # Body
                """;

        final var allowedTools = SkillParser.of(markdown).getFrontMatter().getStringList("allowed-tools");

        assertEquals(List.of("Bash(npx brandmd *)", "Read", "Write"), allowedTools.orElseThrow());
    }

    /**
     * {@code FrontMatter} is a public record, so a caller may build one whose value is neither a
     * {@code String} nor a {@code List}. Asking for such a value as a list reports a problem, and the
     * report has to name the offending property: the message template is written with {@code %s} but
     * was never formatted, so the caller only ever saw a literal {@code %s}.
     */
    @Test
    void typeMismatchErrorNamesTheOffendingProperty() {

        final var frontMatter = new SkillParser.FrontMatter( Map.of( "allowed-tools", 42 ) );

        final var error = assertThrows( IllegalStateException.class,
                () -> frontMatter.getStringList( "allowed-tools" ) );

        assertTrue( error.getMessage().contains( "'allowed-tools'" ),
                "the error should name the property, but was: " + error.getMessage() );

        assertFalse(error.getMessage().contains("%s"), "the error should not leak an unformatted placeholder, but was: " + error.getMessage());
    }

    @Test
    void splitsCommaSeparatedTools() {
        // the exact form used by langgraph4j-core/src/test/resources/skills/drawio-mcp/SKILL.md
        assertEquals(List.of("Bash", "Write"), allowedToolsOf("Bash, Write"));
    }

    @Test
    void splitsCommaSeparatedToolsWithoutSpace() {
        assertEquals(List.of("Bash", "Write"), allowedToolsOf("Bash,Write"));
    }

    @Test
    void doesNotProduceEmptyEntriesForRepeatedSeparators() {
        assertEquals(List.of("Bash", "Write"), allowedToolsOf("Bash,  Write"));
        assertEquals(List.of("Bash", "Write"), allowedToolsOf("Bash  Write"));
    }

    @Test
    void keepsSpaceSeparatedToolsWorking() {
        assertEquals(List.of("a", "b", "c"), allowedToolsOf("a b c"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"[Bash, Write]", "[Bash,Write]", "[ Bash , Write ]", "[\"Bash\", \"Write\"]", "['Bash', 'Write']", "[Bash, Write, ]"})
    void parsesYamlFlowSequence(String allowedToolsValue) {
        assertEquals(List.of("Bash", "Write"), allowedToolsOf(allowedToolsValue));
    }

    @Test
    void parsesYamlFlowSequenceAsAList() {
        String markdown = """
                ---
                name: demo-skill
                description: this is a flow sequence demo
                allowed-tools: ["Bash(echo a, b)", Bash(git status:*), Read]
                tags: []
                ---
                # Body
                """;

        final var values = SkillParser.of(markdown).getFrontMatter().values();

        assertEquals(List.of("Bash(echo a, b)", "Bash(git status:*)", "Read"), values.get("allowed-tools"));
        assertEquals(List.of(), values.get("tags"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"[Beta] Draw diagrams [draw.io]", "[Beta] Draw diagrams", "[draft", "[a,,b]"})
    void keepsValuesThatOnlyLookLikeAFlowSequence(String value) {
        final var parser = SkillParser.of("---\nname: demo-skill\ndescription: " + value + "\n---\nbody");

        assertEquals(value, parser.getFrontMatter().values().get("description"));
    }

    private static Map<String, Object> valuesOf(String frontMatter) {
        return SkillParser.of("---\n" + frontMatter + "---\n# Body\n").getFrontMatter().values();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "Draw diagrams.\n  Use this skill when: the user asks\n\n  for a diagram",
            "\n  Draw diagrams.\n  # comment\n  Use this skill when: the user asks\n\n  for a diagram",
            "\"Draw diagrams.\n  Use this skill when: the user asks\n\n  for a diagram\"",
            "\n  'Draw diagrams. Use this skill when: the user asks\n\n  for a diagram'"})
    void parsesYamlValueWrappedOnMoreLines(String description) {
        assertEquals(Map.of(
                "name", "demo-skill",
                "description", "Draw diagrams. Use this skill when: the user asks\nfor a diagram",
                "allowed-tools", "Read"), valuesOf("""
                name: demo-skill
                description: %s
                allowed-tools: Read
                """.formatted(description)));
    }

    @Test
    void keepsHashLinesInsideAQuotedValue() {
        assertEquals(Map.of("description", "Draw diagrams #1 tool"), valuesOf("""
                description: "Draw diagrams
                  #1 tool"
                """));
    }

    @Test
    void parsesYamlNestedMapping() {
        assertEquals(Map.of(
                "name", "demo-skill",
                "description", "this is a nested mapping demo",
                "metadata", Map.of(
                        "name", "Demo",
                        "description", "Shown in the catalog",
                        "tags", List.of("a", "b"),
                        "author", Map.of("name", "Jane")),
                "license", "MIT"), valuesOf("""
                name: demo-skill
                description: this is a nested mapping demo
                metadata:
                  # catalog entry
                  name: Demo
                  description: >
                    Shown in
                    the catalog
                  tags:
                  - a
                  - b

                  author:
                    name: Jane
                license: MIT
                """));
    }

    @Test
    void parsesYamlArrayWithWrappedItemsAndComments() {
        assertEquals(Map.of(
                "name", "demo-skill",
                "allowed-tools", List.of("Read", "Bash(git status:*)", "Write", "Grep"),
                "license", "MIT"), valuesOf("""
                name: demo-skill
                allowed-tools:
                  # read only
                  - Read

                  - Bash(git
                    status:*)
                  # changes files
                  - Write
                  -
                    Grep
                license: MIT
                """));
    }

    @Test
    void keepsTheKeysOfAnArrayItemOutOfTheFrontMatter() {
        final var values = valuesOf("""
                name: demo-skill
                servers:
                  - url: http://localhost
                    name: local
                """);

        assertEquals("demo-skill", values.get("name"));
        assertEquals(2, values.size());
    }

    @Test
    void parsesYamlFlowSequenceOnMoreLines() {
        assertEquals(Map.of("allowed-tools", List.of("Read", "Grep"), "license", "MIT"), valuesOf("""
                allowed-tools: [Read,
                  "Grep"]
                license: MIT
                """));
    }

    @Test
    void parsesIndentedFrontMatter() {
        assertEquals(Map.of("name", "demo-skill", "description", "line one\nline two", "license", "MIT"), valuesOf("""
                  name: demo-skill
                  description: |
                    line one
                    line two
                # a comment: here
                  license: MIT
                """));
    }

    @Test
    void keepsAValueStartingWithAHash() {
        assertEquals(Map.of("description", "#1 tool for diagrams"), valuesOf("description: #1 tool for diagrams\n"));
    }

    @Test
    void unescapesQuotedValues() {
        assertEquals(Map.of(
                "name", "demo-skill",
                "description", "Use when the user's diagram needs \"draw.io\" output",
                "hint", "C:\\tools\\drawio",
                "allowed-tools", List.of("Bash(echo 'hi')", "Write \"file\"")), valuesOf("""
                name: demo-skill
                description: 'Use when the user''s diagram needs "draw.io" output'
                hint: "C:\\\\tools\\\\drawio"
                allowed-tools: ['Bash(echo ''hi'')', "Write \\"file\\""]
                """));
    }

    @Test
    void resolvesEscapeSequencesOfDoubleQuotedValues() {
        assertEquals(Map.of(
                "description", "line one\nline two\tcaf\u00e9 \\q"), valuesOf("""
                description: "line one\\nline two\\tcaf\\u00e9 \\q"
                """));
    }

    @Test
    void keepsEscapeLikeTextInSingleQuotedAndPlainValues() {
        assertEquals(Map.of(
                "single", "C:\\new\\table",
                "plain", "C:\\new\\table"), valuesOf("""
                single: 'C:\\new\\table'
                plain: C:\\new\\table
                """));
    }

}
