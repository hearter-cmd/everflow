# Everflow — Product Overview

Everflow is a pure-Kotlin AI Agent collaboration engine designed for 7×24 autonomous digital worker teams. It provides a framework-agnostic core that orchestrates multiple AI agents, tools, memory, and tasks without depending on any web framework (Spring, Micronaut, Quarkus). Framework integration is handled via adapter modules.

The project is bilingual — design documents and code comments are primarily in Chinese (中文), while code identifiers and API names are in English.

## Key Capabilities
- Multi-agent collaboration with delegation and session management
- LLM provider abstraction (Anthropic, OpenAI, etc.)
- Tool system with registration, execution, and policy-based access control
- Persistent memory with vector search support
- Task lifecycle management with state machines
- Event-driven architecture via an internal event bus
- Plugin system with manifest-based discovery
- Kotlin DSL for configuration

## Current Status
The project is in active development, following a phased implementation plan:
- Phase 0: Core infrastructure (event bus, config, plugin system, hooks, messaging, node registry, resilience)
- Phase 1: LLM client, tools, memory, skills
- Phase 2: Agent system, task management
- Phase 3: Workflow orchestration, scheduling, channels

Implementation code lives in `version1/`. Design documents and architecture specs live in `everflow/`.
