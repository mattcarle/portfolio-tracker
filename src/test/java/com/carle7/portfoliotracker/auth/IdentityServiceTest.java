package com.carle7.portfoliotracker.auth;

import com.carle7.portfoliotracker.DatabaseTestSupport;
import com.carle7.portfoliotracker.auth.IdentityService.Identity;
import com.carle7.portfoliotracker.user.AppUser;
import com.carle7.portfoliotracker.user.Role;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class IdentityServiceTest extends DatabaseTestSupport {

    @Autowired IdentityService identities;

    private static Identity identity(String sub, String email, boolean verified, boolean admin) {
        return new Identity(sub, email, verified, "Ann", "Example", admin);
    }

    @Test
    void anExistingUserIsLinkedByVerifiedEmailAndKeepsTheirData() {
        AppUser existing = users.save(new AppUser("ann@example.test", "ann@example.test", null, null, "x", Role.USER, true));

        AppUser resolved = identities.resolve(identity("sub-1", "Ann@Example.test", true, false));

        assertThat(resolved.getId()).isEqualTo(existing.getId());
        assertThat(users.findById(existing.getId()).orElseThrow().getExternalId()).isEqualTo("sub-1");
        assertThat(users.count()).isEqualTo(1);
    }

    @Test
    void aLinkedUserIsFoundBySubjectEvenIfTheEmailChanged() {
        AppUser existing = users.save(new AppUser("ann@example.test", "ann@example.test", null, null, "x", Role.USER, true));
        identities.resolve(identity("sub-1", "ann@example.test", true, false));

        AppUser again = identities.resolve(identity("sub-1", "ann.new@example.test", true, false));

        assertThat(again.getId()).isEqualTo(existing.getId());
        assertThat(users.count()).isEqualTo(1);
    }

    @Test
    void aNewPersonGetsANewUserWithARootPortfolio() {
        AppUser created = identities.resolve(identity("sub-2", "new@example.test", true, false));

        assertThat(created.getUsername()).isEqualTo("new@example.test");
        assertThat(created.getRole()).isEqualTo(Role.USER);
        assertThat(created.isActive()).isTrue();
        assertThat(portfolios.findAll()).hasSize(1);
    }

    @Test
    void anUnverifiedEmailIsNeverUsedToLinkOrCreate() {
        users.save(new AppUser("ann@example.test", "ann@example.test", null, null, "x", Role.USER, true));

        assertThatThrownBy(() -> identities.resolve(identity("sub-3", "ann@example.test", false, false)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(users.findByUsername("ann@example.test").orElseThrow().getExternalId()).isNull();
    }

    @Test
    void anEmailBelongingToADifferentLinkedAccountIsRejected() {
        identities.resolve(identity("sub-4", "ann@example.test", true, false));

        assertThatThrownBy(() -> identities.resolve(identity("sub-5", "ann@example.test", true, false)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void theRoleFollowsTheIdentityProviderOnEveryLogin() {
        identities.resolve(identity("sub-6", "boss@example.test", true, true));
        assertThat(users.findByUsername("boss@example.test").orElseThrow().getRole()).isEqualTo(Role.ADMIN);

        identities.resolve(identity("sub-6", "boss@example.test", true, false));
        assertThat(users.findByUsername("boss@example.test").orElseThrow().getRole()).isEqualTo(Role.USER);
    }
}
