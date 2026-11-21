---
type: Decision
title: "0009 Maven 3 plugin API, Java 25"
description: The plugin targets the Maven 3.9 plugin API (works on Maven 3.9 and 4) and is compiled for Java 25, the engine's runtime.
tags: [decision, toolchain]
timestamp: 2026-11-21T18:00:00+01:00
status: accepted
resource: ../../pom.xml
---

# 0009 Maven 3 plugin API, Java 25

## Decision

- `maven-plugin-api` / `maven-core` 3.9.x (provided) with `maven-plugin-annotations`. Runs on
  Maven 3.9 and Maven 4 (the development machine has 4.0.0-rc-7).
- Java release 25 for the plugin. The engine needs Java 25 anyway. The forked engine JVM uses the
  Maven toolchain for JDK 25 if one is configured, otherwise `${java.home}`.

## Alternatives considered

- Maven 4 API (`org.apache.maven.api`): cleaner, but it would rule out Maven 3.9 users and CI images.
