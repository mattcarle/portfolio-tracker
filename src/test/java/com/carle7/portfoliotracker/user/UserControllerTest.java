package com.carle7.portfoliotracker.user;

import com.carle7.portfoliotracker.DatabaseTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;

import static org.assertj.core.api.Assertions.assertThat;

class UserControllerTest extends DatabaseTestSupport {

    @Autowired UserController controller;

    @Test
    void anAdministratorCanDeactivateAnotherUserButNotThemselves() {
        var admin = users.save(new AppUser("boss", "boss@example.test", null, null, "x", Role.ADMIN, true));
        var other = newUser("other");
        var auth = new UsernamePasswordAuthenticationToken("boss", "n/a");

        var saved = controller.update(auth, other.getId(), new UserUpdateRequest(false));
        assertThat(saved.active()).isFalse();
        assertThat(users.findById(other.getId()).orElseThrow().isActive()).isFalse();

        assertRejected(() -> controller.update(auth, admin.getId(), new UserUpdateRequest(false)), 400, "own");
        assertRejected(() -> controller.update(auth, 999999L, new UserUpdateRequest(true)), 404, "not found");
    }
}
