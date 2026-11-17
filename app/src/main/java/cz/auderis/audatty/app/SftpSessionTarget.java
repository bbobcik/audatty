package cz.auderis.audatty.app;

import cz.auderis.audatty.app.semantic.SessionCurrentDirectory;
import cz.auderis.audatty.ssh.SftpEndpoint;

import java.util.Optional;
import java.util.function.BooleanSupplier;
import java.util.function.Function;

record SftpSessionTarget(String id, String label, BooleanSupplier current,
                         Function<java.awt.Window, Optional<SftpEndpoint.Remote>> resolve,
                         Function<SftpEndpoint.Remote, Optional<SessionCurrentDirectory>> directory) {}
