---
type: Decision
title: "0011 Plugin coordinates and goal prefix"
description: Proposed — com.keronic.majestik:magik-maven-plugin with goal prefix `magik` and Java package com.keronic.majestik.maven.
tags: [decision, naming]
timestamp: 2026-11-21T18:00:00+01:00
status: proposed
resource: ../../pom.xml
---

# 0011 Plugin coordinates and goal prefix

## Proposal

- Coordinates: `com.keronic.majestik:magik-maven-plugin:0.1.0-SNAPSHOT`.
- Goal prefix: `magik` (`mvn magik:sync-dependencies`).
- Java package: `com.keronic.majestik.maven`, matching the engine's `com.keronic.majestik.runtime`.
- Engine artifacts under the same groupId ([0005](0005-engine-as-maven-artifact.md)).

Confirm or change these before the first deploy. After that, changing them breaks users.
