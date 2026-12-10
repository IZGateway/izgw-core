# Tasks

## 1. Bind the outbound protocol and cipher properties (design D3, D4)

- [x] 1.1 In `ClientTlsConfiguration`, remove the `@Value` annotations from `protocols` and `cipherSuites`. Add the Spring `Environment` as a second constructor parameter. In the constructor, read `client.ssl.enabled-protocols` and `client.ssl.ciphers` with `Binder.get(environment).bind(..., Bindable.listOf(String.class))`. Trim each item, ignore empty items, join with `,`, and use `DEFAULT_PROTOCOLS` or `DEFAULT_CIPHERS` when the property is not set. Keep the getter and setter names and types. Verify that `mvn compile` passes.
- [x] 1.2 Add `ClientTlsConfigurationTests` in `src/test/java/gov/cdc/izgateway/security/`. Use a `MockEnvironment` (or a `StandardEnvironment` with a `MapPropertySource`) and a mocked `StoreParams`. Cover these cases: YAML list form (indexed keys `[0]`, `[1]`), comma-separated string, comma-separated string with spaces and a trailing comma, environment-variable form (`CLIENT_SSL_ENABLED_PROTOCOLS` through a `SystemEnvironmentPropertySource`), the environment variable over a YAML list, and not set. Make one case for `client.ssl.ciphers` as a YAML list. Make one case with the exact YAML list from `izgw-hub` `application.yml`, and make sure that it gives the same values as the defaults. Verify with `mvn test -Dtest=ClientTlsConfigurationTests`.

## 2. Enable TLS 1.3 on the outbound context (design D1, D2)

- [x] 2.1 In `ClientTlsSupport.getSSLContext()`, change `SSLContext.getInstance("TLSv1.2", BCJSSE)` to `SSLContext.getInstance("TLS", BCJSSE)`. Replace the comment `// Force to TSLv1.2 or higher` with a comment that says that the enabled protocols come from `jdk.tls.client.protocols`, which `afterPropertiesSet()` sets from `client.ssl.enabled-protocols`. Verify that `mvn compile` passes and that the existing `ClientTlsSupportTests` pass.
- [x] 2.2 Add a test helper in `src/test/java/gov/cdc/izgateway/security/` that makes an in-memory key store with a self-signed EC (`secp256r1`) certificate with `bcpkix-fips`, and a trust store that contains that certificate. Do not write key material to `src/test/resources`. Verify that the helper is used by the tests in 2.3.
- [x] 2.3 Add context tests (a new `ClientTlsContextTests` class, or new methods in `ClientTlsSupportTests`). Register the providers as `CryptoSupport` does. Build a `ClientTlsSupport` with mocked `KeyStoreLoader` objects that return the helper stores. Make sure that: (a) with the default protocols, `createSSLEngine().getEnabledProtocols()` contains `TLSv1.3` and `TLSv1.2` and nothing older; (b) with `jdk.tls.client.protocols=TLSv1.2`, a new context enables only `TLSv1.2`; (c) after a simulated trust store reload (`isOutOfDate()` returns `true` one time), the new context enables the same protocols; (d) `SSLContext.getDefault()` returns the outbound context. Restore `jdk.tls.client.protocols` and the JVM default context after each test. Verify with `mvn test -Dtest=ClientTlsContextTests`.
- [x] 2.4 Add in-memory `SSLEngine` handshake tests between the outbound context and a BCJSSE server context (no network socket). Make sure that: (a) a server that allows TLS 1.3 and TLS 1.2 negotiates `TLSv1.3`; (b) a server that allows only TLS 1.2 negotiates `TLSv1.2`; (c) a client configured with `TLSv1.1,TLSv1.2` enables only `TLSv1.2` (a TLS 1.1-only BCJSSE server cannot be built in this JVM, because `jdk.tls.disabledAlgorithms` disables TLS 1.1); (d) with the client limited to `TLSv1.3`, a server that allows only TLS 1.2 fails the handshake. Verify with `mvn test` for the new class.

## 3. Run the TLS tests in FIPS approved-only mode (design D5)

