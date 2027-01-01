package org.bsc.langgraph4j.agent.skill;

import java.util.*;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

public class SkillParser {

    // YAML block scalar header: literal (|) or folded (>), with optional indentation and chomping indicators
    private static final Pattern BLOCK_SCALAR_HEADER = Pattern.compile("([|>])(?:[1-9][+-]?|[+-][1-9]?)?(?:\\s+#.*)?");

    private static final Pattern FRONT_MATTER_DELIMITER = Pattern.compile("(?m)^---[\\t ]*\\r?$");

    // YAML flow sequence item: a double quoted, single quoted or plain scalar, followed by a comma or by the end
    private static final Pattern FLOW_SEQUENCE_ITEM = Pattern.compile("\\G\\s*(\"(?:[^\"\\\\]|\\\\.)*\"|'(?:[^']|'')*'|[^\\s,\\[\\]{}\"'](?:[^,\\[\\]{}]*[^\\s,\\[\\]{}])?)\\s*(?:,|$)");

    // YAML mapping entry: a plain key, followed by a colon and by a blank or by the end of the line
    private static final Pattern MAPPING_ENTRY = Pattern.compile("[^\\s\"'\\[{].*?:(?:\\s.*)?");

    public record FrontMatter( Map<String, Object> values ) {

        public Optional<String> getString(String key ) {
            final var value = values.get(key);

            if( value == null ) {
                return Optional.empty();
            }
            if( value instanceof String stringValue ) {
                return Optional.of(stringValue);
            }
            return Optional.of(Objects.toString(value));
        }

        @SuppressWarnings("unchecked")
        public Optional<List<String>> getStringList( String key ) {
            final var value = values.get(key);

            if( value == null ) {
                return Optional.empty();
            }
            if( value instanceof List<?> listValue ) {
                return Optional.of( (List<String>)listValue );
            }
            if( value instanceof String stringValue ) {
                // a plain value may list the items separated by commas, by blanks or by both:
                // "Bash, Write", "Bash,Write" and "Bash Write" all mean two entries
                return Optional.of( Arrays.stream( stringValue.split( "[,\\s]+" ) )
                        .filter( item -> !item.isEmpty() )
                        .toList() );
            }
            throw new IllegalStateException("property '%s' doesn't contain a list of strings!".formatted(key));
        }
    }

    public static SkillParser of( String markdown ) {
        return new SkillParser(markdown);
    }

    /**
     * Map containing the parsed front matter key-value pairs.
     */
    private final Map<String,Object> frontMatter;

    /**
     * The content of the markdown document (everything after the front matter).
     */
    private String content = "";

    /**
     * Constructs a new MarkdownParser and parses the provided markdown content. Parses
     * the markdown content to extract front matter and body content.
     * <p>
     * Front matter must start with a line containing only "---" at the beginning of the
     * document and end with another such line. Everything between these delimiters is
     * parsed as front matter.
     * Everything after the closing delimiter is treated as content.
     * @param markdown the markdown string to parse, may contain front matter delimited by
     * triple dashes (---). Can be null or empty.
     */
    private SkillParser(String markdown) {

        if (markdown == null || markdown.isEmpty()) {
            frontMatter = Map.of();
            return;
        }

        frontMatter = new HashMap<>();
        var delimiter = FRONT_MATTER_DELIMITER.matcher(markdown);
        if (!delimiter.lookingAt()) {
            content = markdown;
            return;
        }

        int openingDelimiterEnd = delimiter.end();
        if (!delimiter.find()) {
            content = markdown;
            return;
        }

        frontMatter.putAll(parseMapping(markdown.substring(openingDelimiterEnd, delimiter.start()).split("\\R", -1)));
        content = markdown.substring(delimiter.end()).trim();

    }

