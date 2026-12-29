# Biggoj autonomous coding workflow

Biggoj runs a visible planning pass before tool execution. It can import a public GitHub repository into an isolated workspace, inspect Git status and source files, search code, create proposed file changes, and run predefined Python checks.

## Workflow

1. The model writes a visible ordered execution plan.
2. It imports a public GitHub repository into `workspace/projects/<project>` when requested. Only GitHub HTTPS repository URLs are accepted; existing project folders are never overwritten.
3. It inspects the project, reads relevant files and searches source text.
4. It drafts code changes. Drafts are stored separately and are not applied automatically.
5. The user reviews each draft and explicitly approves it before it changes the workspace.
6. The agent can run predefined Python unit-test and compile checks and use their output to guide another proposed iteration.

## Current boundaries

- Repository import is public/read-only source checkout; authenticated private repository import and pushing commits/PRs are not implemented in this phase.
- Workspace paths are confined to `workspace/projects/<project>`; path traversal is rejected.
- File reads are limited to 300 KB; search results are capped.
- No arbitrary shell or package-install command is exposed to the model.
- File writes remain draft-only until a human approves them.
- MCP tools keep their per-server read-only allowlist and approval behavior.

## Temporary public preview tunnel

A Cloudflare Quick Tunnel can expose the local Biggoj server on port 8000. It is off by default. Install `cloudflared` on the backend host and set `BIGGOJ_ENABLE_PUBLIC_TUNNEL=true`. When the agent asks for a preview link, the user must click the approval button. The generated trycloudflare URL is public to anyone who obtains it; stop the tunnel when finished. This is a temporary development preview, not production hosting.
