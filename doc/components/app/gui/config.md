# Configuration Views

## Overview

This package adapts application, group, and profile configuration models to Swing editors and read-only views.

## Interface

- [`MainWindowConfigurationPanelFactory`](../../../../app/src/main/java/cz/auderis/audatty/app/gui/config/MainWindowConfigurationPanelFactory.java) builds group, server, and virtual-source panels.
- The terminal appearance and shell-timeout tabs each own their fields and inherited-value bindings.
- [`PreferencesDialog`](../../../../app/src/main/java/cz/auderis/audatty/app/gui/config/PreferencesDialog.java) owns the modal lifecycle and binds the typed preferences view to the transactional settings draft.
- [`GroupConfigurationModel`](../../../../app/src/main/java/cz/auderis/audatty/app/gui/config/GroupConfigurationModel.java) and [`ServerConfigurationModel`](../../../../app/src/main/java/cz/auderis/audatty/app/gui/config/ServerConfigurationModel.java) supply the values rendered by the factory.
- [`SwitchingConfigurationTabModel`](../../../../app/src/main/java/cz/auderis/audatty/app/gui/config/SwitchingConfigurationTabModel.java) dispatches tab factories and manages draft validation and save.
- [`EffectiveSettingsPanel`](../../../../app/src/main/java/cz/auderis/audatty/app/gui/config/EffectiveSettingsPanel.java) displays effective values and their sources.
- [`MainWindowConfigurationController`](../../../../app/src/main/java/cz/auderis/audatty/app/gui/config/MainWindowConfigurationController.java) supplies an optional sequence editor through the configuration editor contract.

## Invariants

- `MainWindowConfigurationPanelFactory.virtualServerPanel` enables terminal visual editing only when the controller grants that capability.
- `SwitchingConfigurationTabModel.saveAll` validates drafts before applying them and guards against reentrant saves.
- [`ConfigurationDraft`](../../../../app/src/main/java/cz/auderis/audatty/app/gui/config/ConfigurationDraft.java) specifies the typed group or profile value a tab can update.

## Side Effects

- The view factory wires session, route review, and key enrollment actions to [`MainWindowConfigurationController`](../../../../app/src/main/java/cz/auderis/audatty/app/gui/config/MainWindowConfigurationController.java).
- `SwitchingConfigurationTabModel` listens to registered form fields and publishes draft changes.

## Verification

From the repository root, run `bash ./gradlew :app:test` on Linux or `./gradlew.bat :app:test` on Windows.