    private Map<String,Object> parseMapping(String[] lines) {
        final var mapping = new HashMap<String,Object>();

        for (int i = 0; i < lines.length; i++) {
            String line = lines[i];
            String trimmedLine = line.trim();
            int indent = leadingWhitespaceCount(line);

            if (isBlankOrComment(trimmedLine)) {
                continue;
            }

            // Split on first colon
            int colonIndex = trimmedLine.indexOf(':');
            if (colonIndex > 0) {
                String key = trimmedLine.substring(0, colonIndex).trim();
                String value = trimmedLine.substring(colonIndex + 1).trim();

                final var blockHeader = BLOCK_SCALAR_HEADER.matcher(value);
                if (blockHeader.matches()) {
                    final var blockLines = nestedLines(lines, i + 1, indent);
                    i += blockLines.size();

                    final var blockValue = normalizeBlockValue(blockLines);
                    mapping.put(key, ">".equals(blockHeader.group(1)) ? foldLines(blockValue) : blockValue);
                    continue;
                }

                // Handle YAML block sequence (array syntax):
                //   key:
                //     - item1
                //     - item2
                if (value.isEmpty()) {
                    List<String> arrayItems = new ArrayList<>();

                    while (i + 1 < lines.length) {
                        String trimmedNext = lines[i + 1].trim();
                        if (isBlankOrComment(trimmedNext)) {
                            i++;
                            continue;
                        }
                        if (!trimmedNext.equals("-") && !trimmedNext.startsWith("- ")) {
                            break;
                        }
                        i++;
                        final var itemLines = nestedLines(lines, i + 1, leadingWhitespaceCount(lines[i]));
                        i += itemLines.size();
                        arrayItems.add(removeQuotes(joinLines(trimmedNext.substring(1).trim(), itemLines)));
                    }

                    if (!arrayItems.isEmpty()) {
                        mapping.put(key, arrayItems);
                        continue;
                    }
                }

                final var valueLines = nestedLines(lines, i + 1, indent);
                i += valueLines.size();

                // Handle YAML nested mapping:
                //   key:
                //     key1: value1
                //     key2: value2
                if (value.isEmpty() && !valueLines.isEmpty() && MAPPING_ENTRY.matcher(valueLines.get(0).trim()).matches()) {
                    mapping.put(key, parseMapping(valueLines.toArray(String[]::new)));
                    continue;
                }

                value = joinLines(value, valueLines);

                // Handle YAML flow sequence (array syntax in brackets):
                //   key: [item1, "item2"]
                final var flowItems = parseFlowSequence(value);
                if (flowItems != null) {
                    mapping.put(key, flowItems);
                    continue;
                }

                // Removes surrounding quotes from a value string if present.
                value = removeQuotes(value);

                mapping.put(key, value);
            }
        }
        return mapping;
    }

    /**
     * Returns the lines from the given index on that belong to an entry with the given indentation:
     * the ones that are blank or indented more than it.
     */
    private List<String> nestedLines(String[] lines, int from, int indent) {
        int to = from;
        while (to < lines.length && (lines[to].isBlank() || leadingWhitespaceCount(lines[to]) > indent)) {
            to++;
        }
        return Arrays.asList(lines).subList(from, to);
    }

    private boolean isBlankOrComment(String trimmedLine) {
        return trimmedLine.isEmpty() || trimmedLine.startsWith("#");
    }

    /**
     * Joins a plain or quoted value with the lines it continues on, folded as in YAML.
     */
    private String joinLines(String value, List<String> continuationLines) {
        final var result = new StringBuilder(value);
        for (String line : continuationLines) {
            final var trimmedLine = line.trim();
            final boolean quoted = !result.isEmpty() && "\"'".indexOf(result.charAt(0)) >= 0;
            // a line starting with # is a comment, unless it is inside quotes
            if (quoted || !trimmedLine.startsWith("#")) {
                result.append(result.isEmpty() ? "" : "\n").append(trimmedLine);
            }
        }
        return foldLines(result.toString());
    }

    /**
     * Reads the items of a YAML flow sequence, like {@code [Read, "Grep"]}.
     * @return the items, or {@code null} if the value is not a flow sequence
     */
    private List<String> parseFlowSequence(String value) {
        if (!value.startsWith("[") || !value.endsWith("]")) {
            return null;
        }

        final var content = value.substring(1, value.length() - 1);
        final var item = FLOW_SEQUENCE_ITEM.matcher(content);
        final var items = new ArrayList<String>();
        int end = 0;

        while (item.find()) {
            items.add(removeQuotes(item.group(1)));
            end = item.end();
        }

        return content.substring(end).isBlank() ? items : null;
    }

