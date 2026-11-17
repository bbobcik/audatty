package cz.auderis.audatty.app.session;

import cz.auderis.audatty.ssh.SshConnectionBinding;
import cz.auderis.audatty.terminal.swing.TerminalPastePolicy;
import cz.auderis.audatty.terminal.swing.TerminalPastePolicyContext;

import java.util.Optional;

/** User-managed environment and verified SSH identity for the current attempt. */
public record ExecutionContext(Environment environment, Optional<SshConnectionBinding> binding) {
    public enum Environment { UNSPECIFIED, DEVELOPMENT, TEST, PRODUCTION }

    TerminalPastePolicyContext pasteContext(TerminalPastePolicyContext context) {
        if (environment != Environment.PRODUCTION || context.policy() == TerminalPastePolicy.REJECT_MULTILINE) {
            return context;
        }
        return new TerminalPastePolicyContext(TerminalPastePolicy.CONFIRM_MULTILINE, context.inspectionResult(),
                context.characterCount(), context.lineCount(), context.bracketedPaste());
    }

    public String statusText() {
        return binding.map(value -> value.account() + "@" + value.host() + ":" + value.port() + " | "
                        + (value.routeName().isBlank() ? "Direct SSH" : value.routeName()) + " | " + environment
                        + " | " + ("root".equals(value.account()) ? "SSH account root" : "Shell privilege unknown"))
                .orElse("Destination not verified | " + environment + " | Shell privilege unknown");
    }
}
