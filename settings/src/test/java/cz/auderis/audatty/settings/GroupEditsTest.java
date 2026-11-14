package cz.auderis.audatty.settings;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class GroupEditsTest {
    private static final GroupIdentity ROOT = key("root");
    private static final GroupIdentity PARENT = key("parent");
    private static final GroupIdentity CHILD = key("child");
    private static final GroupIdentity DESTINATION = key("destination");
    private static final GroupIdentity IMPORTED = new GroupIdentity("ssh-config", "ssh-config");

    @Test
    void createsRenamesAndMovesGroupsWithoutChangingTheirIdsOrMemberships() {
        ConfigurationTree before = tree();
        ConfigurationTree after = GroupEdits.move(GroupEdits.rename(before, PARENT, "Renamed"), PARENT, DESTINATION);
        after = GroupEdits.create(after, CHILD, "new-id", "New group");

        assertThat(before.internalRootGroup().groups()).extracting(ConnectionGroup::id)
                .containsExactly("parent", "destination");
        assertThat(after.internalRootGroup().groups()).singleElement().satisfies(destination -> {
            assertThat(destination.id()).isEqualTo(DESTINATION.groupId());
            assertThat(destination.groups()).singleElement().satisfies(parent -> {
                assertThat(parent.id()).isEqualTo(PARENT.groupId());
                assertThat(parent.name()).isEqualTo("Renamed");
                assertThat(parent.groups().getFirst().groups()).extracting(ConnectionGroup::id).containsExactly("new-id");
                assertThat(parent.servers()).extracting(SavedServerProfile::id).containsExactly("remote");
            });
        });
        assertThat(after.sources().get(1)).isSameAs(before.sources().get(1));
        assertThat(after.virtualServerOverlays()).isEqualTo(before.virtualServerOverlays());
        assertThat(after.organization()).isSameAs(before.organization());
    }

    @Test
    void removesNonemptyGroupOnlyWithDestinationAndKeepsChildContent() {
        ConfigurationTree before = tree();
        assertThatIllegalArgumentException().isThrownBy(() -> GroupEdits.remove(before, PARENT, null));

        ConfigurationTree after = GroupEdits.remove(before, PARENT, ROOT);

        assertThat(after.internalRootGroup().groups()).extracting(ConnectionGroup::id)
                .containsExactly("destination", "child");
        assertThat(after.internalRootGroup().servers()).extracting(SavedServerProfile::id).containsExactly("remote");
        assertThat(after.organization().membershipIndex().groupTags(PARENT)).isEmpty();
        assertThat(after.organization().membershipIndex().groupTags(CHILD)).containsExactly("tag");
    }

    @ParameterizedTest
    @ValueSource(strings = {"parent", "child", "missing"})
    void rejectsMissingOrCyclicDestinations(String groupId) {
        ConfigurationTree before = tree();
        var destination = key(groupId);

        assertThatIllegalArgumentException().isThrownBy(() -> GroupEdits.move(before, PARENT, destination));
        assertThatIllegalArgumentException().isThrownBy(() -> GroupEdits.remove(before, PARENT, destination));
    }

    @ParameterizedTest
    @ValueSource(strings = {"root", "external", "ambiguous"})
    void rejectsNonEditableGroups(String group) {
        ConfigurationTree before = tree();
        GroupIdentity target = switch (group) {
            case "root" -> ROOT;
            case "external" -> IMPORTED;
            default -> key(group);
        };
        if (group.equals("ambiguous")) {
            before = before.withInternalRoot(group("root", List.of(group(group, List.of()), group(group, List.of()))));
        }
        ConfigurationTree candidate = before;

        assertThatIllegalArgumentException().isThrownBy(() -> GroupEdits.rename(candidate, target, "Renamed"));
    }

    private static ConfigurationTree tree() {
        var profile = new SavedServerProfile("remote", "Remote", "example.test", 22, "ops",
                SavedServerAuthentication.PASSWORD, "", "", null);
        var parent = new ConnectionGroup("parent", "parent", null, List.of(group("child", List.of())), List.of(profile));
        var root = group("root", List.of(parent, group("destination", List.of())));
        var organization = OrganizationSettings.empty().withTag(new TagDefinition("tag", "Operations", null))
                .editMemberships("tag", Set.of(), Set.of(PARENT, CHILD), true, p -> false, g -> true);
        return ConfigurationTree.defaults().withInternalRoot(root).withOrganization(organization)
                .withVirtualServerOverlays(List.of(VirtualServerOverlay.empty("ssh-config", "Alias")));
    }

    private static ConnectionGroup group(String id, List<ConnectionGroup> children) {
        return new ConnectionGroup(id, id, null, children, List.of());
    }

    private static GroupIdentity key(String id) {
        return new GroupIdentity("internal", id);
    }
}