    private String normalizeBlockValue(List<String> blockLines) {
        int indent = blockLines.stream()
            .filter(line -> !line.trim().isEmpty())
            .mapToInt(this::leadingWhitespaceCount)
            .min()
            .orElse(0);

        return blockLines.stream()
            .map(line -> stripIndent(line, indent))
            .collect(Collectors.joining("\n"))
            .stripTrailing();
    }

    /**
     * Folds the lines of a block scalar: a single line break becomes a space, blank lines
     * and the line breaks around more indented lines are kept.
     */
    private String foldLines(String value) {
        final var result = new StringBuilder();
        String previous = null;
        int blankLines = 0;

        for (String line : value.split("\n", -1)) {
            if (line.isBlank()) {
                blankLines++;
                continue;
            }
            if (previous == null) {
                result.append("\n".repeat(blankLines));
            }
            else if (leadingWhitespaceCount(previous) > 0 || leadingWhitespaceCount(line) > 0) {
                result.append("\n".repeat(blankLines + 1));
            }
            else {
                result.append(blankLines == 0 ? " " : "\n".repeat(blankLines));
            }
            result.append(line);
            previous = line;
            blankLines = 0;
        }
        return result.toString();
    }

    private int leadingWhitespaceCount(String value) {
        int count = 0;
        while (count < value.length() && Character.isWhitespace(value.charAt(count))) {
            count++;
        }
        return count;
    }

    private String stripIndent(String value, int indent) {
        int stripCount = Math.min(indent, leadingWhitespaceCount(value));
        return value.substring(stripCount);
    }

    private String removeQuotes(String value) {
        if (value.length() >= 2) {
            if (value.startsWith("\"") && value.endsWith("\"")) {
                return unescapeDoubleQuoted(value.substring(1, value.length() - 1));
            }
            if (value.startsWith("'") && value.endsWith("'")) {
                // inside single quotes the only escape is a doubled quote
                return value.substring(1, value.length() - 1).replace("''", "'");
            }
        }
        return value;
    }

    /**
     * Resolves the escape sequences of a double quoted value: {@code \"}, {@code \\}, {@code \/}, an escaped
     * blank, {@code \n}, {@code \t}, {@code \r} and a four digit unicode escape. Any other escape sequence is kept
     * as written.
     */
    private String unescapeDoubleQuoted(String value) {
        final var result = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c != '\\' || i + 1 == value.length()) {
                result.append(c);
                continue;
            }
            final char escaped = value.charAt(i + 1);
            final String replacement = switch (escaped) {
                case '"', '\\', '/', ' ' -> String.valueOf(escaped);
                case 'n' -> "\n";
                case 't' -> "\t";
                case 'r' -> "\r";
                case 'u' -> value.length() >= i + 6 && value.substring(i + 2, i + 6).matches("\\p{XDigit}{4}")
                        ? String.valueOf((char) Integer.parseInt(value.substring(i + 2, i + 6), 16))
                        : null;
                default -> null;
            };
            if (replacement == null) {
                result.append(c);
                continue;
            }
            result.append(replacement);
            i += escaped == 'u' ? 5 : 1;
        }
        return result.toString();
    }

    /**
     * Returns a copy of the parsed front matter as a map.
     * <p>
     * The returned map contains all key-value pairs extracted from the front matter
     * section. If no front matter was present or the input was null/empty, returns an
     * empty map.
     * @return a new map containing the front matter key-value pairs
     */
    public FrontMatter getFrontMatter() {
        return new FrontMatter( Map.copyOf(frontMatter));
    }

    /**
     * Returns the content portion of the markdown document.
     * <p>
     * This is everything after the closing front matter delimiter (---), with leading and
     * trailing whitespace trimmed. If no front matter was present, returns the entire
     * document. If the input was null or empty, returns an empty string.
     * @return the markdown content as a string
     */
    public String getContent() {
        return content;
    }

}
