# Windows visual review inventory

The comparison starts from release 0.8.2 and incorporates the pending display-position and scrollback changes before UI work.
See the [delivery plan](visual-design-implementation-plan.md) for gates and pilot screens.
Use these groups for regression review.
Inspect focus, enabled actions, minimum usable content and natural size at each migration.
Protected dialogs retain their own confirmation and input rules.

| Pattern | Owner relative to app | Sizing in baseline | Existing direct test by name |
|---|---|---|---|
| Task | `gui/connection/ConnectDialog.java` | Pack | ConnectDialogAcceptanceTest, ConnectionGroupAcceptanceTest, ConnectionGroupChangeTest, ConnectionInventoryAcceptanceTest, ConnectionInventoryTest, ConnectionManagerModelTest, ConnectionNodeKeyTest, ConnectionOpenIntentTest, ConnectionTreeActionAcceptanceTest, ConnectionTreeTagsAcceptanceTest |
| Task | `gui/dialog/TerminalFindDialog.java` | Delegated or content | TerminalFindDialogAcceptanceTest |
| Task | `gui/session/CommandEditorDialog.java` | Delegated or content | CommandEditorModelTest |
| Task | `InputSequenceDialog.java` | Explicit dimensions | InputSequenceDraftAcceptanceTest |
| Task | `gui/editor/ServerSnippetDialog.java` | Pack | ServerSnippetDialogAcceptanceTest, ServerSnippetsTest |
| Task | `gui/config/ForwardingRuleDialog.java` | Delegated or content | ForwardingRulesAcceptanceTest |
| Task | `gui/config/NotificationSoundDialog.java` | Delegated or content | Check workflow suite |
| Task | `DevJobDialog.java` | Pack | DevJobServiceTest |
| Task | `gui/probe/HumanProbeDialog.java` | Pack | HumanProbeDialogTest |
| Task | `gui/probe/CanaryProbeDialog.java` | Pack | CanaryProbeRunTest |
| Task | `KeyEnrollmentDialog.java` | Pack | KeyEnrollmentDialogAcceptanceTest |
| Task | `gui/sftp/SftpTransferDialog.java` | Pack | SftpTransferDialogTest |
| Editor | `gui/config/PreferencesDialog.java` | Explicit dimensions | PreferencesDialogTest |
| Editor | `gui/config/DisplayAppearanceDialog.java` | Explicit dimensions | DisplayAppearanceDialogAcceptanceTest, DisplayAppearanceDraftTest, DisplayAppearanceMoveAcceptanceTest, DisplayAppearanceOverlayTest |
| Editor | `gui/config/SessionSettingsDialog.java` | Delegated or content | Check workflow suite |
| Editor | `TagManagerDialog.java` | Explicit dimensions | Check workflow suite |
| Editor | `gui/connection/ConnectionTagDialog.java` | Delegated or content | Check workflow suite |
| Editor | `gui/connection/TagRelationshipsDialog.java` | Explicit dimensions | Check workflow suite |
| Editor | `gui/workspace/WorkspaceProfileManagerDialog.java` | Explicit dimensions | WorkspaceProfileManagerAcceptanceTest |
| Editor | `gui/forwarding/NamedForwardingDialog.java` | Pack | NamedForwardingDialogTest |
| Picker | `gui/connection/ConnectionInventoryDialog.java` | Explicit dimensions | ConnectionInventoryAcceptanceTest, ConnectionInventoryTest |
| Picker | `gui/session/SessionSearchDialog.java` | Pack | SessionSearchDialogTest |
| Picker | `OmniCommandDialog.java` | Delegated or content | OmniCommandAcceptanceTest, OmniCommandSearchTest |
| Picker | `CommandNavigationDialog.java` | Delegated or content | Check workflow suite |
| Picker | `gui/workspace/WorkspaceLayoutDialog.java` | Delegated or content | WorkspaceLayoutRestoreAcceptanceTest, WorkspaceLayoutsTest |
| Picker | `gui/dialog/FontChooserDialog.java` | Delegated or content | Check workflow suite |
| Picker | `gui/dialog/WindowsFontDialog.java` | Delegated or content | Check workflow suite |
| Picker | `gui/connection/InventoryViewDialog.java` | Explicit dimensions | InventoryViewsAcceptanceTest |
| Inspector | `gui/diagnostics/DiagnosticsDialog.java` | Explicit dimensions | DiagnosticsLogTableModelTest |
| Inspector | `gui/diagnostics/TunnelOverviewDialog.java` | Explicit dimensions | TunnelOverviewAcceptanceTest |
| Inspector | `gui/diagnostics/LiveCommunicationDialog.java` | Explicit dimensions | LiveCommunicationReadingAcceptanceTest |
| Inspector | `TerminalCaptureDialog.java` | Pack | TerminalCaptureAcceptanceTest, TerminalCaptureOutputTest |
| Inspector | `IncidentEvidenceDialog.java` | Delegated or content | IncidentEvidenceAcceptanceTest, IncidentEvidenceTest |
| Protected | `VaultAccessDialog.java` | Delegated or content | Check workflow suite |
| Protected | `SudoRequestDialog.java` | Explicit dimensions | SudoRequestDialogAcceptanceTest |
| Protected | `CredentialMigrationDialog.java` | Delegated or content | Check workflow suite |
| Protected | `PasteReviewDialog.java` | Explicit dimensions | PasteReviewAcceptanceTest |
| Protected | `HostPinsDialog.java` | Pack | Check workflow suite |
| Protected | `gui/dialog/SudoApprovalDialog.java` | Delegated or content | SudoApprovalAcceptanceTest, SudoApprovalDialogTest |
| Protected | `gui/dialog/SensitiveTextDialog.java` | Delegated or content | SensitiveTextVaultTest |
| Protected | `gui/mcp/PermanentMcpTokenDialog.java` | Delegated or content | Check workflow suite |
| Protected | `gui/connection/ReviewedSshRouteDialog.java` | Delegated or content | ReviewedSshRouteAcceptanceTest, ReviewedSshRouteDialogTest |
