package cz.auderis.audatty.app.gui.sftp;

import cz.auderis.audatty.app.sftp.SftpTransferActivity;
import cz.auderis.audatty.app.semantic.SessionCurrentDirectory;
import cz.auderis.audatty.settings.SftpNavigationPreferences.EndpointKey;
import cz.auderis.audatty.ssh.SftpEndpoint;

import java.util.Optional;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.Consumer;

public record SftpSessionTarget(String id, String label, BooleanSupplier current,
                         Function<java.awt.Window, Optional<SftpEndpoint.Remote>> resolve,
                         Function<SftpEndpoint.Remote, Optional<SessionCurrentDirectory>> directory,
                         Consumer<SftpTransferActivity> activity, SftpPaneAppearance appearance, String expectedFingerprint,
                         java.util.function.Supplier<Consumer<SftpTransferActivity>> journal, EndpointKey endpointKey) {
    public SftpSessionTarget(String id, String label, BooleanSupplier current,
                             Function<java.awt.Window, Optional<SftpEndpoint.Remote>> resolve,
                             Function<SftpEndpoint.Remote, Optional<SessionCurrentDirectory>> directory,
                             Consumer<SftpTransferActivity> activity, SftpPaneAppearance appearance, String expectedFingerprint,
                             java.util.function.Supplier<Consumer<SftpTransferActivity>> journal) {
        this(id, label, current, resolve, directory, activity, appearance, expectedFingerprint, journal, null);
    }
}
