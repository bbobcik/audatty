package cz.auderis.audatty.app.session;

import cz.auderis.audatty.terminal.core.SudoAskpassSignal;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.assertj.core.api.Assertions.assertThat;

class SessionSudoRequestTest {
    private static final String TOKEN = "0123456789abcdef0123456789abcdef";
    private static final String OTHER = "abcdef0123456789abcdef0123456789";

    @ParameterizedTest
    @EnumSource(value = SudoAskpassSignal.Kind.class, names = {"FINISHED", "RECEIPT"})
    void retiresOnlyMatchingRequest(SudoAskpassSignal.Kind kind) {
        var request = new SessionSudoRequest();
        assertThat(request.accept(signal(SudoAskpassSignal.Kind.CHALLENGE, TOKEN))).isTrue();
        assertThat(request.accept(signal(SudoAskpassSignal.Kind.CHALLENGE, OTHER))).isFalse();
        assertThat(request.accept(signal(kind, OTHER))).isFalse();
        assertThat(request.isCurrent(TOKEN)).isTrue();
        assertThat(request.accept(signal(kind, TOKEN))).isTrue();
        assertThat(request.isCurrent(TOKEN)).isFalse();
    }

    @ParameterizedTest
    @EnumSource(value = SudoAskpassSignal.Kind.class, names = {"READY", "RECEIPT", "FINISHED"})
    void ignoresMessagesWithoutAnActiveChallenge(SudoAskpassSignal.Kind kind) {
        assertThat(new SessionSudoRequest().accept(signal(kind, TOKEN))).isFalse();
    }

    @ParameterizedTest
    @EnumSource(value = SudoAskpassSignal.Kind.class, names = {"READY"})
    void deliversReadyOnlyOnce(SudoAskpassSignal.Kind kind) {
        var request = new SessionSudoRequest();
        assertThat(request.accept(signal(SudoAskpassSignal.Kind.CHALLENGE, TOKEN))).isTrue();
        assertThat(request.accept(signal(kind, TOKEN))).isTrue();
        assertThat(request.accept(signal(kind, TOKEN))).isFalse();
    }

    @ParameterizedTest
    @EnumSource(value = SudoAskpassSignal.Kind.class, names = {"FINISHED", "RECEIPT"})
    void reusedRemoteTokenDoesNotReviveAnEarlierRequest(SudoAskpassSignal.Kind end) {
        var request = new SessionSudoRequest();
        assertThat(request.accept(signal(SudoAskpassSignal.Kind.CHALLENGE, TOKEN))).isTrue();
        var first = request.identity();
        assertThat(request.isCurrent(TOKEN, first)).isTrue();
        assertThat(request.accept(signal(end, TOKEN))).isTrue();
        assertThat(request.accept(signal(SudoAskpassSignal.Kind.CHALLENGE, TOKEN))).isTrue();
        assertThat(request.isCurrent(TOKEN, first)).isFalse();
        assertThat(request.identity()).isNotEqualTo(first);
    }

    @ParameterizedTest
    @EnumSource(value = SudoAskpassSignal.Kind.class, names = {"FINISHED", "RECEIPT"})
    void reportsUnacknowledgedDeliveryOnce(SudoAskpassSignal.Kind end) {
        var request = new SessionSudoRequest();
        request.accept(signal(SudoAskpassSignal.Kind.CHALLENGE, TOKEN));
        var id = request.identity();
        request.markDispatched(id);
        assertThat(request.dispatched()).isTrue();
        assertThat(request.accept(signal(end, TOKEN))).isTrue();
        assertThat(request.reportUncertain(id)).isEqualTo(end == SudoAskpassSignal.Kind.FINISHED);
        assertThat(request.reportUncertain(id)).isFalse();
    }

    private static SudoAskpassSignal signal(SudoAskpassSignal.Kind kind, String token) {
        return new SudoAskpassSignal(kind, token, "", "", "");
    }
}
