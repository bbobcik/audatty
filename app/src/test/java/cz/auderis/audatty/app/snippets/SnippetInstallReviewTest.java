package cz.auderis.audatty.app.snippets;

import cz.auderis.audatty.terminal.core.SnippetInstallSignal;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

class SnippetInstallReviewTest {
    private final SnippetInstallReview review = new SnippetInstallReview("mine", 2);
    private final SnippetInstallSignal.Ready ready = new SnippetInstallSignal.Ready("svc", "box", "/home/svc", "fish");
    private void send(int seq, int item, SnippetInstallSignal.Detail data) {
        review.accept(new SnippetInstallSignal("mine", 1, seq, item, data));
    }
    @Test void tracksOnlyTheMatchingRunAndKeepsPartialResults() {
        review.accept(new SnippetInstallSignal("other", 1, 1, 0, ready));
        assertThat(review.text()).doesNotContain("/home/svc");
        send(1, 0, ready);
        send(2, 1, new SnippetInstallSignal.Effect("f", "create", "/a", "First"));
        send(3, 2, new SnippetInstallSignal.Effect("f", "current", "/b", "Second"));
        send(4, 0, SnippetInstallSignal.Boundary.INSPECTED);
        send(5, 0, SnippetInstallSignal.Boundary.APPLYING);
        send(6, 1, new SnippetInstallSignal.Result("installed"));
        review.disconnected();
        assertThat(review.text()).contains("/home/svc", "installed", "unconfirmed");
    }
    @Test void refusesGapsAndLateCompletion() {
        send(1, 0, ready);
        send(3, 0, SnippetInstallSignal.Boundary.END);
        send(2, 0, SnippetInstallSignal.Boundary.END);
        assertThat(review.text()).contains("unconfirmed").doesNotContain("Installation complete");
        assertThat(review.confirmedEnd()).isFalse();
    }
}
