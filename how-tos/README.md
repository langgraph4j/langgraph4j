## JAVA NOTEBOOKS

For local checkpoint persistence, see the [file system saver example](../langgraph4j-filesystem-saver/README.md).

Idea is to write how-tos using Java Based Notebooks. 
We have evaluate:

* [cyrilou242/jnotebook](https://github.com/cyrilou242/jnotebook)
  > interprets Java JShell files and render them as notebook.
* [JBang](https://github.com/JBangDev/JBang)
  > Lets create, edit and run self-contained source-only Java programs with unprecedented ease.
* [rapaio-jupyter-kernel](https://github.com/padreati/rapaio-jupyter-kernel)
  > Jupyter kernel for Java language based on JShell. It implements Jupyter message specification version 5.4, and it requires Java 22.

The current choice is to use [rapaio-jupyter-kernel](https://github.com/padreati/rapaio-jupyter-kernel) 

## MCP notebooks

* [agentexecutor-mcp.ipynb](agentexecutor-mcp.ipynb)
  > local MCP server started over stdio ( `mcp/postgres` ).
* [parallel-search-mcp.ipynb](parallel-search-mcp.ipynb)
  > remote MCP server over streamable HTTP ( [Parallel Search](https://docs.parallel.ai/integrations/mcp/search-mcp) ), keyless web search and page fetching.

## CI/CD orchestration

* [cicd-orchestrator.ipynb](cicd-orchestrator.ipynb)
  > Credential-free build/test simulation with bounded retries, an event trail, and checkpointed deployment approval. Includes deterministic tests; performs no real deployments.
