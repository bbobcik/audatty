package cz.auderis.audatty.app.gui.session;

import cz.auderis.audatty.app.session.CommandRanges;
import cz.auderis.audatty.terminal.core.TerminalTextMatch;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

class SessionSearchDialogTest {
    @ParameterizedTest
    @CsvSource({"1,8,4,5,true", "1,10,3,4,true", "1,10,3,5,false", "1,8,3,5,false", "1,9,0,20,true", "2,9,0,20,false"})
    void commandSearchRequiresTheWholeMatchInTheRetainedRange(long epoch, long line, int first, int last, boolean expected) {
        var block = new CommandRanges.Block(new CommandRanges.Position(1, 8, 4), new CommandRanges.Position(1, 9, 0),
                new CommandRanges.Position(1, 10, 5), 1, Instant.EPOCH);
        assertThat(SessionSearchDialog.within(block, epoch, new TerminalTextMatch(line, first, last))).isEqualTo(expected);
    }
}
