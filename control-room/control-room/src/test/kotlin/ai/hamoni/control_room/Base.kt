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
package ai.hamoni.control_room

import ai.hamoni.common.core.PLATFORM_SCHEMA
import ai.hamoni.control_room.ControlRoomTest.Companion.defaultOrganisationId
import io.quarkus.arc.Unremovable
import io.quarkus.hibernate.orm.PersistenceUnitExtension
import io.quarkus.hibernate.orm.runtime.tenant.TenantResolver
import io.quarkus.runtime.annotations.StaticInitSafe
import io.quarkus.security.identity.CurrentIdentityAssociation
import io.quarkus.security.identity.SecurityIdentity
import io.quarkus.security.runtime.QuarkusSecurityIdentity
import io.quarkus.test.Mock
import io.quarkus.test.junit.QuarkusTest
import io.quarkus.test.junit.QuarkusTestProfile
import io.quarkus.test.junit.TestProfile
import io.quarkus.test.security.TestSecurity
import io.quarkus.test.security.TestSecurityIdentityAugmentor
import io.quarkus.test.vertx.RunOnVertxContext
import io.quarkus.test.vertx.UniAsserter
import io.restassured.RestAssured
import io.restassured.config.EncoderConfig
import io.restassured.config.LogConfig
import io.restassured.filter.log.LogDetail
import io.smallrye.mutiny.Uni
import jakarta.annotation.Priority
import jakarta.enterprise.context.ApplicationScoped
import jakarta.enterprise.context.RequestScoped
import jakarta.enterprise.inject.Produces
import jakarta.inject.Inject
import jakarta.interceptor.Interceptor
import org.assertj.core.api.Assertions.assertThat
import org.eclipse.microprofile.config.spi.ConfigSource
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.nio.charset.StandardCharsets
import java.util.UUID
import javax.sql.DataSource

/*
 * Test support classes
 */

const val IDENTITY_ALTERNATE = "alternate"
const val IDENTITY_DEFAULT = "default"

/**
 * Base class for all control room tests.
 */
abstract class ControlRoomTest {
    companion object {
        // Default objects
        val defaultOrganisationUuid: UUID = UUID.randomUUID()
        val defaultOrganisationId: String = defaultOrganisationUuid.toString()

        val defaultIdentityUuid: UUID = UUID.randomUUID()
        val defaultIdentityId: String = defaultIdentityUuid.toString()

        // For cross organisation tests
        val alternateOrganisationUuid: UUID = UUID.randomUUID()
        val alternateOrganisationId: String = alternateOrganisationUuid.toString()

        val alternateIdentityUuid: UUID = UUID.randomUUID()
        val alternateIdentityId: String = alternateIdentityUuid.toString()
    }

    @Inject
    lateinit var dataSource: DataSource

    init {
        RestAssured.config = RestAssured.config()
            .encoderConfig(EncoderConfig.encoderConfig().defaultContentCharset(StandardCharsets.UTF_8))
            .logConfig(LogConfig.logConfig().enableLoggingOfRequestAndResponseIfValidationFails(LogDetail.ALL))
    }

    /**
     * Reset the organisation and platform data after each test. Run with the datasource because the
     * tables may not exist for tests that do not use [WithDatabaseProfile]; failures are ignored.
     */
    @BeforeEach
    fun resetDatabase() {
        resetData()
    }

    /**
     * Delete the per-organisation data and the identity-provider index. Uses the datasource rather than
     * Flyway because the schema and tables are already created by the test profile.
     */
    protected fun resetData() {
        val organisation = defaultOrganisationId
        listOf(
            "\"$organisation\".\"organisation_role\"",
            "\"$organisation\".\"organisation_identity_provider\"",
            "\"$organisation\".\"organisation_setting\"",
            "\"$organisation\".\"user_profile_setting\"",
            "\"$organisation\".\"user_profile\"",
            "\"$organisation\".\"organisation\"",
            "\"$PLATFORM_SCHEMA\".\"authnprofile_organisations\"",
            "\"$PLATFORM_SCHEMA\".\"authnprofile\"",
            "\"$PLATFORM_SCHEMA\".\"idpindex\"",
        ).forEach { table ->
            runCatching {
                dataSource.connection.use { connection ->
                    connection.createStatement().use { statement ->
                        statement.execute("DELETE FROM $table")
                    }
                }
            }
        }
    }
}

/**
 * Create a Hamoni security identity for a test.
 *
 * Use this with [TestSecurity]: [TestSecurity] on its own is an anonymous identity, while this
 * annotation creates a Hamoni user carrying the listed [roles]. The identity defaults to the
 * system user type; set [type] only when the test is about another [IdType].
 */
@Target(AnnotationTarget.CLASS, AnnotationTarget.FUNCTION)
@Retention(AnnotationRetention.RUNTIME)
annotation class TestSecurityRoles(vararg val roles: Role, val type: IdType = IdType.SYSTEM)

/**
 * A config source to se the default organisation id for each test run
 */
