# Biggoj agent architecture — Phase 1

## Goal
Build an agent that plans engineering work, uses approved tools, inspects results,
makes changes in a controlled workspace, and verifies outcomes. This is an agent
architecture, not a claim that Biggoj reproduces Anthropic model weights or capability.

## Current phase
- Provider-isolated Anthropic Messages API adapter in backend/llm_provider.py.
- Cost-aware model selection in backend/model_router.py: routine tasks use Sonnet;
  complex engineering tasks use Opus. BIGGOJ_MODEL can pin a model.
- Bounded tool loop in backend/agent_runtime.py with a 20-step hard ceiling.
- Write tools are approval-required and stop for approval rather than executing.
- No model weights are downloaded; inference uses a remote API and no Kaggle GPU.

## Required server environment
- ANTHROPIC_API_KEY: secret, set only in the backend host's secret manager.
- Optional ANTHROPIC_BASE_URL: compatible gateway URL.
- Optional BIGGOJ_MODEL: explicit model override.

Never put provider keys in browser JavaScript, APK assets, Git commits, logs,
or public repository files.

## Next phases
1. Wire the runtime into the existing FastAPI SSE endpoint and preserve cancellation.
2. Add read-only workspace tools (list/read/search) and bounded shell/test execution in an isolated workspace.
3. Add MCP client support with per-server allowlists, schema validation, timeouts, and audit logs.
4. Add explicit approvals for GitHub writes, deployments, deletes, purchases, and other side effects.
5. Add evaluation tasks for repository understanding, multi-file changes, bug fixes, tests,
   tool selection, refusal behavior, and recovery after tool errors.

## Cost and limits
Opus API use is paid. Use it selectively for difficult tasks; use a cheaper model for
routine tasks. This phase does not promise a free Opus endpoint or an always-on free server.
