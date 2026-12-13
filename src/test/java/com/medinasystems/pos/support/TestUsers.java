package com.medinasystems.pos.support;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.context.ApplicationContext;

import com.medinasystems.pos.security.application.AuthService;
import com.medinasystems.pos.security.application.UserService;

/**
 * Creates test users through the security services, the same way the user screens do: a new user gets an initial
 * password and, unless the test needs the pending change, changes it to {@link TestData#PASSWORD}.
 */
public final class TestUsers {

    /** Ids of the users created here, by username, so a test can refer to its users by name. */
    private static final Map<String, Long> IDS = new ConcurrentHashMap<>();

    private final UserService users;
    private final AuthService auth;

    private TestUsers(UserService users, AuthService auth) {
        this.users = users;
        this.auth = auth;
    }

    /** Uses the services of the given node (normally the central node, from where users replicate). */
    public static TestUsers of(ApplicationContext node) {
        return new TestUsers(node.getBean(UserService.class), node.getBean(AuthService.class));
    }

    /** An administrator who already changed the initial password, assigned to the given branches. */
    public String admin(Long... branchIds) {
        return create(List.of(TestData.ADMIN_ROLE), Set.of(branchIds), true);
    }

    /** A user with the given roles and branches, who already changed the initial password. */
    public String withRoles(Collection<String> roleCodes, Collection<Long> branchIds) {
        return create(roleCodes, branchIds, true);
    }

    /** A user with no role and no branch, who already changed the initial password. */
    public String plain() {
        return create(List.of(), List.of(), true);
    }

    /** A user who still has {@link TestData#INITIAL_PASSWORD}, so the password change is pending. */
    public String withPendingPassword() {
        return create(List.of(), List.of(), false);
    }

    /** Replaces the branches of an existing user. */
    public void assignBranches(String username, Collection<Long> branchIds) {
        users.replaceBranches(idOf(username), branchIds);
    }

    private String create(Collection<String> roleCodes, Collection<Long> branchIds, boolean changePassword) {
        String username = TestData.unique("user");
        long id = users.create(username, "Test User", null, null, roleCodes, TestData.INITIAL_PASSWORD).id();
        IDS.put(username, id);
        if (!branchIds.isEmpty()) {
            users.replaceBranches(id, branchIds);
        }
        if (changePassword) {
            auth.changePassword(username, TestData.INITIAL_PASSWORD, TestData.PASSWORD);
        }
        return username;
    }

    /** The id of a user this class created. */
    public long idOf(String username) {
        Long id = IDS.get(username);
        if (id == null) {
            throw new IllegalArgumentException("Not a user created by TestUsers: " + username);
        }
        return id;
    }
}
