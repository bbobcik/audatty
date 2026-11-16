# Terminal simulator

## Overview

This package provides a developer Swing harness and a synthetic parser throughput benchmark.

## Interface

- [`TerminalSimulatorTool`](../../../terminal/sim/src/main/java/cz/auderis/audatty/terminal/sim/TerminalSimulatorTool.java#L20) launches [`TerminalSimulatorFrame`](../../../terminal/sim/src/main/java/cz/auderis/audatty/terminal/sim/TerminalSimulatorFrame.java#L50) on Swing's event dispatch thread.
- [`TerminalScenarioTextDecoder.decode`](../../../terminal/sim/src/main/java/cz/auderis/audatty/terminal/sim/TerminalScenarioTextDecoder.java#L15) interprets escape notation for feeding bytes into the terminal.
- [`TerminalScenarioRecorder`](../../../terminal/sim/src/main/java/cz/auderis/audatty/terminal/sim/TerminalScenarioRecorder.java#L15) records server output, client input, resize events, and notes, and exports the event sequence and screen text.
- [`TerminalThroughputBenchmark.main`](../../../terminal/sim/src/main/java/cz/auderis/audatty/terminal/sim/TerminalThroughputBenchmark.java#L27) measures scrolling text and styled full-screen updates.

## Invariants

- [`TerminalScenarioEvent`](../../../terminal/sim/src/main/java/cz/auderis/audatty/terminal/sim/TerminalScenarioEvent.java#L9) requires a type and copies its byte array on construction and access.
- [`TerminalScenarioRecorder.events`](../../../terminal/sim/src/main/java/cz/auderis/audatty/terminal/sim/TerminalScenarioRecorder.java#L53) returns an immutable list snapshot.
- [`TerminalThroughputBenchmark.feed`](../../../terminal/sim/src/main/java/cz/auderis/audatty/terminal/sim/TerminalThroughputBenchmark.java#L53) constructs a fresh screen and parser for each invocation.

## Side Effects

- [`TerminalSimulatorFrame`](../../../terminal/sim/src/main/java/cz/auderis/audatty/terminal/sim/TerminalSimulatorFrame.java#L135) writes the exported capture to its diagnostics area.
- [`TerminalScenarioRecorder.export`](../../../terminal/sim/src/main/java/cz/auderis/audatty/terminal/sim/TerminalScenarioRecorder.java#L67) includes raw simulated bytes in hexadecimal and the current visible screen text.
- [`TerminalThroughputBenchmark`](../../../terminal/sim/src/main/java/cz/auderis/audatty/terminal/sim/TerminalThroughputBenchmark.java#L34) prints the best measured throughput for each synthetic workload to standard output.

## Verification

From the repository root, run `bash ./gradlew :terminal:sim:test` or `./gradlew.bat :terminal:sim:test` in PowerShell.
Run the simulator with `bash ./gradlew :terminal:sim:run` or `./gradlew.bat :terminal:sim:run` in PowerShell.
Run the benchmark with `bash ./gradlew :terminal:sim:runThroughputBenchmark` or `./gradlew.bat :terminal:sim:runThroughputBenchmark` in PowerShell.
