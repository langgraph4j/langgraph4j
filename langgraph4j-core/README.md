# 🦜🕸️ LangGraph4j Core

This is the core library for LangGraph4j.

When the parent pauses before a compiled subgraph, resuming starts the child with the updated parent state.
If the child itself pauses, keep its checkpoint available so the next resume can continue inside it.
`SubCompiledGraphNodeAction.subGraphThreadId(parentConfig)` identifies the child's checkpoint thread.
