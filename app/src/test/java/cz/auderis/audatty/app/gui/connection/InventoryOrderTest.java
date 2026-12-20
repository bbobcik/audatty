package cz.auderis.audatty.app.gui.connection;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import static org.assertj.core.api.Assertions.assertThat;

class InventoryOrderTest {
    @ParameterizedTest
    @CsvSource({"node 5, Node 10", "db02, db100", "node 2, node 02", "n9a1, n9a1234567890123456789012"})
    void comparesNumbersWithoutOverflow(String earlier, String later) {
        assertThat(ConnectionInventory.compareNames(earlier, later)).isNegative();
        assertThat(ConnectionInventory.compareNames(later, earlier)).isPositive();
    }
}
