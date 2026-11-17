package cz.auderis.audatty.app.gui.config;

import cz.auderis.corusco.annotations.form.CheckBox;
import cz.auderis.corusco.annotations.form.CoruscoForm;

@CoruscoForm(id = "preferences/application/workspace")
record ApplicationWorkspacePreferencesEdit(
        @CheckBox boolean connectionsVisible,
        @CheckBox boolean statusBarVisible,
        @CheckBox boolean rememberTreeExpansion,
        @CheckBox boolean firstOpenSshAliasOnly
) {}
