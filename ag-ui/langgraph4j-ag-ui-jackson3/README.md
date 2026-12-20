# LangGraph4j AG-UI Jackson 3 support

This module provides a Jackson 3 implementation of the AG-UI serialization protocol, used to
serialize/deserialize AG-UI core model classes (events, messages, interrupt/resume outcomes, ...)
to/from JSON.

## Maven dependency

```xml
<dependency>
    <groupId>org.bsc.langgraph4j</groupId>
    <artifactId>langgraph4j-ag-ui-jackson3</artifactId>
    <version>${langgraph4j.version}</version>
</dependency>
<dependency>
    <groupId>tools.jackson.core</groupId>
    <artifactId>jackson-databind</artifactId>
    <version>3.1.8</version>
</dependency>
```

## Classes overview

### AGUIJacksonSerializer
Implementation of the AG-UI `Serializer` interface, backed by a Jackson 3 `tools.jackson.databind.ObjectMapper` configured to ignore unknown properties on read and to omit null
properties on write. It registers the mixins listed below (only if not already present) so that
AG-UI core classes, which are not directly Jackson-annotated, can be correctly (de)serialized.

### Jackson Mixins

- `EventMixin`
- `MessageMixin`
- `OutcomeMixin`
- `ResumeMixin`
- `StateMixin`
- `EnumWithValueMixin`
