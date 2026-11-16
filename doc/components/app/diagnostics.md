# Live Communication Capture

## Overview

This package provides the in-memory capture and rendering model for the live communication window.

## Interface

- [`RawCommunicationCaptureBuffer`](../../../app/src/main/java/cz/auderis/audatty/app/diagnostics/RawCommunicationCaptureBuffer.java) records and reads session packets, exposes listener registration, and supports clearing the capture.
- [`RawCommunicationPacket`](../../../app/src/main/java/cz/auderis/audatty/app/diagnostics/RawCommunicationPacket.java) gives each packet a timestamp, kind, and byte array.
- [`RawCommunicationDumpFormatter.format`](../../../app/src/main/java/cz/auderis/audatty/app/diagnostics/RawCommunicationDumpFormatter.java) renders a packet for display.

## Invariants

- `RawCommunicationCaptureBuffer` limits retained packet count and bytes and replaces sensitive outgoing bytes before buffering.
- `RawCommunicationPacket` copies bytes both at construction and on access.
- `RawCommunicationCaptureBuffer.read` returns a continuation sequence and offset so callers can consume bounded slices.

## Side Effects

- The capture buffer updates its retained entries in memory and notifies registered [`RawCommunicationCaptureListener`](../../../app/src/main/java/cz/auderis/audatty/app/diagnostics/RawCommunicationCaptureListener.java) callbacks on append.

## Verification

From the repository root, run `bash ./gradlew :app:test` on Linux or `./gradlew.bat :app:test` on Windows.
