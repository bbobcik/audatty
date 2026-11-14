package cz.auderis.audatty.app.gui.shell;

import javax.swing.Action;

/**
 * Shared main-window actions used by menus, toolbars, and palettes.
 */
public record MainWindowActionSet(
        Action connect,
        Action disconnect,
        Action reconnect,
        Action closeSession,
        Action copy,
        Action paste,
        Action commandEditor,
        Action inputSequences,
        Action sensitiveInput,
        Action sessionDiagnostics,
        Action specialKeyMode,
        Action presentationMode,
        Action addGroup,
        Action addServer,
        Action duplicateNode,
        Action moveUp,
        Action moveDown,
        Action deleteNode,
        Action openProfile,
        Action editProfile,
        Action sftp,
        Action removeProfile,
        Action detachSession
) {
}
