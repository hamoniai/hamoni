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

package ai.hamoni.control_room.resource

import ai.hamoni.common.core.APPLICATION_JSON_UTF8
import ai.hamoni.control_room.data.Organisation
import ai.hamoni.control_room.service.ConfigurationService
import io.quarkus.arc.profile.IfBuildProfile
import io.quarkus.hibernate.reactive.panache.common.runtime.SessionOperations
import io.smallrye.mutiny.Uni
import jakarta.enterprise.context.ApplicationScoped
import jakarta.inject.Inject
import jakarta.ws.rs.GET
import jakarta.ws.rs.Path
import jakarta.ws.rs.Produces
import org.eclipse.microprofile.config.ConfigProvider
import org.jboss.resteasy.reactive.RestResponse
import kotlin.jvm.optionals.getOrNull

/**
 * This is a special set of resources which are used for testing. These will not appear in production.
 * This is required to bootstrap integration tests. These bypass the service layer intentionally to skip security
 * and avoid creating a test service support.
 *
 * Needs to be in here to be in the Quarkus Dev scope
 */
@ApplicationScoped
@IfBuildProfile(anyOf = ["dev", "test"])
@Path("/test")
class TestResources @Inject internal constructor(
    private val configurationService: ConfigurationService,
    private val organisationRepository: Organisation.Repo
) {

    /**
     * Get a list of organisations configured. The first is the default.
     */
    @GET
    @Path("/organisations")
    @Produces(APPLICATION_JSON_UTF8)
    fun getOrganisations(): Uni<RestResponse<List<String>>> =
        SessionOperations.withStatelessSession {
            val defaultOrganisationId = configurationService.defaultOrganisationId.toString()

            organisationRepository.session
                .onItem().transformToUni { session ->
                    session.createNativeQuery(
                        """
                            SELECT
                                COALESCE(TABLE_SCHEMA, TABLE_CATALOG) as org_id
                            FROM
                                INFORMATION_SCHEMA.TABLES
                            WHERE
                                LOWER(TABLE_NAME) = 'organisation'
                        """,
                        String::class.java
                    )
                        .resultList
                        .onItem().transform { organisationIds ->
                            listOf(defaultOrganisationId) + organisationIds
                                .filter { id -> id != defaultOrganisationId }
                        }
                }
        }.onItem().transform { data ->
            RestResponse.ok(data)
        }

    @GET
    @Path("/configurationProperties")
    @Produces(APPLICATION_JSON_UTF8)
    fun getConfigurationProperties(): Uni<RestResponse<Map<String, String?>>> =
        Uni.createFrom()
            .item {
                ConfigProvider.getConfig().let { config ->
                    config.propertyNames
                        .associateWith { key ->
                            config.getOptionalValue(key, String::class.java).getOrNull()
                        }
                }
            }
            .onItem().transform { data ->
                RestResponse.ok(data)
            }
}
