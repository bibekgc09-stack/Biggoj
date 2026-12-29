# Biggoj autonomous coding workflow

Biggoj runs a visible planning pass before tool execution. It can inspect a named project under `workspace/projects/<project>`, list/read text files, search source text, create proposed file changes, and run two fixed Python checks.

## Workflow

1. The model writes a visible ordered execution plan.
2. It inspects the selected project workspace.
3. It drafts code changes. Drafts are stored separately and are not applied automatically.
4. The user reviews each draft and explicitly approves it before it changes the workspace.
5. The agent can run the predefined Python unit-test and compile checks and report their output.

## Temporary public preview tunnel

A Cloudflare Quick Tunnel can expose the local Biggoj server on port 8000. It is off by default. Install `cloudflared` on the backend host and set `BIGGOJ_ENABLE_PUBLIC_TUNNEL=true`. When the agent asks for a preview link, the user must click the approval button. The generated trycloudflare URL is public to anyone who obtains it; stop the tunnel when finished. This is a temporary development preview, not production hosting.

## Safety

- Workspace paths are confined to `workspace/projects/<project>`; path traversal is rejected.
- File reads are limited to 300 KB; search results are capped.
- No arbitrary shell or package-install command is exposed to the model.
- File writes remain draft-only until a human approves them.
- Public tunnel exposure requires a separate explicit approval.
- MCP tools keep their per-server read-only allowlist and approval behavior.
