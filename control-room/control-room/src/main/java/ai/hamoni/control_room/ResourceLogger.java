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

import java.lang.invoke.MethodHandles;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.UUID;
import org.flywaydb.core.api.FlywayException;
import org.jboss.logging.Logger;
import org.jboss.logging.annotations.Cause;
import org.jboss.logging.annotations.LogMessage;
import org.jboss.logging.annotations.Message;
import org.jboss.logging.annotations.MessageLogger;

/**
 * Must do this in Java as there is a bug in the annotation processor for JBoss Logging that detects NotNull annotations
 * and thinks they are not arguments.
 */
@MessageLogger(projectCode = "HA-CR")
@SuppressWarnings("doclint:missing")
public interface ResourceLogger {
    ResourceLogger LOGGER =
            Logger.getMessageLogger(
                    MethodHandles.lookup(), ResourceLogger.class, ResourceLogger.class.getPackageName());

    /*
     * Startup related errors
     */
    @LogMessage(level = Logger.Level.FATAL)
    @Message(id = 100, format = Message.Format.MESSAGE_FORMAT, value = "Failed to list schemas")
    void schemaQueryError(@Cause SQLException cause);

    @LogMessage(level = Logger.Level.FATAL)
    @Message(id = 101, format = Message.Format.MESSAGE_FORMAT, value = "Failed to migrate schema ''{0}''")
    void databaseMigrationError(String schema, @Cause FlywayException cause);

    @LogMessage(level = Logger.Level.INFO)
    @Message(id = 102, format = Message.Format.MESSAGE_FORMAT, value = "Started migration of schema ''{0}''")
    void databaseMigrationStart(String schema);

    @LogMessage(level = Logger.Level.INFO)
    @Message(id = 110, format = Message.Format.MESSAGE_FORMAT, value = "Organisation initialisation ''{0}'': {1}")
    void organisationInitialisationUpdate(UUID defaultOrganisationId, String message);

    @LogMessage(level = Logger.Level.FATAL)
    @Message(
            id = 111,
            format = Message.Format.MESSAGE_FORMAT,
            value = "Failed to initialise default organisation ''{0}'': {1}")
    void organisationInitialisationError(UUID defaultOrganisationId, String message, @Cause Throwable cause);

    /*
     * Security/authorisation exceptions - should also have an audit item
     */
    @LogMessage(level = Logger.Level.ERROR)
    @Message(
            id = 200,
            format = Message.Format.MESSAGE_FORMAT,
            value = "Authorisation error, user ''{0}'' attempted to access {1} ''{2}'': {3}")
    void authorisationError(UUID callerId, String objectType, UUID objectId, String message);

    @LogMessage(level = Logger.Level.WARN)
    @Message(
            id = 201,
            format = Message.Format.MESSAGE_FORMAT,
            value = "Error getting roles, user ''{0}'' attempted to get roles from organisation ''{1}'': {2}")
    void rolesError(UUID callerId, UUID objectId, String message);

    /*
     * Schema export commands
     */
    @LogMessage(level = Logger.Level.INFO)
    @Message(
            id = 300,
            format = Message.Format.MESSAGE_FORMAT,
            value = "Generated schema migration: {0}")
    void generatedSchemaMigration(Path path);

    @LogMessage(level = Logger.Level.INFO)
    @Message(
            id = 301,
            format = Message.Format.MESSAGE_FORMAT,
            value = "Generated JSON schema: {0}")
    void generatedJsonSchema(Path path);
}
