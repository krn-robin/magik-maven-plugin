---
type: Decision
title: "0001 One pom per SW module"
description: Each Maven project builds exactly one Smallworld module into exactly one jar; products are multi-module reactors.
tags: [decision, project-shape]
timestamp: 2026-11-21T18:00:00+01:00
status: accepted
resource: ../architecture.md
---

# 0001 One pom per SW module

## Context

The engine organises source as product → group → module. Each module is a directory with
`module.def` and `source/load_list.txt`. A per-jar module compiles to one `<name>.jar`. Maven's
convention is one artifact per project.

## Decision

One `pom.xml` builds exactly one SW module. Its main artifact is that module's jar. A product
(or any set of modules) becomes a Maven multi-module reactor with a parent/aggregator pom.
`requires` between modules becomes Maven dependencies (see [0003](0003-module-def-source-of-truth.md)).

## Consequences

- Plain Maven: reactor ordering, `install`/`deploy` and versioning work unchanged.
- No attaching several jars with classifiers.
- A large product needs many poms. Generating them (an archetype or a `generate-poms` goal)
  may be worth doing later.

## Alternatives considered

- One pom per product, building every module with classifiers: rejected as un-Maven-like.
- Supporting both: rejected as extra code for no current need.
