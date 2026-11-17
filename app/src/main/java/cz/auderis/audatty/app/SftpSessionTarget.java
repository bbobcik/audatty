package cz.auderis.audatty.app;

import cz.auderis.audatty.app.semantic.SessionCurrentDirectory;
import cz.auderis.audatty.ssh.SftpEndpoint;

import java.util.Optional;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.Consumer;

record SftpSessionTarget(String id, String label, BooleanSupplier current,
                         Function<java.awt.Window, Optional<SftpEndpoint.Remote>> resolve,
                         Function<SftpEndpoint.Remote, Optional<SessionCurrentDirectory>> directory,
                         Consumer<SftpTransferActivity> activity, SftpPaneAppearance appearance, String expectedFingerprint,
                         java.util.function.Supplier<Consumer<SftpTransferActivity>> journal) {
    SftpSessionTarget(String id, String label, BooleanSupplier current,
                      Function<java.awt.Window, Optional<SftpEndpoint.Remote>> resolve,
                      Function<SftpEndpoint.Remote, Optional<SessionCurrentDirectory>> directory) {
        this(id, label, current, resolve, directory, ignored -> {},
                SftpPaneAppearance.profile(null, null, ExecutionContext.Environment.UNSPECIFIED), null, () -> ignored -> {});
    }
}
