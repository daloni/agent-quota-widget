# Contributing

Use Java 21 and Android SDK Platform 36. Run `./gradlew build :collector:shadowJar` before submitting a change. Use Conventional Commits and include synthetic fixtures for provider behavior.

## Provider checklist

1. Document the endpoint, quota windows, and authentication behavior in [Providers](docs/PROVIDERS.md).
2. Add a Kotlin/JVM provider module that implements `QuotaProvider`.
3. Map upstream responses to stable window IDs and normalized percentages and timestamps.
4. Add anonymized response fixtures and test success, missing or expired credentials, rate limiting, malformed JSON, and refresh ownership.
5. Register the provider in `BuiltInProviders.all`. Add a collector credential locator only if the agent has its own local credential store.

The full [architecture checklist](docs/ARCHITECTURE.md#51-how-to-add-a-new-agent-checklist) describes the module and fixture layout.
