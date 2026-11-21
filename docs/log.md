# docs/ Update Log

## 2026-11-21

### magik:assemble, reactor ITs, install-plugin pin

- [plan.md](plan.md): `magik:assemble`, the `reactor-deps` and `dependency-drift` ITs done; Maven 4 install-plugin issue and the 3.1.3 pin in `components.xml` recorded.
- [decisions/0012-classpath-module-loading.md](decisions/0012-classpath-module-loading.md), [plan.md](plan.md): engine task number 14380 filled in.

### Dependency loading spike, decision 0012

- [reports/](reports/index.md): new directory index; lists the [dependency-loading spike](reports/2026-11-21-dependency-loading-spike.md).
- [decisions/0012-classpath-module-loading.md](decisions/0012-classpath-module-loading.md): new, accepted. Compile uses `majestik.jar` alone; per-jar modules load from the classpath via engine task 14380 (`~/src/majestik/tasks/tasks/task14380-load-module-finds-classpath-module-jars.md`, draft); `magik:assemble` is a stopgap.
- [decisions/0008-prebuilt-dependency-compilation.md](decisions/0008-prebuilt-dependency-compilation.md): status `superseded` by 0012; superseded note added. No other change.
- [architecture.md](architecture.md): components table updated to the code; compile classpath and dependency section per 0012; engine-provided modules come from `module_manifest.txt` (15 modules).
- [plan.md](plan.md): phase 0 done, phase 1 done, phase 2 done (hello IT), phase 3 mostly done; known issues and follow-ups added.

### Engine version scheme, decision 0013

- [decisions/0013-engine-version-scheme.md](decisions/0013-engine-version-scheme.md): new, proposed. Version `YYYY.MM.DD.N` from the PROVENANCE `engine_tag` (first installed: `2026.11.18.3`); installed by `scripts/install-engine-release.sh`; builder zip classifier `builder`; checksums against `ENGINE.sha256`.
- [decisions/index.md](decisions/index.md): lists 0012 and 0013; 0008 marked superseded; 0010 and 0011 noted as implemented, awaiting confirmation.

### Implementation status and AGENTS.md

- [AGENTS.md](../AGENTS.md): build table gains `scripts/install-engine-release.sh <release-dir>` and the `-Dbuild.dir=target-x` tip for parallel builds.
- [index.md](index.md): links the reports directory.

### Project setup

- [index.md](index.md): new OKF bundle root.
- [architecture.md](architecture.md): first version of the architecture.
- [plan.md](plan.md): phases 0–4, starting with the dependency-loading spike.
- [decisions/](decisions/index.md): decisions 0001–0011 from the setup interview (0008 open, 0010–0011 proposed).
