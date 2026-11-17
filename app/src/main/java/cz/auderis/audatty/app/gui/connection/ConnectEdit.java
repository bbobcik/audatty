package cz.auderis.audatty.app.gui.connection;

import cz.auderis.corusco.annotations.form.CoruscoForm;
import cz.auderis.corusco.annotations.form.TextField;
import cz.auderis.corusco.annotations.validation.IntRange;
import cz.auderis.corusco.annotations.validation.Required;

@CoruscoForm(id = "connection/ad-hoc")
record ConnectEdit(
        @TextField @Required String host,
        @TextField @Required @IntRange(min = 1, max = 65_535) int port,
        @TextField @Required String username,
        @TextField String privateKey
) {}
