# Windows visual review inventory

The comparison starts from release 0.8.2 and incorporates the display-position and scrollback changes in `8af3622e` and `d4499677` before UI work.
See the [delivery plan](visual-design-implementation-plan.md) for gates and pilot screens.
Use these groups for regression review.
Inspect focus, enabled actions, minimum usable content and natural size at each migration.
Protected dialogs retain their own confirmation and input rules.

| Pattern | Owner relative to app | Sizing in baseline | Existing direct test by name | Review outcome |
|---|---|---|---| --- |
| Task | `gui/connection/ConnectDialog.java` | Pack | ConnectDialogAcceptanceTest, ConnectionGroupAcceptanceTest, ConnectionGroupChangeTest, ConnectionInventoryAcceptanceTest, ConnectionInventoryTest, ConnectionManagerModelTest, ConnectionNodeKeyTest, ConnectionOpenIntentTest, ConnectionTreeActionAcceptanceTest, ConnectionTreeTagsAcceptanceTest | Migrated · Task form, Connect then Cancel |
| Task | `gui/dialog/TerminalFindDialog.java` | Delegated or content | TerminalFindDialogAcceptanceTest | Conforms in action order · Search navigation followed by Close |
| Task | `gui/session/CommandEditorDialog.java` | Delegated or content | CommandEditorModelTest | Preserved · uses host or shared dialog layout |
| Task | `InputSequenceDialog.java` | Explicit dimensions | InputSequenceDraftAcceptanceTest | Preserved · reusable send window keeps its draft on hide and separates sensitive input |
| Task | `gui/editor/ServerSnippetDialog.java` | Pack | ServerSnippetDialogAcceptanceTest, ServerSnippetsTest | Conforms in action order · Review and install precede Cancel |
| Task | `gui/config/ForwardingRuleDialog.java` | Delegated or content | ForwardingRulesAcceptanceTest | Preserved · uses host or shared dialog layout |
| Task | `gui/config/NotificationSoundDialog.java` | Delegated or content | Check workflow suite | Preserved · uses host or shared dialog layout |
| Task | `DevJobDialog.java` | Pack | DevJobServiceTest | Migrated · Stop and close confirm while the session is live; no live-job walkthrough |
| Task | `gui/probe/HumanProbeDialog.java` | Pack | HumanProbeDialogTest | Conforms in action order · Task actions precede Cancel |
| Task | `gui/probe/CanaryProbeDialog.java` | Pack | CanaryProbeRunTest | Preserved · stopping or closing a running probe has cancellation semantics |
| Task | `KeyEnrollmentDialog.java` | Pack | KeyEnrollmentDialogAcceptanceTest | Preserved · explicit security decisions and focus defaults |
| Task | `gui/sftp/SftpTransferDialog.java` | Pack | SftpTransferDialogTest | Conforms · SFTP acceptance tests cover resizing and cancellation; unchanged |
| Editor | `gui/config/PreferencesDialog.java` | Explicit dimensions | PreferencesDialogTest | Migrated · Scrollable editor, policy choices, preview and persistent footer |
| Editor | `gui/config/DisplayAppearanceDialog.java` | Explicit dimensions | DisplayAppearanceDialogAcceptanceTest, DisplayAppearanceDraftTest, DisplayAppearanceMoveAcceptanceTest, DisplayAppearanceOverlayTest | Conforms in action order · Save precedes Cancel or Close |
| Editor | `gui/config/SessionSettingsDialog.java` | Delegated or content | Check workflow suite | Preserved · uses host or shared dialog layout |
| Editor | `TagManagerDialog.java` | Explicit dimensions | Check workflow suite | Preserved · modeless management with explicit Close and Escape |
| Editor | `gui/connection/ConnectionTagDialog.java` | Delegated or content | Check workflow suite | Preserved · uses host or shared dialog layout |
| Editor | `gui/connection/TagRelationshipsDialog.java` | Explicit dimensions | Check workflow suite | Conforms · shared option panes and Continue before Cancel |
| Editor | `gui/workspace/WorkspaceProfileManagerDialog.java` | Explicit dimensions | WorkspaceProfileManagerAcceptanceTest | Conforms · Open precedes Cancel, management actions precede Close |
| Editor | `gui/forwarding/NamedForwardingDialog.java` | Pack | NamedForwardingDialogTest | Migrated · Stop confirms and sits under the tunnel list; no live-tunnel walkthrough |
| Picker | `gui/connection/ConnectionInventoryDialog.java` | Explicit dimensions | ConnectionInventoryAcceptanceTest, ConnectionInventoryTest | Migrated · Aligned results, explicit actions, scalable size |
| Picker | `gui/session/SessionSearchDialog.java` | Pack | SessionSearchDialogTest | Migrated · Enter or double-click shows a result, Show Location precedes Close, Escape closes |
| Picker | `OmniCommandDialog.java` | Delegated or content | OmniCommandAcceptanceTest, OmniCommandSearchTest | Preserved · uses host or shared dialog layout |
| Picker | `CommandNavigationDialog.java` | Delegated or content | Check workflow suite | Preserved · uses host or shared dialog layout |
| Picker | `gui/workspace/WorkspaceLayoutDialog.java` | Delegated or content | WorkspaceLayoutRestoreAcceptanceTest, WorkspaceLayoutsTest | Preserved · uses host or shared dialog layout |
| Picker | `gui/dialog/FontChooserDialog.java` | Delegated or content | Check workflow suite | Preserved · uses host or shared dialog layout |
| Picker | `gui/dialog/WindowsFontDialog.java` | Delegated or content | Check workflow suite | Preserved · native Windows chooser |
| Picker | `gui/connection/InventoryViewDialog.java` | Explicit dimensions | InventoryViewsAcceptanceTest | Conforms · Apply Filters precedes Cancel, with Escape bound |
| Inspector | `gui/diagnostics/DiagnosticsDialog.java` | Explicit dimensions | DiagnosticsLogTableModelTest | Migrated · Recent records, named selectors and independent filters |
| Inspector | `gui/diagnostics/TunnelOverviewDialog.java` | Explicit dimensions | TunnelOverviewAcceptanceTest | Conforms in action order · Inspector actions precede Close |
| Inspector | `gui/diagnostics/LiveCommunicationDialog.java` | Explicit dimensions | LiveCommunicationReadingAcceptanceTest | Conforms · LiveCommunicationReadingAcceptanceTest covers reading position and resume; unchanged |
| Inspector | `TerminalCaptureDialog.java` | Pack | TerminalCaptureAcceptanceTest, TerminalCaptureOutputTest | Conforms · Copy and Export precede Cancel, the safe default |
| Inspector | `IncidentEvidenceDialog.java` | Delegated or content | IncidentEvidenceAcceptanceTest, IncidentEvidenceTest | Preserved · uses host or shared dialog layout |
| Protected | `VaultAccessDialog.java` | Delegated or content | Check workflow suite | Preserved · explicit security decisions and focus defaults |
| Protected | `SudoRequestDialog.java` | Explicit dimensions | SudoRequestDialogAcceptanceTest | Preserved · explicit security decisions and focus defaults |
| Protected | `CredentialMigrationDialog.java` | Delegated or content | Check workflow suite | Preserved · explicit security decisions and focus defaults |
| Protected | `PasteReviewDialog.java` | Explicit dimensions | PasteReviewAcceptanceTest | Preserved · explicit security decisions and focus defaults |
| Protected | `HostPinsDialog.java` | Pack | Check workflow suite | Preserved · explicit security decisions and focus defaults |
| Protected | `gui/dialog/SudoApprovalDialog.java` | Delegated or content | SudoApprovalAcceptanceTest, SudoApprovalDialogTest | Preserved · explicit security decisions and focus defaults |
| Protected | `gui/dialog/SensitiveTextDialog.java` | Delegated or content | SensitiveTextVaultTest | Preserved · explicit security decisions and focus defaults |
| Protected | `gui/mcp/PermanentMcpTokenDialog.java` | Delegated or content | Check workflow suite | Preserved · explicit security decisions and focus defaults |
| Protected | `gui/connection/ReviewedSshRouteDialog.java` | Delegated or content | ReviewedSshRouteAcceptanceTest, ReviewedSshRouteDialogTest | Preserved · explicit security decisions and focus defaults |