@StaticInitSafe
class DefaultOrganisationConfigSource : ConfigSource {
    private val values = mapOf(
        "hamoni.platform.default-organisation.id" to defaultOrganisationId,
        "hamoni.platform.default-organisation.config" to "testmode/organisation-init.json"
    )

    override fun getName(): String = this::class.simpleName!!
    override fun getOrdinal(): Int = 500
    override fun getPropertyNames(): Set<String?> = values.keys
    override fun getValue(propertyName: String?): String? = values[propertyName]
}

/**
 * Create security identities for the test cases
 */
@ApplicationScoped
@Priority(Interceptor.Priority.APPLICATION)
class ApplicationTestSecurityIdentityAugmentor : TestSecurityIdentityAugmentor {
    override fun augment(identity: SecurityIdentity, annotations: Array<out Annotation?>): SecurityIdentity =
        if (annotations.filterIsInstance<TestSecurityRoles>().count() > 0) {
            // [TestSecurity] on its own is anonymous; [TestSecurityRoles] upgrades it.
            val idAnnotation = annotations.filterIsInstance<TestSecurityRoles>().first()
            val builder =
                QuarkusSecurityIdentity.builder()
                    .setPrincipal { idAnnotation.type.name }
                    .addAttribute(ID_ATTRIBUTE_ID_TYPE, idAnnotation.type)
                    .setAnonymous(false)

            if (idAnnotation.type == IdType.SYSTEM) {
                builder.addRoles(identity.roles + getTestRoles(annotations))
                    .addAttribute(ID_ATTRIBUTE_ON_BEHALF_OF, identity.principal)
            } else {
                // Standard-user tests carry their caller identity through @TestSecurity(user = "<default|alternate>").
                when (identity.principal.name) {
                    IDENTITY_DEFAULT -> builder.addAttribute(ID_ATTRIBUTE_ID, ControlRoomTest.defaultIdentityUuid)

                    IDENTITY_ALTERNATE -> builder.addAttribute(ID_ATTRIBUTE_ID, ControlRoomTest.alternateIdentityUuid)

                    else -> throw IllegalStateException(
                        "A ${IdType.USER} test identity requires @TestSecurity(user = \"<default|alternate>\")"
                    )
                }
            }

            builder.build()
        } else if (identity.isAnonymous) {
            identity
        } else {
            // erase anything strange
            QuarkusSecurityIdentity.builder()
                .setPrincipal(identity.principal)
                .setAnonymous(true)
                .build()
        }

    /**
     * Get the roles annotated on a test.
     */
    private fun getTestRoles(annotations: Array<out Annotation?>): Set<String> =
        annotations.filterIsInstance<TestSecurityRoles>()
            .flatMap { it.roles.toList() }
            .map { it.name }
            .toSet()
}

/**
 * The organisation used by [WithDatabaseProfile]. It defaults to the default organisation; tests that
 * need an isolated organisation schema set this before the call and reset it afterwards.
 */
object TestTenant {
    @Volatile
    var id: String = ControlRoomTest.defaultOrganisationId
}

/**
 * A test profile for a test that needs data
 */
class WithDatabaseProfile : QuarkusTestProfile {
    override fun getConfigOverrides(): Map<String, String> =
        mapOf(
            "quarkus.flyway.enabled" to "true",
            "quarkus.hibernate-orm.log.bind-parameters" to "true",
            "quarkus.hibernate-orm.log.sql" to "true",
            "quarkus.log.category.\"org.hibernate.SQL\".level" to "DEBUG",
            "quarkus.log.min-level" to "TRACE"
        )

    /**
     * Change from the default to force the CDI container to restart.
     */
    override fun getConfigProfile(): String = "test,withdata"

    /**
     * Make sure the tenant resolver is forced to the default organisation id. This can be overridden in tests
     * to test the security cases.
     */
    @Mock
    @PersistenceUnitExtension
    @Produces
    @RequestScoped
    @Unremovable
    fun produceTenantResolver(): TenantResolver =
        object : TenantResolver {
            override fun getDefaultTenantId(): String = throw IllegalStateException("Default should never be called")
            override fun resolveTenantId(): String = TestTenant.id
            override fun isRoot(tenantId: String?): Boolean = tenantId == PLATFORM_SCHEMA
        }
}

/**
 * Showcase test. This is an example test to demonstrate the structure for all tests. If not using real data, then
 * remove the `@TestProfile` annotation.
 */
@QuarkusTest
@TestProfile(WithDatabaseProfile::class)
class ShowcaseTest : ControlRoomTest() {
    @Inject
    lateinit var currentIdentityAssociation: CurrentIdentityAssociation

    @DisplayName("<method>>/<state or condition>: description")
    @RunOnVertxContext
    @Test
    @TestSecurity // anonymous; add @TestSecurityRoles for a Hamoni user
    @TestSecurityRoles(Role.PFM_ORGANISATION_PROVISIONING)
    fun showcaseTest(asserter: UniAsserter) {
        // Given

        // When
        val supplier = {
            Uni.createFrom().item(Unit)
        }

        // Then
        asserter.assertThat(supplier) {
            assertThat(it).isNotNull
        }
    }
}
