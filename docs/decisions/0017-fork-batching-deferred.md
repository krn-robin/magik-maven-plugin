---
type: Decision
title: "0017 Batching engine forks is deferred"
description: Proposed - one engine fork per reactor is deferred until measured on a real product. The cheaper first step is opt-in fast-start JVM options (AppCDS, C1, SerialGC), which cut about 0.4 s per fork.
tags: [decision, engine, performance, fork, appcds]
timestamp: 2026-11-24T18:11:00+01:00
status: proposed
resource: ../reports/2026-11-24-fork-overhead-spike.md
---

# 0017 Batching engine forks is deferred

## Context

[0010](0010-forked-jvm-driver.md) forks one engine JVM per module. Plan phase 4 listed "one fork per reactor" as an
optimisation. The fork-overhead spike ([report](../reports/2026-11-24-fork-overhead-spike.md)) measured it:

- one engine fork costs about 1.3 s, almost all of it boot plus builder load;
- 20 small modules take 28.6 s with one fork each, against 2.0 s in one batched `build_separate_jars` fork;
- batching needs a session-scoped aggregator goal, a batch driver, output routing, per-module failure handling
  and a rule against mixing engine versions. The spike estimates two to four days including an IT.

## Decision

1. **Batching is deferred.** Do not build one fork per reactor until it is measured on a real product module. The
   spike's modules are tiny, so compile time may dominate the 1.3 s boot on real code.
2. **Cheaper first step.** Offer opt-in fast-start JVM options for the engine fork: AppCDS (`-XX:SharedArchiveFile`,
   or `-XX:+AutoCreateSharedArchive`), `-XX:TieredStopAtLevel=1` and `-XX:+UseSerialGC`. Together they cut about
   0.4 s per fork (1.28 s to 1.03 s for one module). Opt-in only, through `magik.jvmArgs`.
3. **C1 is validated first.** C1-only lowers peak compile speed. Time a large module compile before the C1 flag is
   made a recommended default.

## Consequences

- Reactor builds keep one fork per module. For 20 modules that is about 28 s of fork overhead, down to about 23 s
  with the fast-start options.
- Revisit this decision when a real product's reactor build shows fork overhead as a large share of build time.

## Status note (2026-11-24)

Point 2 is implemented as `magik.fastStart=true` (default false) on `magik:compile` and `magik:test`, not as
`magik.jvmArgs`: C1 and SerialGC, plus a per-project AppCDS archive under `target/magik/cds/`. The archive name
carries a digest of the classpath, because JDK 25 does not rewrite an archive whose classpath jars changed. On the
`hello` module the fork went from 1.30 s to 1.01 s with a warm archive (cold archive 1.36 s). Output is identical.
Point 3 is still open: C1 has not been timed on a large module, so `fastStart` stays opt-in.
