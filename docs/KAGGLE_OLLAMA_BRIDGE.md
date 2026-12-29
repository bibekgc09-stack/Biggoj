# Kaggle Ollama model bridge

Biggoj can use an Ollama-compatible OpenAI Chat Completions endpoint, including a Kaggle-hosted opus-agent model, without changing the agent tool loop.

## Backend environment

Set these only on the Biggoj backend host, never in browser JavaScript:
- BIGGOJ_PROVIDER=ollama
- OLLAMA_BASE_URL=https://your-authenticated-kaggle-tunnel/v1
- OLLAMA_API_KEY=your-shared-random-secret
- OLLAMA_MODEL=opus-agent

The endpoint must implement POST /v1/chat/completions, require bearer authentication, and return an OpenAI-compatible choices[0].message response. Tool calls are translated into Biggoj AgentRuntime's tool-call format. Keep the endpoint private and rotate the secret if exposed.

## Kaggle lifecycle

Kaggle notebooks are temporary compute sessions, not always-on production hosts. The model is reachable only while its GPU session and authenticated tunnel are running. A completed notebook run does not mean the model API remains online. Never put the tunnel URL or API secret in source control or frontend code. Use /api/health to inspect the selected provider. An unavailable Kaggle session must return a visible provider error, not a fabricated model reply.

## Model identity

opus-agent is a local Ollama model based on qwen2.5-coder:14b. It is not Anthropic Claude Opus. The Opus-like goal refers to Biggoj orchestration, tool use, planning, verification and memory architecture, not model identity.
