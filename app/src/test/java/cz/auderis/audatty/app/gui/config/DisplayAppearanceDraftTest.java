package cz.auderis.audatty.app.gui.config;

import cz.auderis.audatty.settings.DisplayAppearanceProfile;
import cz.auderis.audatty.settings.DisplayAppearanceProfile.DisplayId;
import cz.auderis.audatty.settings.DisplayAppearanceSnapshot;
import cz.auderis.audatty.settings.DisplayPositionPreference;
import cz.auderis.audatty.settings.TerminalPreferences;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DisplayAppearanceDraftTest {
    @Test
    void stagesRememberPositionWithoutCreatingOrRemovingAnAppearanceSnapshot() {
        var external = new DisplayId("external");
        var draft = new DisplayAppearanceDraft(List.of(), List.of());
        draft.rememberPosition(external, "External", true);
        assertThat(draft.positionPreferences()).containsExactly(new DisplayPositionPreference(external, "External"));
        assertThat(draft.profiles()).isEmpty();

        draft.saveCurrent(external, external, "External", snapshot());
        draft.rememberPosition(external, "External", false);
        assertThat(draft.positionPreferences()).isEmpty();
        assertThat(draft.profiles()).hasSize(1);
    }

    @Test
    void stagesAndReplacesOneRowPerDisplayAndRemovesOfflineRows() {
        var external = new DisplayId("external");
        var laptop = new DisplayId("laptop");
        var before = new DisplayAppearanceProfile(laptop, "Laptop", snapshot());
        var draft = new DisplayAppearanceDraft(List.of(before));
        draft.saveCurrent(external, external, "External", snapshot());
        draft.saveCurrent(external, external, "Updated", snapshot());
        assertThat(draft.profiles()).extracting(DisplayAppearanceProfile::label).containsExactly("Laptop", "Updated");
        draft.remove(laptop);
        assertThat(draft.profiles()).extracting(DisplayAppearanceProfile::display).containsExactly(external);
    }

    @Test
    void rejectsChangedOrMissingIdentityBeforeMutating() {
        var draft = new DisplayAppearanceDraft(List.of());
        var original = new DisplayId("original");
        assertThatThrownBy(() -> draft.saveCurrent(original, new DisplayId("next"), "Next", snapshot()))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> draft.saveCurrent(original, null, "Unknown", snapshot()))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(draft.profiles()).isEmpty();
    }

    private static DisplayAppearanceSnapshot snapshot() {
        return DisplayAppearanceSnapshot.capture(TerminalPreferences.defaults(), true);
    }
}
