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

package org.keycloak.models.session;

import java.util.HashSet;

import org.keycloak.models.UserModel;
import org.keycloak.sessions.AuthenticationSessionModel;

/**
 * Backport of upstream commit af9472e7 ("Immutable user identity through the authentication flow",
 * CVE-2026-127227, CVE-2026-114461) to Keycloak 15.
 */
public final class AuthenticationSessionUtils {

    private AuthenticationSessionUtils() {
    }

    public static void validateUserChange(String selectedUserId, UserModel user) {
        String requestedUserId = user == null ? null : user.getId();
        boolean selectedUserChanges = selectedUserId != null && !selectedUserId.equals(requestedUserId);
        if (selectedUserChanges) {
            throw new IllegalStateException("The selected authentication session user cannot change without resetting authentication");
        }
    }

    public static void clearAuthenticationProgress(AuthenticationSessionModel authSession) {
        authSession.clearExecutionStatus();
        authSession.clearAuthNotes();
        authSession.clearUserSessionNotes();
        for (String requiredAction : new HashSet<>(authSession.getRequiredActions())) {
            authSession.removeRequiredAction(requiredAction);
        }
    }
}
