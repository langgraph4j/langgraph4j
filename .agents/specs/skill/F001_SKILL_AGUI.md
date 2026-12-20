# F001 - Create Skill to integrate AG-UI in a LangGraph4j Agent

## Description

I want to create a skill to integrate [AG-UI](https://docs.ag-ui.com/introduction) in a LangGraph4j Agent.
The java module that involve the AG-UI implementation are:

* [langgraph4j-ag-ui-sdk](./langgraph4j-ag-ui-sdk/README.md)
* [langgraph4j-ag-ui-json](./langgraph4j-ag-ui-json/README.md)
* [langgraph4j-ag-ui-springboot](./langgraph4j-ag-ui-springboot/README.md)

To integrate AG-UI in a LangGraph4j Agent you must implement the `AGUIAgent` interface or extend the `AGUIAgentBase` class.
The `AGUIAgentBase` class provides a default implementation of the `AGUIAgent` interface, and it is recommended to extend it to create your own AG-UI agent.

