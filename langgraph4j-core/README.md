# 🦜🕸️ LangGraph4j Core

This is the core library for LangGraph4j.

When the parent pauses before a compiled subgraph, resuming starts the child with the updated parent state.
If the child itself pauses, keep its checkpoint available so the next resume can continue inside it.
A new run on the same thread can reuse persisted state, but an unfinished child from an earlier run does not turn a parent pause into a child resume.
