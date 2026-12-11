# outbound-client-tls Specification

## Purpose
Defines which TLS protocol versions the outbound client offers and negotiates when the system connects to remote endpoints, and how configuration controls those versions.

## Requirements

### Requirement: Outbound client offers TLS 1.3 and TLS 1.2 by default
When no outbound protocol list is configured, the outbound TLS client SHALL offer TLS 1.3 and TLS 1.2. The client SHALL negotiate the highest version that the remote endpoint supports. This SHALL apply when the FIPS provider runs in approved-only mode.

#### Scenario: Remote endpoint supports TLS 1.3 and TLS 1.2
- **WHEN** the system connects to a remote endpoint that accepts TLS 1.3 and TLS 1.2
- **THEN** the handshake negotiates TLS 1.3

#### Scenario: Remote endpoint accepts only TLS 1.3
- **WHEN** the system connects to a remote endpoint that accepts only TLS 1.3
- **THEN** the handshake negotiates TLS 1.3 and the connection succeeds

#### Scenario: Remote endpoint accepts only TLS 1.2
- **WHEN** the system connects to a remote endpoint that accepts only TLS 1.2
- **THEN** the handshake negotiates TLS 1.2 and the connection succeeds

#### Scenario: FIPS approved-only mode is on
- **GIVEN** the FIPS provider runs in approved-only mode
- **WHEN** the system connects to a remote endpoint that accepts TLS 1.3
- **THEN** the handshake negotiates TLS 1.3 with an approved cipher suite and an approved key exchange group

### Requirement: Configured protocol list controls the outbound protocols
The outbound TLS client SHALL offer only the protocol versions in the configured outbound protocol list (`client.ssl.enabled-protocols`).

#### Scenario: Configuration limits the client to TLS 1.2
- **GIVEN** the outbound protocol list contains only TLS 1.2
- **WHEN** the system connects to a remote endpoint that accepts TLS 1.3 and TLS 1.2
- **THEN** the handshake negotiates TLS 1.2

#### Scenario: Configuration limits the client to TLS 1.3
- **GIVEN** the outbound protocol list contains only TLS 1.3
- **WHEN** the system connects to a remote endpoint that accepts only TLS 1.2
- **THEN** the handshake fails and the system does not fall back to TLS 1.2

### Requirement: Outbound protocol and cipher settings accept all standard configuration forms
The system SHALL read the outbound protocol list (`client.ssl.enabled-protocols`) and the outbound cipher suite list (`client.ssl.ciphers`) from a YAML list, from a comma-separated string, or from an environment variable. When a setting is not configured, the system SHALL use its default value.

#### Scenario: Setting is a YAML list
- **GIVEN** `client.ssl.enabled-protocols` is a YAML list that contains only `TLSv1.2`
- **WHEN** the system starts
- **THEN** the outbound client offers only TLS 1.2

#### Scenario: Setting is a comma-separated string
- **GIVEN** `client.ssl.enabled-protocols` is the string `TLSv1.2,TLSv1.3`
- **WHEN** the system starts
- **THEN** the outbound client offers TLS 1.3 and TLS 1.2

#### Scenario: Environment variable overrides the YAML list
- **GIVEN** the YAML list for `client.ssl.enabled-protocols` contains `TLSv1.2` and `TLSv1.3`
- **AND** the environment variable `CLIENT_SSL_ENABLED_PROTOCOLS` is `TLSv1.3`
- **WHEN** the system starts
- **THEN** the outbound client offers only TLS 1.3

#### Scenario: Cipher suite list is a YAML list
- **GIVEN** `client.ssl.ciphers` is a YAML list of cipher suites
- **WHEN** the system starts
- **THEN** the outbound client offers only the cipher suites in that list

#### Scenario: Settings are not configured
- **GIVEN** neither `client.ssl.enabled-protocols` nor `client.ssl.ciphers` is configured
- **WHEN** the system starts
- **THEN** the outbound client offers TLS 1.3 and TLS 1.2 with the default cipher suites

### Requirement: Outbound client never negotiates a protocol older than TLS 1.2
The outbound TLS client SHALL NOT negotiate SSLv3, TLS 1.0, or TLS 1.1.

#### Scenario: Remote endpoint accepts only TLS 1.1
- **WHEN** the system connects to a remote endpoint that accepts only TLS 1.1 or older
- **THEN** the handshake fails

### Requirement: Protocol versions stay the same after a key or trust material reload
After the outbound key store or trust store is reloaded, the outbound TLS client SHALL offer the same protocol versions that it offered before the reload.

#### Scenario: Trust store changes at run time
- **GIVEN** the outbound client offers TLS 1.3 and TLS 1.2
- **WHEN** the outbound trust store file changes and the system reloads it
- **THEN** new outbound connections still offer TLS 1.3 and TLS 1.2

### Requirement: JVM default TLS context uses the outbound protocol versions
The system SHALL make the outbound TLS client context the JVM default TLS context. Other clients in the process that use the JVM default SHALL offer the same protocol versions as the outbound client.

#### Scenario: A component uses the JVM default TLS context
- **WHEN** a component in the process opens a TLS connection with the JVM default TLS context
- **THEN** the connection offers the same protocol versions as the outbound client
