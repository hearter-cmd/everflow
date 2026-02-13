# Everflow — Project Structure

## Repository Layout
```
.
├── everflow/                          # Design documents & architecture specs
│   ├── README.md                      # Project overview (Chinese)
│   ├── architecture/                  # Architecture decision records
│   ├── details/                       # Module design docs, supplements
│   ├── details-phased/                # Phase-specific design docs with protobuf/schema definitions
│   ├── examples/                      # Example configs and plugins
│   ├── integration/                   # Integration design docs
│   └── modules/                       # Module-level design docs
│
├── version1/                          # Implementation (Kotlin source)
│   ├── build.gradle.kts               # Root build file
│   ├── settings.gradle.kts            # Module includes
│   ├── gradle/libs.versions.toml      # Version catalog
│   ├── everflow-core/                 # Core abstractions, domain models, event bus, config, plugins
│   ├── everflow-llm/                  # LLM provider abstraction & client
│   ├── everflow-tools/                # Tool registry, execution, policies
│   ├── everflow-skill/                # Skill system
│   ├── everflow-memory/               # Memory persistence & retrieval
│   ├── everflow-task/                 # Task state machine & lifecycle
│   └── everflow-agent/                # Agent definition, sessions, delegation
│
└── opus-end/                          # Alternate design exploration docs
```

## Module Dependency Order (bottom-up)
```
everflow-core          ← foundation, no internal deps
everflow-llm           ← depends on core
everflow-tools         ← depends on core
everflow-skill         ← depends on core
everflow-memory        ← depends on core
everflow-task          ← depends on core
everflow-agent         ← depends on core, llm, tools, memory, task
```

## Source Layout Convention
Each module follows standard Gradle/Kotlin layout:
```
everflow-{module}/
├── build.gradle.kts
└── src/
    ├── main/kotlin/com/everflow/{module}/
    │   ├── api/           # Public interfaces
    │   ├── model/         # Data classes, value objects
    │   ├── impl/          # Default implementations
    │   ├── event/         # Module-specific events
    │   ├── exception/     # Module-specific exceptions
    │   └── ...            # Other domain-specific packages
    └── test/kotlin/com/everflow/{module}/
        └── ...            # Mirrors main source structure
```

## Package Naming
- Base package: `com.everflow`
- Module packages: `com.everflow.{module}` (e.g., `com.everflow.core`, `com.everflow.llm`, `com.everflow.tools`)
- Sub-packages by concern: `api/`, `model/`, `impl/`, `event/`, `exception/`, `util/`, `config/`

## Design Patterns in Use
- Interface-first: all modules expose interfaces in `api/`, implementations in `impl/`
- Event-driven: modules communicate via `EventBus`, not direct calls
- Plugin manifest: JSON manifests for plugin discovery (not Java SPI)
- DSL builders: Kotlin DSL for configuration (`Everflow.builder { ... }`)
- Functional interfaces: `fun interface` for handlers (e.g., `EventHandler`)

## Specs
Implementation specs live in `version1/.kiro/specs/` with `requirements.md`, `design.md`, and `tasks.md` per feature.
