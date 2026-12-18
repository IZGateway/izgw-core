# Design

## Context

See `proposal.md` (Why) for the two faults. This section gives only the facts that shape the approach.

- `ClientTlsSupport.afterPropertiesSet()` copies `ClientTlsConfiguration.getProtocols()` and `getCipherSuites()` into these system properties: `jdk.tls.client.protocols`, `jdk.tls.server.protocols`, `https.protocols`, `jdk.tls.client.cipherSuites`, `jdk.tls.server.cipherSuites`, and `https.cipherSuites`. Then it calls `getSSLContext()`.
- `getSSLContext()` builds the context, calls `SSLContext.setDefault()`, and caches the context. If the key store or the trust store changes, the next call builds a new context. A scheduled task and a trust-change listener also call it.
- In bctls-fips 2.1.20, `ProvSSLContextSpi` reads `jdk.tls.client.protocols` and `jdk.tls.client.cipherSuites` each time a context is initialized. It does not cache them. A `"TLSv1.2"` context gives an explicit protocol list, so BCJSSE ignores `jdk.tls.client.protocols`. A `"TLS"` context gives no list, so BCJSSE uses the property.
- BCJSSE removes a protocol from the enabled list if `jdk.tls.disabledAlgorithms` disables it. The JDK 21 default disables SSLv3, TLS 1.0, and TLS 1.1.
- `CryptoSupport` registers `BouncyCastleFipsProvider` at position 1 and `BouncyCastleJsseProvider` at position 2. The services set `org.bouncycastle.fips.approved_only=true` at startup.
- `ClientTlsConfiguration` is a Spring `@Configuration` bean with Lombok `@Data`. Only `ClientTlsSupport` calls `getProtocols()` and `getCipherSuites()`. No code outside this class calls its constructor.

## Goals / Non-Goals

**Goals:**

- One `SSLContext` request that enables the protocols in the configuration, with no per-socket code.
- One binding method for `client.ssl.enabled-protocols` and `client.ssl.ciphers` that reads a YAML list, a comma-separated string, and an environment variable.
- No change to the public API of `ClientTlsConfiguration` (`getProtocols()` and `getCipherSuites()` continue to return a comma-separated `String`).

**Non-Goals:**

- No change to how the system builds the key managers, the trust managers, or the OCSP checks.
- No change to the call to `SSLContext.setDefault()`, or to the moment when the system calls it.
- No new configuration properties. No named-group configuration (IGDD-4023).
- No change to the YAML in `izgw-hub` or `izgw-transform`.

## Decisions

### D1: Request `SSLContext.getInstance("TLS", "BCJSSE")`

The `"TLS"` context enables the protocols from `jdk.tls.client.protocols`. If that property is not set, it enables the FIPS default list of BCJSSE (TLS 1.3 and TLS 1.2).

Alternatives:

- `"TLSv1.3"`: In bctls-fips 2.1.20, this gives the same enabled list as `"TLS"`. But the name says "TLS 1.3 only", and the next reader can think that TLS 1.2 is off. Rejected because of that.
- Keep `"TLSv1.2"` and call `setEnabledProtocols()` on each socket or engine: The system creates sockets in many locations (`URLConnectionUtil`, `HttpsURLConnection` defaults, and other users of the JVM default context). Each location needs the call. Rejected because it is fragile.

### D2: The system property continues to control the protocols

`afterPropertiesSet()` continues to set `jdk.tls.client.protocols` before it calls `getSSLContext()` for the first time. BCJSSE reads the property each time a context is initialized, so a context that the system builds again after a reload gets the same protocols.

Alternative: Give the protocol list to the context directly. The JSSE `SSLContext` API has no method that sets the default enabled protocols of a context. A wrapper for the socket factory can do it, but the JVM default context and `HttpsURLConnection` do not use the wrapper. Rejected.

### D3: Bind the two properties with the Spring Boot `Binder`

`ClientTlsConfiguration` gets the Spring `Environment` and reads the two properties with this call:

```java
Binder.get(environment)
      .bind("client.ssl.enabled-protocols", Bindable.listOf(String.class))
      .map(list -> String.join(",", list))
      .orElse(DEFAULT_PROTOCOLS);
```

The same pattern applies to `client.ssl.ciphers` with `DEFAULT_CIPHERS`. The class removes the `@Value` annotations from the two fields. The getters keep the same names and return types.

A test with the izgw-core classpath gave these results:

| Source | Result |
|---|---|
| YAML list | `[TLSv1.2, TLSv1.3]` |
| Comma-separated string | `[TLSv1.2, TLSv1.3]` |
| `CLIENT_SSL_ENABLED_PROTOCOLS=TLSv1.3` | `[TLSv1.3]` |
| Environment variable and YAML list | The environment variable wins |
| Not set | The default |

The class trims each list item and ignores empty items. Thus `TLSv1.2, TLSv1.3` and a trailing comma give the same result.

The code continues to replace `+` with `,` in the protocol value. This behavior is in the code since the initial commit, and this change keeps it.

Alternatives:

