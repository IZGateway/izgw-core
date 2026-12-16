# CLAUDE.md

This is the single instruction file for AI coding agents (Claude Code and GitHub Copilot) in this repository. `.github/copilot-instructions.md` is an exact copy, kept for Copilot clients that do not read `CLAUDE.md`. Edit only the root `CLAUDE.md` (never the copy), then run `cp CLAUDE.md .github/copilot-instructions.md`. A CI check fails the pull request if the two differ.

`izgw-core` (`gov.cdc.izgw:izgw-core`) is a Java 21 / Spring Boot 4 library jar. It holds the code that the IZ Gateway Hub (`izgw-hub`) and the Transformation Service (`izgw-transform`) share: the SOAP message model and sender, the Tomcat logging and access-control valves, certificate and JWT principals, OCSP revocation checks, BC-FIPS key and trust stores, DynamoDB base types, and structured logging. It is not a runnable application. It is published to GitHub Packages, and its parent POM is `izgw-bom`.

## Rules

- **Public repo.** Never put secrets, credentials, API keys, AWS account or resource IDs, internal hostnames or URLs, people's names, or PHI in code, test data, commits, PRs, or docs (including `openspec/`).
- **Definition of done:** run `mvn test` and report the result before you say a task is finished.
- **Compatibility:** `izgw-hub` and `izgw-transform` implement the public `I*` interfaces in `model`, `repository` and `service`, and they extend the base classes (`SoapControllerBase`, `LogControllerBase`, `DynamoDbRepository`, `Abstract*`). If you change one of these, or any shared type, the consumers break at compile time. Say so in the PR.
- **Dependencies:** ask before you add or change a dependency. Most versions come from the `izgw-bom` parent. That BOM manages dependency versions, not the version of core itself. If core must own a version, declare it as a `<properties>` entry so the Security Updates workflow can bump it (see the comment in `pom.xml`).
  - `automation-exclusions.txt` lists the artifacts the bot never bumps. No workflow reads `.github/dependency-update-exclusions.txt`.
- **`dependency-suppression.xml`:** don't add an entry without a stated justification (CVE, why it doesn't apply, ticket).
- **Versions:** `develop` carries `X.Y.Z-SNAPSHOT`, and a release is plain `X.Y.Z` (`RELEASING.md`). The comment above `<version>` in `pom.xml` describes branch-labelled versions. It is out of date, so ignore it.
- **Logging:** use `@Slf4j` with `Markers2.append(...)` (`logging.markers`) for structured JSON logs. Never use `System.out`.
- **OpenSpec:** This repo requires the OpenSpec CLI **2.0.0 or later**. The `openspec-*` skills drive the workflow. OpenSpec installs them globally on each machine (for Claude Code, in `~/.claude/skills/`), and this repo does not contain them. Use them only when asked. Before any OpenSpec work, run `openspec --version`. If the command is missing, the version is below 2.0.0, or the `openspec-*` skills are not available, stop and tell the user to upgrade (`npm install -g @fission-ai/openspec@latest`, then `openspec update` in this repo). Before you change TLS certificate reloading, read `openspec/specs/tls-cert-hot-reload/spec.md`.
- **Git:** work on a feature branch off `develop` that is named after the Jira ticket (e.g. `IGDD-3604_log_client_ip_from_xff`). Commit only when asked. Follow the history for messages: `IGDD-NNNN: summary`, or a conventional commit such as `fix(logging): summary (IGDD-NNNN)`. Never push to `develop` or `main`. Never tag or start a release.

## Commands

```bash
mvn clean install                                     # full build + tests + OWASP dependency-check (bound to verify; slow)
mvn install -DskipDependencyCheck=true                # install to ~/.m2 for a local izgw-hub / izgw-transform build
mvn test                                              # all tests
mvn test -Dtest=CertificateValidatorTests             # single test class
mvn test -Dtest='XmlUtilsConcurrencyTests#parseDocumentIsThreadSafeUnderConcurrentLoad'   # single test method
mvn -B site -DskipTests -DskipDependencyCheck=true    # reports into target/site; run after a test run, as a separate mvn invocation, without clean
mvn dependency-check:check                            # OWASP check alone (fails on CVSS >= 7)
```

- The parent `izgw-bom` and core's own SNAPSHOTs come from GitHub Packages. `~/.m2/settings.xml` needs credentials for the server ids `github-bom` and `github-core`. If Maven can't resolve the parent, the build can't start. Stop and tell the user.
- `maven-deploy-plugin` publishes through `altDeploymentRepository` `github-core`.
- Surefire only includes `**/*Tests.java`. A class named `FooTest` **silently does not run**. Two such classes exist today: `security/principal/AbstractJwtPrincipalProviderTest` (11 `@Test` methods) and `test/gov/cdc/izgateway/regression/RegressionTest` (1). They run only when you name them with `-Dtest=...`. Name new test classes `*Tests`.
- Most tests are in the same package as the class they test. `src/test/java/test/gov/cdc/izgateway/` holds `RegressionTest` and the `TestHL7Utils` helper.

## Architecture (`gov.cdc.izgateway.*`)

