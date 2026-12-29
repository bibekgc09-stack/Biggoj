# Biggoj autonomous coding workflow

Biggoj now runs a visible planning pass before its tool-execution pass. It can inspect a named project under `workspace/projects/<project>`, list and read text files, search source text, create proposed file changes, and run two fixed Python checks.

## Workflow

1. The model writes a visible ordered execution plan.
2. It inspects the selected project workspace.
3. It drafts code changes. Drafts are stored separately and are not applied automatically.
4. The user reviews each draft and explicitly approves it before it changes the workspace.
5. The agent can run the predefined Python unit-test and compile checks and report their output.

## Safety

- Workspace paths are confined to `workspace/projects/<project>`; path traversal is rejected.
- File reads are limited to 300 KB; search results are capped.
- No arbitrary shell or package-install command is exposed to the model.
- File writes remain draft-only until a human approves them.
- MCP tools keep their per-server read-only allowlist and approval behavior.

## Tunnel links

A public tunnel exposes a local development server to the internet. Biggoj does not silently publish a tunnel: this requires an explicit, separately configured and approved deployment/tunnel feature. This current iteration does not create a public tunnel URL.
