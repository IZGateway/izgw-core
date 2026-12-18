## [3.11.0] - 2026-12-18

### Changes
- IGDD-4083: Mask HL7 content in exception text written to the logs ([#128](https://github.com/IZGateway/izgw-core/pull/128))
- chore(deps): security patch updates 2026-12-15 ([#126](https://github.com/IZGateway/izgw-core/pull/126))
- IGDD-2347: Consolidate agent instructions into root CLAUDE.md ([#124](https://github.com/IZGateway/izgw-core/pull/124))
- chore(deps): security patch updates 2026-12-08 ([#122](https://github.com/IZGateway/izgw-core/pull/122))
- IGDD-3604 Log the actual client IP ([#120](https://github.com/IZGateway/izgw-core/pull/120))
- IGDD-3336: Serialize SOAP payloads before async logging ([#119](https://github.com/IZGateway/izgw-core/pull/119))
- IGDD-2764: Nightly security updates (patch + minor) with auto-merge, via shared workflows ([#117](https://github.com/IZGateway/izgw-core/pull/117))
- chore(deps): security patch updates 2026-11-18 ([#116](https://github.com/IZGateway/izgw-core/pull/116))

## [3.10.0] - 2026-11-25

### Changes
- chore: Remove janino dependency. ([#118](https://github.com/IZGateway/izgw-core/pull/118))
- Reapply IGDD-3499 changes  ([#113](https://github.com/IZGateway/izgw-core/pull/113))

## [3.9.0] - 2026-11-03

### Changes
- Revert IGDD-3499 ([#112](https://github.com/IZGateway/izgw-core/pull/112))
- IGDD-3610: Fix AIOOBE in TransactionData.isKnownTestPatient on delimiter-only name field ([#106](https://github.com/IZGateway/izgw-core/pull/106))
- IGDD-3582: Fix TLS certificate hot-reload for rotated keystores ([#104](https://github.com/IZGateway/izgw-core/pull/104))

## [3.8.0] - 2026-09-29

### Changes
- Allow release-note fallback when no PRs match (#103) (b0eef1c91)
- Update pom.xml to use bom 1.17.0 (a5fecbe1f)
- Migrate izgw-core to Spring Boot 4 / Framework 7 / Tomcat 11 (IGDD-2353) (#102) (f9586e3f2)
- fix: update response payload size calculation to use StringUtils.length (#101) (39bb81ad4)
- chore: Bump izgw-bom to latest snapshot post-release (71443b6b4)
- chore: bump version to 3.7.0-SNAPSHOT (90daa74bf)

## [3.6.0] - 2026-09-09

### Changes
- chore: Bump izgw-bom to 1.15.0 for release ([#100](https://github.com/IZGateway/izgw-core/pull/100))
- IGDD-3372 Changing an exception name to be more applicable to its purpose. ([#99](https://github.com/IZGateway/izgw-core/pull/99))
- chore(deps): bump actions/setup-java from 5 to 6 ([#96](https://github.com/IZGateway/izgw-core/pull/96))
- IGDD-3372 Code change to only consider a Bearer token if it has a valid JWT structure. ([#98](https://github.com/IZGateway/izgw-core/pull/98))

## [3.5.0] - 2026-08-26

### Changes
- fix: OWASP dependeny check ([#94](https://github.com/IZGateway/izgw-core/pull/94))
- chore: Update OpenSpec to 1.10.0 ([#93](https://github.com/IZGateway/izgw-core/pull/93))

## [3.4.0] - 2026-08-04

### Changes
- chore: Update to latest izgw-bom release 1.13.0 ([#90](https://github.com/IZGateway/izgw-core/pull/90))
- feat: Add AggregateException class and circuit breaker reset methods ([#88](https://github.com/IZGateway/izgw-core/pull/88))

## [3.2.0] - 2026-07-07

### Changes
- chore: Bump izgw-bom to 1.11.0 release ([#87](https://github.com/IZGateway/izgw-core/pull/87))
- IGDD-2075 Add OCSP revocation check for ALB-forwarded client certificates. ([#85](https://github.com/IZGateway/izgw-core/pull/85))
- Bump actions/checkout from 6 to 7 ([#83](https://github.com/IZGateway/izgw-core/pull/83))

## [3.1.0] - 2026-06-03

### Changes
- IGDD-2758: Fix TC_92a - webflux removal and swagger access control ([#81](https://github.com/IZGateway/izgw-core/pull/81))

# Release Notes

All notable changes to this project will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.0.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [3.0.0] - 2026-04-16

### Changes
- Update izgw-bom version ([#80](https://github.com/IZGateway/izgw-core/pull/80))
- IGDD-2394 - Update release automation to use GitHub App (like v2tofhir) ([#79](https://github.com/IZGateway/izgw-core/pull/79))
- Minor updates for IGDD-2464 ([#78](https://github.com/IZGateway/izgw-core/pull/78))
- chore: Update to 1.4.0-SNAPSHOT of izgw-bom to pull in dependency updates ([#77](https://github.com/IZGateway/izgw-core/pull/77))
- IGDD-2394 - Release automation ([#74](https://github.com/IZGateway/izgw-core/pull/74))
- IGDD-2416 Update BOM for Netty Upgrade ([#73](https://github.com/IZGateway/izgw-core/pull/73))
- Add no-op implementations for EndpointStatusRepository and IMessageHeaderService and make them ConditionOnMissingBean ([#69](https://github.com/IZGateway/izgw-core/pull/69))
- Add regression tests for NPE issues ([#68](https://github.com/IZGateway/izgw-core/pull/68))
- Add null checks in HubClientFault to prevent potential NPEs ([#67](https://github.com/IZGateway/izgw-core/pull/67))
- IGDD-2125 and IGDD-2087 bugs ([#65](https://github.com/IZGateway/izgw-core/pull/65))
- IGDD-2129 new backend for access control ([#64](https://github.com/IZGateway/izgw-core/pull/64))
- IGDD-1417 - JWT principal updates ([#20](https://github.com/IZGateway/izgw-core/pull/20))
- IGDD-1643 Status History is reporting exceptions ([#6](https://github.com/IZGateway/izgw-core/pull/6))
- Initial commit of base code. ([#1](https://github.com/IZGateway/izgw-core/pull/1))

