---
type: Decision
title: "0010 Forked JVM with a generated driver"
description: Proposed — the plugin runs the engine in a forked JVM on a generated .magik driver script, mirroring compat's build.sh, instead of loading majestik.jar into Maven's JVM.
tags: [decision, engine, execution]
timestamp: 2026-11-21T18:00:00+01:00
status: proposed
resource: ../architecture.md
---

# 0010 Forked JVM with a generated driver

## Context

Every engine build today runs `java -jar majestik.jar <driver.magik>`. The driver preloads the
java_interop and compiler sources, loads `generic_builder.magik` and calls `build_one`. The Magik VM
keeps process-global state (packages, exemplars, the shared parse context), and it needs Java 25.

## Proposal

Generate the driver in `target/magik/driver.magik` and run it in a forked JVM
(`ProcessBuilder`). The classpath is `majestik.jar` plus the dependency jars (per
[0008](0008-prebuilt-dependency-compilation.md)). Stream the output into the Maven log. Treat
success as exit code 0 **and** the sentinel line `MAJESTIK_BUILD_COMPLETE <module>`, as compat's
`build.sh` does, because the driver can exit 0 without finishing.

## Why not in-process

The VM's global state would leak between modules in a reactor build and between builds in a
Maven daemon (mvnd). It also needs an isolated classloader and the same JDK as Maven itself.

## Cost

One JVM start plus the engine boot per module. A later optimisation could build a whole reactor
in one fork, like `build_separate_jars()`.
