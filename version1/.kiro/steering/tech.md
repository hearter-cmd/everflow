# Everflow — Tech Stack & Build

## Language & Runtime
- Kotlin 2.1.10, targeting JVM 21
- Coroutine-first: all I/O is `suspend`, structured concurrency throughout
- Kotlin Serialization for JSON/YAML (not Jackson)

## Build System
- Gradle 8.14 with Kotlin DSL (`build.gradle.kts`)
- Version catalog at `gradle/libs.versions.toml`
- Multi-module project rooted at `version1/`
- Configuration cache and parallel builds enabled

## Key Dependencies
| Library | Purpose |
|---------|---------|
| kotlinx-coroutines 1.10 | Async runtime |
| kotlinx-serialization 1.8 | JSON/YAML serialization |
| kaml 0.72 | YAML parsing via kotlinx-serialization |
| Ktor Client 3.1 (CIO) | HTTP client for LLM providers |
| SLF4J 2.0 + Logback | Logging (SLF4J API in core, Logback only in test runtime) |
| json-schema-validator 1.5 | Config schema validation |

## Testing
| Library | Purpose |
|---------|---------|
| Kotest 5.9 | Test framework (FunSpec style), assertions, property-based testing, data-driven tests |
| MockK 1.14 | Mocking |
| kotlinx-coroutines-test | Coroutine test utilities |

Tests use JUnit Platform runner via `kotest-runner-junit5`.

## Common Commands
All commands run from `version1/`:

```bash
# Build all modules
./gradlew build

# Run all tests
./gradlew test

# Run tests for a specific module
./gradlew :everflow-core:test

# Clean build
./gradlew clean build

# Check compilation only (no tests)
./gradlew classes

# Run a single test class
./gradlew :everflow-core:test --tests "com.everflow.core.event.EventBusTest"
```

## Compiler Options
- JSR-305 strict nullability (`-Xjsr305=strict`)
- Opted in: `kotlinx.coroutines.ExperimentalCoroutinesApi`, `kotlinx.serialization.ExperimentalSerializationApi`
