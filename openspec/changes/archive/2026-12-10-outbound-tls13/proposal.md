# Proposal

## Why

The outbound TLS client supports only TLS 1.2 (IGDD-3493). `ClientTlsSupport.getSSLContext()` requests `SSLContext.getInstance("TLSv1.2", "BCJSSE")`. With bctls-fips 2.1.20, this context enables only `TLSv1.2`. The code comment says "TLSv1.2 or higher", and `client.ssl.enabled-protocols` defaults to `TLSv1.2,TLSv1.3`, but the client ignores both. If a destination accepts only TLS 1.3, every outbound connection to that destination fails.

Also, the YAML settings for the outbound protocols and cipher suites have no effect. `ClientTlsConfiguration` reads `client.ssl.enabled-protocols` and `client.ssl.ciphers` into `String` fields with `@Value`. `@Value` cannot read a YAML list, and `izgw-hub` and `izgw-transform` both set these properties as YAML lists. Thus the code always uses its built-in defaults. At this time the defaults have the same values as the YAML, so the services work. But a change to the YAML list does nothing.

## What Changes

- The outbound `SSLContext` is requested as `"TLS"` from BCJSSE instead of `"TLSv1.2"`. With bctls-fips 2.1.20, the `"TLS"` context enables `TLSv1.3` and `TLSv1.2`. The result is the same with `org.bouncycastle.fips.approved_only=true`.
- `client.ssl.enabled-protocols` controls the outbound protocols. The `"TLS"` context obeys `jdk.tls.client.protocols`, which `ClientTlsSupport.afterPropertiesSet()` sets from this property. The `"TLSv1.2"` context ignored it.
- `ClientTlsConfiguration` reads `client.ssl.enabled-protocols` and `client.ssl.ciphers` in all three forms: a YAML list, a comma-separated string, and an environment variable (`CLIENT_SSL_ENABLED_PROTOCOLS`, `CLIENT_SSL_CIPHERS`). If a property is not set, the current defaults apply.
- The incorrect code comment is corrected.
- New unit tests make sure that the outbound context enables TLS 1.3 and TLS 1.2, and that a TLS 1.3 handshake works in FIPS approved-only mode.
- No change to the BC FIPS versions, the inbound (server) TLS setup, or the default values. The configured cipher suites already include the TLS 1.3 suites (`TLS_AES_256_GCM_SHA384`, `TLS_AES_128_GCM_SHA256`).

This change is not **BREAKING** for configuration. The comma-separated form and the environment variable form continue to work. But it changes the protocol negotiation for every outbound connection from the services that use this library. A destination that supports TLS 1.3 will negotiate TLS 1.3 instead of TLS 1.2.

Not in scope: post-quantum (ML-KEM) key exchange. bc-fips 2.1.3 has no ML-KEM implementation. IGDD-4023 tracks that work.

## Capabilities

### New Capabilities

- `outbound-client-tls`: The protocol versions that the outbound TLS client offers and negotiates, and how configuration controls them.

### Modified Capabilities

None. `tls-cert-hot-reload` covers the inbound listener certificate and says that it does not change outbound client behavior. This change does not change the requirements of `tls-cert-hot-reload`.

## Impact

- **Code:** `src/main/java/gov/cdc/izgateway/security/ClientTlsSupport.java` (`getSSLContext()`) and `src/main/java/gov/cdc/izgateway/security/ClientTlsConfiguration.java` (property binding). New tests in `src/test/java/gov/cdc/izgateway/security/`.
- **Consumers:** `izgw-hub` and `izgw-transform` get the change when they take the new izgw-core version. No configuration change is necessary in these services. After the change, their YAML lists for `client.ssl.enabled-protocols` and `client.ssl.ciphers` take effect. These lists have the same values as the current defaults.
- **System properties:** `ClientTlsSupport.afterPropertiesSet()` also sets `jdk.tls.server.protocols`, `jdk.tls.server.cipherSuites`, `https.protocols`, and `https.cipherSuites` from the same two properties. These system properties now get the configured values. The values do not change, because the configuration and the defaults are the same.
- **Production configuration:** We cannot see the production environment. If production sets `CLIENT_SSL_ENABLED_PROTOCOLS` or `CLIENT_SSL_CIPHERS`, those values apply before and after this change. A value that limits the client to TLS 1.2, or a cipher list with no TLS 1.3 suites, keeps outbound connections on TLS 1.2.
- **JVM default context:** `ClientTlsSupport` calls `SSLContext.setDefault()` with this context. Other clients that use the JVM default also start to offer TLS 1.3, for example `ElasticConfiguration` in `izgw-hub` and database connectors.
- **Regression testing:** Every current outbound destination and every client that uses the JVM default must still connect after the change.
- **FIPS posture:** No change to the providers, the key exchange groups, or the cipher suites. `approved_only=true` stays in effect.
- **Dependencies:** None. The change works with the current BOM versions (bc-fips 2.1.3, bctls-fips 2.1.20).
