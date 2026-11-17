# Configuration Tab Assembly

## Overview

This package assembles Swing configuration editors from tab contributions and settings-group descriptors.

## Interface

- [`ConfigurationPanelAssembler.assembleEditor`](../../../app/src/main/java/cz/auderis/audatty/app/config/ConfigurationPanelAssembler.java) builds a modeless editor for a `ConfigurationEditorContext`.
- [`AppConfigurationTabModule.standardContributions`](../../../app/src/main/java/cz/auderis/audatty/app/config/AppConfigurationTabModule.java) supplies the standard tab bindings.
- [`ConfigurationTabContribution`](../../../app/src/main/java/cz/auderis/audatty/app/config/ConfigurationTabContribution.java), [`ConfigurationTarget`](../../../app/src/main/java/cz/auderis/audatty/app/config/ConfigurationTarget.java), and [`SettingsGroupDescriptor`](../../../app/src/main/java/cz/auderis/audatty/app/config/SettingsGroupDescriptor.java) define tab applicability by scope and capability.
- [`ConfigurationTabModel`](../../../app/src/main/java/cz/auderis/audatty/app/config/ConfigurationTabModel.java) exposes tab creation and the draft, save, and revert callbacks.
- [`ConfigurationEditorPanel.SequenceEditor`](../../../app/src/main/java/cz/auderis/audatty/app/config/ConfigurationEditorPanel.java) supplies the sequence view and draft lifecycle without coupling the editor to desktop composition.
- [`SettingsTabs`](../../../app/src/main/java/cz/auderis/audatty/app/gui/SettingsTabs.java) provides shared category navigation and scrolling.

## Invariants

- `ConfigurationPanelAssembler` sorts visible contributions by order and ID and rejects a contribution that mixes group scopes.
- `ConfigurationTarget` requires a scope and copies its edit capabilities.
- [`ConfigurationEditorPanel.canLeave`](../../../app/src/main/java/cz/auderis/audatty/app/config/ConfigurationEditorPanel.java) checks configuration and input sequence drafts when leaving an editor.

## Side Effects

- `ConfigurationEditorPanel` creates and updates Swing controls for drafts and invokes the model's save or discard callback when the user chooses the corresponding action.

## Verification

From the repository root, run `bash ./gradlew :app:test` on Linux or `./gradlew.bat :app:test` on Windows.
