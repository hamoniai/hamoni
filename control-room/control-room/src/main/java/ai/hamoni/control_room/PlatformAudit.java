/*
 * Hamoni: Cloud workflow platform
 * Copyright (C) 2026 Hamoni Limited
 *
 * Unless you have received this program directly from Hamoni Limited pursuant to
 * the terms of a commercial license agreement with Hamoni Limited, then this
 * program is licensed to you under the terms of version 3 of the GNU Affero
 * General Public License.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */
package ai.hamoni.control_room;

import io.quarkus.security.identity.SecurityIdentity;
import org.jboss.logging.Logger;
import org.jboss.logging.annotations.LogMessage;
import org.jboss.logging.annotations.Message;
import org.jboss.logging.annotations.MessageLogger;

import java.lang.invoke.MethodHandles;

/**
 * Interface for platform audit events.
 */
@MessageLogger(projectCode = "HA-CR-P")
@SuppressWarnings("doclint:missing")
public interface PlatformAudit {
    PlatformAudit AUDIT =
            Logger.getMessageLogger(
                    MethodHandles.lookup(), PlatformAudit.class, PlatformAudit.class.getPackageName());

    /*
     * Authentication/authorisation
     */
    // FIXME: don't want to pass the identity, can just pick that up from the underlying bean because the
    // CDI event sender will format and control the message before sending. The id should be a structured
    // part of the message.
    @LogMessage(level = Logger.Level.INFO)
    @Message(id = 100, format = Message.Format.MESSAGE_FORMAT, value = "Authentication success: {0}")
    void loginSuccess(SecurityIdentity securityIdentity);
}