## Additional pilots

Session Overview keeps its list, preview mode, placement and keyboard navigation.
The selected session action precedes Cancel.
Session Inspector opens on Summary, with protocol information on Technical details.
Close and Escape dismiss it separately from the SFTP actions.
The inventory describes source review and targeted checks and does not imply a keyboard walkthrough of every window.

## Verification on Windows

The release captures are the visual baseline.
The pre-UI build and acceptance compilation also passed after the display-position and scrollback edits.
The screenshots were collected with synthetic settings and a fake SSH connector on isolated Windows desktops.
The comparison covers 920 × 560, 980 × 640, 1100 × 720, 1366 × 768 and 1440 × 900 at default scale, plus narrow and typical sizes with FlatLaf at 125%, 150% and 200%.
The selected screenshots and tests cover these findings.

| Finding | Evidence |
|---|---|
| 01, 03 | At 920 × 560 and 150% the tree retained Primary #1 and Standby #2 and the header showed payments-2 and its port. After dismissal, switching sessions and returning retained Failed and safe next steps. A separate pair shared a host, long username and port 2222. |
| 02, 10 | Terminal and AI Access showed stacked choices. At 150%, saving Reject multiline paste and Token, reopening to verify both and cancelling succeeded. The token header appeared only for Token. The fixture kept MCP disabled. |
| 04 | Fit 80 Columns took the 980 × 640 fixture from 73 to 80 columns with 30 rows, without a font change. |
| 05 | The empty finder disabled profile actions. The 16-profile finder placed node 5 before node 10. Inventory suites cover filtered views, aliases, large data and keyboard selection. |
| 06 | SSH and Effective settings both showed Every 4 hours (default). The source is Audatty default. The profile test checks hidden custom input and retained seconds across toggles. |
| 07 | A simulated transport failure appeared on opening the log. DiagnosticsDialogAcceptanceTest checks latest selection, manual scroll and selection, text and scope filtering and unchanged recording level. |
| 08, 11 | Connect, Settings, Session Overview and Session Inspector were exercised. Detached-session tests also verify keyboard routing, cancellation and restoration. |
| 09 | GuiPaletteTest checks 4.5:1 on white, toolbar and gray backgrounds and checks the paired foreground on dark selection. All 39 workspace glyphs were rendered on four sample backgrounds. |

The integrated Gradle build, 33 architecture checks and isolated Windows app-image launcher smoke passed.
The project unit reports contain 1,940 passes and two environment skips for graphical launcher construction and Linux-only snippet tooling.
The selected Swing acceptance runs passed 89 cases in four groups, including the dedicated diagnostics case.
The full interactive acceptance suite was not run.
Physical monitor transitions, Windows high-contrast mode, assistive technology, exhaustive keyboard traversal and a complete state-by-window matrix remain unverified.
The review does not guarantee distinct shortened names for every possible user-defined label.
Use the full identity in the input menu or tooltip for unusually similar labels.
The development session and named tunnel dialogs have not been walked through against a live job or tunnel.