| Package | What it holds |
|---|---|
| `soap`, `soap.message`, `soap.net`, `soap.fault` | `SoapControllerBase`, the SOAP request/response types, `MessageSender` and `SoapMessageConverter` (outbound marshalling), and the fault hierarchy. The WSDL and XSD files are in `src/main/resources/soap/` |
| `logging` | `LoggingValve` (`HIGHEST_PRECEDENCE`; `LoggingValveBase` puts the eventId in the MDC), `RequestContext`, `ClientIpResolver`, `MemoryAppender`. `logging.event` holds `TransactionData` and the other log events, `logging.info` the source/destination info, `logging.markers` `Markers2` |
| `security` | `AccessControlValve` (certificate and source IP checks), `AccessControlRegistry`, `CertificateValidator`, key store loading, server SSL bundle reload, and client TLS. Subpackages: `principal` (certificate, JWT shared secret, JWT JWKS, scope/group to role mappers), `ocsp` (`RevocationChecker`), `crypto`, `filter` (`IpAddressFilter`, `SecretHeaderFilter`), `oauth`, `service` (`PrincipalService`) |
| `principal.provider` | The `CertificatePrincipalProvider` and `JwtPrincipalProvider` interfaces |
| `model`, `repository`, `service` | Interfaces for consumers to implement, plus `DynamoDbRepository`, the DynamoDB base types, and `service.impl.EndpointStatusService` |
| `configuration` | Spring configuration: `AppProperties`, `ServerConfiguration`, `ClientConfiguration`, `DynamoDbConfig`, `SwaggerUiVersionConfig`, `NoopServicesAutoConfiguration` |
| `common`, `utils` | Exceptions, `HealthService`, HL7 and XML utilities. `LogControllerBase` is in the root package |

**How consumers get core's beans.** Core has no Spring Boot auto-configuration registration. Consumers pick up its `@Component`/`@Configuration` classes through component scanning:
- `izgw-hub` scans all of `gov.cdc.izgateway`.
- `izgw-transform` scans only `soap.net`, `configuration`, `security` and `service.impl`. A bean that you add in any other core package does not reach it.

**Fallback beans.** Despite its name, `NoopServicesAutoConfiguration` is a plain `@Configuration` class. It registers no-op `IMessageHeaderService`, `IAccessControlService` and `EndpointStatusRepository` beans with `@ConditionalOnMissingBean`. A consumer replaces one by defining its own bean. Because the class is not a real auto-configuration, the condition sees only the beans that were registered before it.

**Eager beans.** The consumers run with `spring.main.lazy-initialization: true`. `RevocationChecker`, `AccessController` and `TrustController` are `@Lazy(false)`, so they are still created at startup. `RevocationChecker` needs an `ICertificateStatusService` bean. `izgw-transform` has none, so it excludes that class from its scan.

## CI and release

- **`maven.yml`** runs on push and PR to `develop`, Mon–Fri at 06:00 UTC, and on manual dispatch. It runs `mvn -B -U clean deploy`, so **every build, including a PR build, publishes the SNAPSHOT to GitHub Packages**, where the consumers resolve it. It then publishes the site to `gh-pages` under `develop/` and runs the Dependency-Check GitHub Action (fails at CVSS 7 or higher, suppressions from `dependency-suppression.xml`). The `main`-branch steps and the `release` job are legacy. Nothing triggers them automatically (there's no push or PR trigger on `main`), but a manual dispatch on `main` still runs the `release` job. Don't dispatch `maven.yml` on `main`; releases go through the Release workflows below.
- **`security-updates.yml`** runs Mon–Fri at 08:00 UTC, after the `izgw-bom` nightly. It calls the shared `IZGateway/izg-dependency-scripts` workflow, which applies patch and minor bumps to the properties core owns. `automation-exclusions.txt`, `versions-rules.xml` and the versions plugin configuration inherited from `izgw-bom` limit what it bumps. The `auto-merge-security-update` job in `maven.yml` merges the nightly bot PR after the build passes. A failed scheduled run is reported to Jira through the shared `report-ci-failure` action. Core has no dev deployment, so integration testing happens in the consuming services.
- **Releases** run only through the **Release - Standard** (`release.yml`, from `develop`) and **Release - Hotfix** (`hotfix.yml`, from `hotfix/*`) workflows. Both call `_release_common.yml`, which does the following:
  1. fails if the parent or any dependency is a SNAPSHOT
  2. creates `release/X.Y.Z` (standard only) and updates `RELEASE_NOTES.md`
  3. sets the version, then builds, tests and deploys to GitHub Packages
  4. merges to `main`, tags `vX.Y.Z` and creates the GitHub Release
  5. merges back to `develop`, which a standard release also bumps to the next `-SNAPSHOT`

  The runbook is `RELEASING.md`.
- **Release order:** `izgw-bom` → `izgw-core` → `izgw-hub` / `izgw-transform`. The `izgw-hub` release fails on a SNAPSHOT `izgw-bom` or `izgw-core`. The `izgw-transform` release fails only on a SNAPSHOT parent.
