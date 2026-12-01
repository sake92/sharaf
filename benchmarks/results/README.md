# Benchmark results

Each file is benchmark output (`-rf json`) after `scala-cli scripts/bench.scala -- strip`, which removes local paths
and keeps scores, errors and the runtime version. Compare two files with:

```sh
scala-cli scripts/bench.scala -- diff OLD.json NEW.json
```

Time only compares cleanly between runs on the same machine, platform runtime and settings.

Record each file here with its commit, machine (CPU, OS), platform runtime and settings.

| File | Commit | Machine | Runtime | Settings |
|---|---|---|---|---|
| [2026-12-01-6f4d0bf-jvm.json](2026-12-01-6f4d0bf-jvm.json) | `6f4d0bf` | Apple M1 Pro, 10 cores, macOS 27.2 | OpenJDK 21.0.13 | SMH 1.0.1, 1 fork, 3×1 s warmup, 5×1 s measurement |
| [2026-12-01-6f4d0bf-native.json](2026-12-01-6f4d0bf-native.json) | `6f4d0bf` | Apple M1 Pro, 10 cores, macOS 27.2 | Scala Native 0.5.13, release-full, multithreaded | SMH 1.0.1, 1 fork, 3×1 s warmup, 5×1 s measurement |