- [x] 3.1 Add `ClientTlsFipsTests`. It does again the handshake test 2.4 (a) and the enabled-protocol check 2.3 (a), and it makes sure that `CryptoServicesRegistrar.isInApprovedOnlyMode()` is `true`. Verify that the class compiles.
- [x] 3.2 In `pom.xml`, exclude `ClientTlsFipsTests` from the default Surefire execution. Add a second Surefire execution that runs only `ClientTlsFipsTests` in its own fork, with `${surefire.argLine} -Dorg.bouncycastle.fips.approved_only=true`. Verify that `mvn test` runs the two executions, and that the Surefire report shows `ClientTlsFipsTests` only in the FIPS execution.

## 4. Build izgw-core

- [x] 4.1 Run `mvn clean install -DskipDependencyCheck=true` in `izgw-core`. The OWASP scan runs in the GitHub Actions build. Verify that all tests pass and that the snapshot jar is in the local Maven repository.

## 5. Consumer services (izgw-hub, izgw-transform)

- [x] 5.1 In `izgw-hub`, build and test against the new izgw-core snapshot (`mvn clean verify -DskipDependencyCheck=true`). Verify that the build passes with no configuration change.
- [x] 5.2 In `izgw-transform`, build and test against the new izgw-core snapshot (`mvn clean verify -DskipDependencyCheck=true`). Verify that the build passes with no configuration change, and that `TlsCertHotReloadTests` passes.
- [x] 5.3 In `izgw-transform/docs/CONFIGURATION_REFERENCE.md`, add rows for `CLIENT_SSL_ENABLED_PROTOCOLS` (`client.ssl.enabled-protocols`, default `TLSv1.2,TLSv1.3`) and `CLIENT_SSL_CIPHERS` (`client.ssl.ciphers`, default the 10 suites). State that the YAML list form and the comma-separated form both work. Verify that the table renders in a Markdown preview.

## 6. Regression test (local Hub, then dev CI)

- [x] 6.1 Run the Hub locally with the new izgw-core snapshot and `-Dlogging.level.org.bouncycastle.jsse.provider.ProvTlsClient=DEBUG`. Run the Newman `Working` folder with `testing/scripts/localhost_for_2.0.postman_environment.json`. Verify that all requests pass. Record the negotiated protocol from the `notified of selected protocol version` log lines, and from `transactionData.destination.cipherSuite` (`TLS_AES_*` is TLS 1.3, `TLS_ECDHE_*` is TLS 1.2). Do not assume TLS 1.3. Note: locally, the `dev` IIS destination is a loopback to the mock IIS in the local Hub, so the server is our own Tomcat. The local client trust store cannot validate CDC DEX staging, so task 6.3 tests that destination in dev. Thus this test does not prove compatibility with jurisdiction IIS servers.
- [x] 6.2 After task 6.3 passes, set `CLIENT_SSL_ENABLED_PROTOCOLS=TLSv1.2` on the dev Hub ECS task definition and redeploy the service. Send a test message to the `dev` destination. Verify that `transactionData.destination.cipherSuite` is a `TLS_ECDHE_*` suite, that is TLS 1.2 (this is the rollback procedure in the design). Then remove the variable, redeploy, and verify that the suite is `TLS_AES_*` again.
- [x] 6.3 After izgw-core is pushed and the snapshot is published, start a Hub CI run. Verify that the deployment check (logging client connected) and the Newman `Smoke Test` and `Working` folders pass in dev. These cover the outbound destinations, Elastic, DynamoDB, and ADS (the DEX mock and CDC DEX staging). From the dev logs, record the negotiated protocol for CDC DEX staging. Send one test message through the Transformation Service in dev, because the Hub CI does not test it.

## Workflow follow-up

- Ask APHL whether the production ECS task definitions for the Hub and the Transformation Service set `CLIENT_SSL_ENABLED_PROTOCOLS` or `CLIENT_SSL_CIPHERS`, and record the answer on IGDD-3493 before the production release.
- Release izgw-core, then update `izgw-hub` and `izgw-transform` to the released version.
- Archive this change with `/opsx:archive` after review.
