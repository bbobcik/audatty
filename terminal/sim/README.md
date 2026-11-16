# Terminal simulator module

## Overview

Provides an interactive Swing terminal harness, scenario export, and a synthetic parser benchmark.

## Package Contracts

- [Terminal simulator](../../doc/components/terminal/simulator.md) covers scenario input, capture, and benchmarking.

## Interface

`TerminalSimulatorTool` launches the harness, and `TerminalThroughputBenchmark` runs synthetic parser workloads. [`TerminalSimulatorTool`](./src/main/java/cz/auderis/audatty/terminal/sim/TerminalSimulatorTool.java)

## Invariants

Recorded event byte arrays are copied on input and output. [`TerminalScenarioEvent`](./src/main/java/cz/auderis/audatty/terminal/sim/TerminalScenarioEvent.java)

## Side Effects

The simulator displays exported captures in its diagnostics area, and the benchmark prints throughput. [`TerminalSimulatorFrame`](./src/main/java/cz/auderis/audatty/terminal/sim/TerminalSimulatorFrame.java)

## Verification

From the repository root, run `bash ./gradlew :terminal:sim:test` or `./gradlew.bat :terminal:sim:test` in PowerShell.
