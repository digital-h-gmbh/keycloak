/*
 * Copyright 2026 Red Hat, Inc. and/or its affiliates
 * and other contributors as indicated by the @author tags.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package org.keycloak.testsuite.model.session;

import org.junit.Assert;
import org.junit.Test;
import org.keycloak.models.ClientModel;
import org.keycloak.models.Constants;
import org.keycloak.models.KeycloakSession;
import org.keycloak.models.RealmModel;
import org.keycloak.models.UserModel;
import org.keycloak.models.sessions.infinispan.InfinispanAuthenticationSessionProviderFactory;
import org.keycloak.sessions.AuthenticationSessionModel;
import org.keycloak.sessions.AuthenticationSessionProvider;
import org.keycloak.sessions.RootAuthenticationSessionModel;
import org.keycloak.testsuite.model.KeycloakModelTest;
import org.keycloak.testsuite.model.RequireProvider;

import static org.keycloak.testsuite.model.session.UserSessionPersisterProviderTest.createClients;

/**
 * The user selected in an authentication session stays fixed until the authentication is reset
 * (backport of the upstream fix for CVE-2026-127227 / CVE-2026-114461).
 */
@RequireProvider(value = AuthenticationSessionProvider.class, only = InfinispanAuthenticationSessionProviderFactory.PROVIDER_ID)
public class AuthenticationSessionUserTest extends KeycloakModelTest {

    private String realmId;

    @Override
    public void createEnvironment(KeycloakSession s) {
        RealmModel realm = s.realms().createRealm("test");
        realm.setDefaultRole(s.roles().addRealmRole(realm, Constants.DEFAULT_ROLES_ROLE_PREFIX + "-" + realm.getName()));
        this.realmId = realm.getId();

        createClients(s, realm);
        s.users().addUser(realm, "attacker");
        s.users().addUser(realm, "victim");
    }

    @Override
    public void cleanEnvironment(KeycloakSession s) {
        s.realms().removeRealm(realmId);
    }

    @Test
    public void testSelectedUserCannotChange() {
        String[] ids = createAuthSessionWithUser("attacker");

        withRealm(realmId, (session, realm) -> {
            AuthenticationSessionModel authSession = getAuthSession(session, realm, ids);
            UserModel victim = session.users().getUserByUsername(realm, "victim");

            Assert.assertThrows(IllegalStateException.class, () -> authSession.setAuthenticatedUser(victim));
            Assert.assertThrows(IllegalStateException.class, () -> authSession.setAuthenticatedUser(null));

            // Selecting the same user again is allowed
            authSession.setAuthenticatedUser(session.users().getUserByUsername(realm, "attacker"));
            return null;
        });

        withRealm(realmId, (session, realm) -> {
            Assert.assertEquals("attacker", getAuthSession(session, realm, ids).getAuthenticatedUser().getUsername());
            return null;
        });
    }

    @Test
    public void testResetAuthenticationClearsUserAndProgress() {
        String[] ids = createAuthSessionWithUser("attacker");

        withRealm(realmId, (session, realm) -> {
            AuthenticationSessionModel authSession = getAuthSession(session, realm, ids);
            authSession.setAuthNote("PBL_AUTH_STATE.idp", "true");
            authSession.setUserSessionNote("user-session-note", "value");
            authSession.setExecutionStatus("execution", AuthenticationSessionModel.ExecutionStatus.SUCCESS);
            authSession.addRequiredAction(UserModel.RequiredAction.UPDATE_PASSWORD);
            authSession.setClientNote("client-note", "value");

            authSession.resetAuthentication();
            return null;
        });

        withRealm(realmId, (session, realm) -> {
            AuthenticationSessionModel authSession = getAuthSession(session, realm, ids);
            Assert.assertNull(authSession.getAuthenticatedUser());
            Assert.assertNull(authSession.getAuthNote("PBL_AUTH_STATE.idp"));
            Assert.assertTrue(authSession.getUserSessionNotes().isEmpty());
            Assert.assertTrue(authSession.getExecutionStatus().isEmpty());
            Assert.assertTrue(authSession.getRequiredActions().isEmpty());
            Assert.assertEquals("value", authSession.getClientNote("client-note"));

            // After the reset another user can be selected
            authSession.setAuthenticatedUser(session.users().getUserByUsername(realm, "victim"));
            return null;
        });

        withRealm(realmId, (session, realm) -> {
            Assert.assertEquals("victim", getAuthSession(session, realm, ids).getAuthenticatedUser().getUsername());
            return null;
        });
    }

    private String[] createAuthSessionWithUser(String username) {
        return withRealm(realmId, (session, realm) -> {
            ClientModel client = realm.getClientByClientId("test-app");
            RootAuthenticationSessionModel rootAuthSession = session.authenticationSessions().createRootAuthenticationSession(realm);
            AuthenticationSessionModel authSession = rootAuthSession.createAuthenticationSession(client);
            authSession.setAuthenticatedUser(session.users().getUserByUsername(realm, username));
            return new String[] { rootAuthSession.getId(), authSession.getTabId() };
        });
    }

    private AuthenticationSessionModel getAuthSession(KeycloakSession session, RealmModel realm, String[] ids) {
        ClientModel client = realm.getClientByClientId("test-app");
        RootAuthenticationSessionModel rootAuthSession = session.authenticationSessions().getRootAuthenticationSession(realm, ids[0]);
        return rootAuthSession.getAuthenticationSession(client, ids[1]);
    }
}