- `@Value("${...}") List<String>`: Like the `String` field, `@Value` does not read the indexed keys of a YAML list. Rejected.
- `@ConfigurationProperties(prefix = "client.ssl")`: This form also binds all three forms. But other code binds other `client.ssl.*` properties (`key-store`, `trust-store`) through `StoreParams`. The new class needs registration (`@EnableConfigurationProperties` or scanning) in each service. Rejected because of the scope.
- Change the YAML in the two services to comma-separated strings: This change corrects the two files, but the trap stays for the next person who writes a YAML list. Rejected.

### D4: Where the binding goes

The class reads the two properties in its constructor. The constructor gets the `Environment` as a second parameter next to `StoreParams`. Spring injects it. Then the values are ready before `ClientTlsSupport.afterPropertiesSet()` reads them. The Lombok setters stay, so tests can set the values directly.

### D5: Tests

All new tests are in `src/test/java/gov/cdc/izgateway/security/` and use the `*Tests` suffix.

- **Binding tests** (`ClientTlsConfigurationTests`): Use a `MockEnvironment` or a `StandardEnvironment` with a `MapPropertySource`. Make sure that the YAML list form (indexed keys), the comma-separated form, the environment-variable form, and the not-set case give the correct `String`.
- **Context tests** (`ClientTlsSupportTests`, or a new class): Register the providers as `CryptoSupport` does. Build the context with a test key store and trust store. Make sure that the enabled protocols contain `TLSv1.3` and `TLSv1.2`. Set `jdk.tls.client.protocols` to `TLSv1.2` and build a new context. Make sure that the enabled protocols contain only `TLSv1.2`.
- **Handshake test**: Do an in-memory `SSLEngine` handshake between the outbound context and a BCJSSE server context. No network socket is necessary. Make sure that the handshake negotiates `TLSv1.3`. Do a second handshake against a server that allows only TLS 1.2. Make sure that it negotiates `TLSv1.2`. Configure the client with `TLSv1.1,TLSv1.2`. Make sure that the client engine enables only `TLSv1.2`, so that the client never offers TLS 1.1. A server that allows only TLS 1.1 cannot be built in the test JVM, because `jdk.tls.disabledAlgorithms` disables TLS 1.1 for server engines too.
- **FIPS mode**: `approved_only` is a JVM-wide setting that the BC FIPS module reads when it loads. The current Surefire configuration does not set it, and it uses one reused fork (`reuseForks=true`) for all tests. Thus add a second Surefire execution that runs only the FIPS tests in its own fork, with `-Dorg.bouncycastle.fips.approved_only=true` added to `${surefire.argLine}`. Put the FIPS tests in their own class (for example `ClientTlsFipsTests`). Exclude this class from the default execution. Do not set the property from inside a test.
- **System property clean-up**: Tests that change `jdk.tls.client.protocols` must restore the earlier value after the test.

## Risks / Trade-offs

- [Some destinations act differently with TLS 1.3. For example, a server can reject a client certificate after the handshake in TLS 1.3, but in TLS 1.2 it rejects it during the handshake. The error then shows on the first read, not on the handshake.] → Dev cannot show this risk, because the dev IIS destinations are loopbacks to the mock IIS in the Hub, and CDC DEX staging is the only destination that is not ours. The local and dev CI regression tests (tasks 6.1 to 6.3) prove the new client and the rollback. After the production release, watch the outbound handshake and connection errors. If a destination fails, use the rollback procedure in the Migration Plan.
- [Other clients that use the JVM default context start to offer TLS 1.3 (`ElasticConfiguration`, `AzureBlob`, database connectors).] → Include these clients in the regression test (spec requirement "JVM default TLS context uses the outbound protocol versions").
- [The YAML lists in the two services take effect for the first time. A typo in a list item that was hidden before now has an effect.] → The current lists have the same values as the defaults. A binding test makes sure that the hub YAML list gives the default values.
- [A production environment variable can limit the protocols or the cipher suites. We cannot see production.] → No code mitigation. Ask APHL for the values (Open Questions).
- [The system properties are JVM-wide. `jdk.tls.server.protocols` and `jdk.tls.server.cipherSuites` also get the bound values.] → The values do not change, because the bound values and the defaults are the same. Tomcat reads its inbound protocols from the SSL bundle options, not from these properties.
- [Approved-only mode in tests can make the test run slower or fail on a developer machine that has no FIPS settings.] → Use a separate Surefire execution for the FIPS tests, so that the normal tests continue to run without it.

## Migration Plan

1. Release a new izgw-core version.
2. Update `izgw-hub` and `izgw-transform` to that version. No configuration change is necessary.
3. Deploy to dev. Do the regression test against each outbound destination, Elastic, Azure Blob, and the database. Examine the logs for the negotiated protocol of each destination.
4. Deploy to production after APHL replies about `CLIENT_SSL_ENABLED_PROTOCOLS` and `CLIENT_SSL_CIPHERS`.

Rollback: If a destination fails with TLS 1.3, set `CLIENT_SSL_ENABLED_PROTOCOLS=TLSv1.2` in the environment of the service, then restart the service. With this change, that setting keeps all outbound connections on TLS 1.2. No code rollback is necessary. A code rollback to the earlier izgw-core version also gives TLS 1.2 only.

## Open Questions

- Does production (APHL) set `CLIENT_SSL_ENABLED_PROTOCOLS` or `CLIENT_SSL_CIPHERS` in the ECS task definitions for the Hub and the Transformation Service? The answer does not change the code. It tells us which protocols production will negotiate after the release.
