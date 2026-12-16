package org.example.portfoliotracker.user;

import org.example.portfoliotracker.DatabaseTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;

import static org.assertj.core.api.Assertions.assertThat;

class UserControllerTest extends DatabaseTestSupport {

    @Autowired UserController controller;

    @Test
    void anAdministratorCanChangeAnotherUsersFlagsButNotTheirOwn() {
        var admin = users.save(new AppUser("boss", "boss@example.test", null, null, "x", Role.ADMIN, true));
        var other = newUser("other");
        var auth = new UsernamePasswordAuthenticationToken("boss", "n/a");

        var saved = controller.update(auth, other.getId(), new UserUpdateRequest(false, Role.ADMIN));
        assertThat(saved.active()).isFalse();
        assertThat(saved.role()).isEqualTo(Role.ADMIN);
        assertThat(users.findById(other.getId()).orElseThrow().isActive()).isFalse();

        assertRejected(() -> controller.update(auth, admin.getId(), new UserUpdateRequest(false, Role.ADMIN)), 400, "own");
        assertRejected(() -> controller.update(auth, admin.getId(), new UserUpdateRequest(true, Role.USER)), 400, "own");
        assertRejected(() -> controller.update(auth, 999999L, new UserUpdateRequest(true, Role.USER)), 404, "not found");
    }
}
