---
type: Decision
title: "0006 Custom magik-module packaging"
description: Projects declare <packaging>magik-module</packaging> with the plugin as an extension; the plugin supplies the lifecycle mapping and artifact handler.
tags: [decision, lifecycle, packaging]
timestamp: 2026-11-21T18:00:00+01:00
status: accepted
resource: ../../src/main/resources/META-INF/plexus/components.xml
---

# 0006 Custom magik-module packaging

## Context

The Majestik compiler writes the finished jar itself, including its OSGi/Magik manifest and
`compiledBootstrap.list`. The default `jar` lifecycle's maven-jar-plugin would be redundant or
would get in the way.

## Decision

Packaging type `magik-module`, enabled with `<extensions>true</extensions>` on the plugin. The plugin
ships a lifecycle mapping and an artifact handler (extension `jar`, language `magik`, added to the
classpath):

| Phase | Goal |
|---|---|
| validate | `magik:check-dependencies` |
| compile | `magik:compile` (forked engine run, writes the module jar under `target/`) |
| test | *(reserved, see [0007](0007-tests-deferred.md))* |
| package | `magik:package-module` (sets the jar as the project's main artifact) |
| install / deploy | standard `maven-install-plugin` / `maven-deploy-plugin` |

## Consequences

- User poms stay tiny: packaging, plugin with extensions, and the synced dependencies.
- Dependencies on other Magik modules use `<type>magik-module</type>`, which is also how
  [0004](0004-sync-goal-rewrites-pom.md) recognises them.
- The lifecycle mapping uses `META-INF/plexus/components.xml`, which works on Maven 3.9 and 4.
