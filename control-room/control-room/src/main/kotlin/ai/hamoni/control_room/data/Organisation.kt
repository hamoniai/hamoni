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
@file:OptIn(ExperimentalSerializationApi::class)

package ai.hamoni.control_room.data

import ai.hamoni.common.core.Relationship
import ai.hamoni.common.core.annotation.AccessScope
import ai.hamoni.common.core.annotation.AttributeScope
import ai.hamoni.common.core.annotation.PermissionScope
import ai.hamoni.common.core.data.HydrationSecurityLevel
import ai.hamoni.common.core.data.PermissibleEntity
import ai.hamoni.common.core.data.PermissibleRepo
import ai.hamoni.common.core.data.SettingsEntity
import ai.hamoni.common.core.data.SettingsHolderEntity
import ai.hamoni.common.core.exception.RepositoryValidationException
import ai.hamoni.common.core.exception.ServiceException
import ai.hamoni.common.core.shared.SettingKey
import ai.hamoni.common.platform.serialization.UUIDSerializer
import ai.hamoni.control_room.Role
import ai.hamoni.control_room.service.OrganisationService
import io.quarkus.arc.ClientProxy
import io.quarkus.data.hibernate.RecordRepository
import io.smallrye.mutiny.Uni
import io.smallrye.mutiny.infrastructure.Infrastructure
import io.vertx.mutiny.core.Vertx
import jakarta.data.repository.Query
import jakarta.persistence.AttributeConverter
import jakarta.persistence.CascadeType
import jakarta.persistence.CollectionTable
import jakarta.persistence.Column
import jakarta.persistence.Convert
import jakarta.persistence.Converter
import jakarta.persistence.ElementCollection
import jakarta.persistence.Embeddable
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.ForeignKey
import jakarta.persistence.JoinColumn
import jakarta.persistence.OneToMany
import jakarta.persistence.Table
import jakarta.persistence.Transient
import jakarta.persistence.Tuple
import jakarta.persistence.UniqueConstraint
import jakarta.persistence.query.NativeQuery
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.KeepGeneratedSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.serializer
import org.eclipse.microprofile.openapi.annotations.enums.SchemaType
import org.eclipse.microprofile.openapi.annotations.media.Schema
import org.hibernate.engine.jdbc.spi.JdbcServices
import org.hibernate.reactive.common.spi.Implementor
import org.hibernate.reactive.mutiny.Mutiny
import java.util.Objects
import java.util.UUID

/*
 * All frontend specific entities and data types (including any projections) for the organisation specific schema go in
 * here. Entities and data types that are common to the frontend and backend should go into one of the common projects.
 */

/**
 * An organisation.
 *
 * The configuration is held as element collections and is populated by the
 * organisation service's hydration options.
 *
 * TODO: holidays, SCIM
 *
 * scope: schema
 *
 */
@Entity
@KeepGeneratedSerializer
@Serializable(with = OrganisationSerializer::class)
@Table(name = "organisation", comment = "Organisations")
class Organisation(
    /**
     * The organisation name
     */
    @Column(name = "name", nullable = false, updatable = true, comment = "Organisation name")
    var name: String,

    /**
     * This is non-updatable so that general queries will not update it. There's a specific set of provisioning APIs
     * that will affect this. For general use, an organisation is enabled all the time it exists, but can be deleted.
     */
    @field:AttributeScope(read = AccessScope.NORMAL, update = AccessScope.FULL)
    @Column(name = "enabled", nullable = false, updatable = false, unique = false, comment = "Enabled status")
    var enabled: Boolean,
) : KeyedEntity(),
    PermissibleEntity,
    RoleEntity<OrganisationRole>,
    SettingsEntity<OrganisationSetting> {
    /**
     * The organisation's identity providers, populated when the
     * `identityProvider` hydration option is requested.
     */
    @AttributeScope(read = AccessScope.FULL)
    @OneToMany(cascade = [CascadeType.PERSIST, CascadeType.MERGE, CascadeType.REMOVE], orphanRemoval = true)
    @JoinColumn(name = "organisation_id", foreignKey = ForeignKey(name = "fk_organisation_identity_provider"))
    var identityProviders: MutableList<OrganisationIdentityProvider> = mutableListOf()

    /**
     * The organisation's role grants, populated when the `roles` hydration option is requested.
     *
     * The `fk_organisation_roles` foreign key deliberately does not cascade. No organisation-delete operation exists
     * yet; a future one must remove these role rows in the same transaction (spec §6.2.2).
     */
    @field:AttributeScope(read = AccessScope.FULL, update = AccessScope.NORMAL)
    @ElementCollection
    @CollectionTable(
        name = "organisation_role",
        joinColumns = [JoinColumn(name = "organisation_id")],
        foreignKey = ForeignKey(name = "fk_organisation_roles"),
        uniqueConstraints = [
            // The unique constraint creates the index. Its (organisation_id, holder_type, holder_id, role) order lets
            // the holder lookup (r.holderId/r.holderType with the joined organisation) use it, with role trailing the
            // in-list, while still enforcing uniqueness of the full grant tuple.
            UniqueConstraint(
                name = "uk_organisation_role",
                columnNames = ["organisation_id", "holder_type", "holder_id", "role"]
            )
        ]
    )
    override var roles: MutableList<OrganisationRole> = mutableListOf()

    /**
     * The organisation's settings, populated when the `settings`
     * hydration option is requested.
     */
    @ElementCollection
    @CollectionTable(
        name = "organisation_setting",
        joinColumns = [JoinColumn(name = "organisation_id")],
        foreignKey = ForeignKey(name = "fk_organisation_settings"),
        uniqueConstraints = [
            UniqueConstraint(name = "uk_organisation_setting", columnNames = ["organisation_id", "key"])
        ]
    )
    override var settings: MutableSet<OrganisationSetting> = mutableSetOf()

    /**
     * The entity repository
     */
    internal interface Repo :
        RecordRepository.Reactive.CustomId<Organisation, UUID>,
        PermissibleRepo {
        companion object {
            private lateinit var getSettingByKeySql: String
            private lateinit var getSettingsByKeysSql: String
            private lateinit var insertSettingSql: String
            private lateinit var insertRoleSql: String
            private lateinit var prerequisiteHoldersExistSql: String
            private lateinit var relationshipSql: String
            private lateinit var rolesSql: String

            /**
             * Prepare the runtime-generated repository queries.
             *
             * The dialect and identifier quoting are evaluated once, during startup, rather than for every query.
             * The queries are prepared against the stateless session so syntax and metamodel errors surface at
             * startup, not in a request.
             */
            fun registerQueries(sessionFactory: Mutiny.SessionFactory): Uni<Unit> {
                val actual = if (sessionFactory is ClientProxy) {
                    sessionFactory.arc_contextualInstance() as Mutiny.SessionFactory
                } else {
                    sessionFactory
                }
                val dialect = (actual as? Implementor)
                    ?.serviceRegistry?.getService(JdbcServices::class.java)
                    ?.dialect

                return if (null == dialect) {
                    Uni.createFrom().failure(IllegalStateException("dialect not found"))
                } else {
                    val openQuote = dialect.openQuote().toString()
                    val closeQuote = dialect.closeQuote().toString()

                    getSettingByKeySql = """
                        SELECT
                            s.value
                        FROM
                            Organisation o
                            JOIN o.settings s ON s.key = :key
                    """.trimIndent()

                    getSettingsByKeysSql = """
                        SELECT
                            s.key,
                            s.value
                        FROM
                            Organisation o
                            JOIN o.settings s ON s.key IN (:keys)
                    """.trimIndent()

                    insertSettingSql = """
                        INSERT INTO
                            {h-schema}${openQuote}organisation_setting$closeQuote(
                                ${openQuote}organisation_id$closeQuote,
                                ${openQuote}key$closeQuote,
                                ${openQuote}value$closeQuote,
                                ${openQuote}created$closeQuote,
                                ${openQuote}updated$closeQuote
                            )
                        VALUES(:organisationId, :key, :value, :created, :updated)
                    """.trimIndent()

                    insertRoleSql = """
                        INSERT INTO
                            {h-schema}${openQuote}organisation_role$closeQuote(
                                ${openQuote}organisation_id$closeQuote,
                                ${openQuote}role$closeQuote,
                                ${openQuote}holder_id$closeQuote,
                                ${openQuote}holder_type$closeQuote,
                                ${openQuote}created$closeQuote,
                                ${openQuote}updated$closeQuote
                            )
                        VALUES(:organisationId, :role, :holderId, :holderType, :created, :updated)
                    """.trimIndent()

                    // Boolean existence probe for the requested user holders. It returns a Boolean
                    // directly, so the count is never exposed to the caller. Existence only: the
                    // user profile's `enabled` state is deliberately not filtered.
                    // Placeholder: when the Team model and table exist, add the team existence
                    // condition (over Team's `id` column) as another AND in this CASE's WHEN clause
                    // so both holder types stay in one boolean validation.
                    prerequisiteHoldersExistSql = """
                        SELECT
                            COUNT(u.id) = :expectedUserCount
                        FROM
                            UserProfile u
                        WHERE
                            u.id IN (:userIds)
                    """.trimIndent()

                    // Relationship of the current identity to the organisation. The caller's profile and the
                    // organisation must be enabled; a disabled organisation resolves to NONE.
                    relationshipSql = """
                        select
                            case max(case
                                when r.role = ai.hamoni.control_room.Role.PFM_ORGANISATION_PROVISIONING
                                    and o.id = :defaultOrganisationId then 3
                                when r.role = ai.hamoni.control_room.Role.ORG_ORGANISATION_OWNER then 2
                                else 1
                            end)
                                when 3 then ai.hamoni.common.core.Relationship.STEWARD
                                when 2 then ai.hamoni.common.core.Relationship.OWNER
                                when 1 then ai.hamoni.common.core.Relationship.AFFILIATED
                                else ai.hamoni.common.core.Relationship.NONE
                            end as relationship
                        from Organisation o
                            left outer join o.roles r
                                on r.holderId = :identityId
                                    and r.holderType = ai.hamoni.control_room.data.RoleHolderType.INDIVIDUAL
                                    and r.role in (
                                        ai.hamoni.control_room.Role.PFM_ORGANISATION_PROVISIONING,
                                        ai.hamoni.control_room.Role.ORG_ORGANISATION_OWNER
                                    )
                            cross join UserProfile u
                        where
                            o.enabled = true and o.id = :objectId
                            and u.id = :identityId
                            and u.enabled = true
                    """.trimIndent()

                    rolesSql = """
                        select distinct
                            case
                                when r.role is null then ai.hamoni.control_room.Role.ORG_ORGANISATION_MEMBER
                                else r.role
                            end as role
                        from Organisation o
                            left outer join o.roles r
                                on r.holderId = :identityId
                                    and r.holderType = ai.hamoni.control_room.data.RoleHolderType.INDIVIDUAL
                                    and (
                                        r.role in (
                                            ai.hamoni.control_room.Role.ORG_ORGANISATION_OWNER,
                                            ai.hamoni.control_room.Role.ORG_USER_ADMIN
                                        )
                                        or (
                                            o.id = :defaultOrganisationId
                                            and r.role in (
                                                ai.hamoni.control_room.Role.PFM_ORGANISATION_PROVISIONING,
                                                ai.hamoni.control_room.Role.PFM_AUTHENTICATION_PROFILE_ADMIN
                                            )
                                        )
                                    )
                            join UserProfile caller
                                on caller.id = :identityId
                                    and caller.enabled = true
                        where
                            o.enabled = true
                    """.trimIndent()

                    actual.withStatelessSession { session ->
                        val eventLoopContext = Vertx.currentContext()
                        Uni.createFrom()
                            .item {
                                session.createSelectionQuery(getSettingByKeySql, String::class.java)
                                session.createSelectionQuery(getSettingsByKeysSql, Tuple::class.java)
                                session.createNativeMutationQuery(insertSettingSql)
                                session.createNativeMutationQuery(insertRoleSql)
                                session.createSelectionQuery(
                                    prerequisiteHoldersExistSql,
                                    Boolean::class.javaObjectType
                                )
                                session.createSelectionQuery(relationshipSql, Relationship::class.java)
                                session.createSelectionQuery(rolesSql, Role::class.java)
                                Unit
                            }
                            .runSubscriptionOn(Infrastructure.getDefaultWorkerPool())
                            .emitOn { command -> eventLoopContext.runOnContext { command.run() } }
                    }
                }
            }
        }

        /**
         * Do not use. Only invoke through [getOrganisationState]
         *
         * Check if an organisation schema exists. Need to pass the organisation identifier here because it works
         * outside of the SQL replacement, and even if it did not, the value would not be quoted.
         *
         * The following code isn't strictly true, it could be possible for schema/catalog to exist but having no
         * tables, in which case, the query would return false. It's not possible to solve this with a native query
         * because of the INFORMATION_SCHEMA differences between databases. However, the only place that cares about
         * the difference it the organisation initialiser, which will just use Flyway to create an already existing
         * schema.
         */
        @NativeQuery(
            """
            SELECT
                CASE
                    WHEN COUNT(*) > 0 THEN TRUE
                    ELSE FALSE
                END AS status
            FROM
                INFORMATION_SCHEMA.TABLES
            WHERE
                (LOWER(TABLE_CATALOG) = CAST(:id AS VARCHAR(50)) OR LOWER(TABLE_SCHEMA) = CAST(:id AS VARCHAR(50))) AND
                LOWER(TABLE_NAME) = 'organisation'
        """
        )
        fun checkOrganisationSchemaExists(id: UUID): Uni<Boolean>

        /**
         * Validate every supplied organisation-role holder prerequisite exists.
         *
         * Individual holder identifiers must identify an existing [UserProfile] row in the current
         * organisation schema, regardless of whether it is enabled. The identifiers are supplied as
         * sets, so duplicates are removed by the caller. Team holders cannot be validated while no
         * Team model exists, so any supplied team identifier fails validation.
         *
         * @return a successful `Uni<Unit>` when every supplied holder prerequisite exists, otherwise
         * a failed `Uni` with a [ServiceException]
         */
        fun createValidatePrerequisiteUsersAndTeams(userIds: Set<UUID>, teamIds: Set<UUID>): Uni<Unit> =
            when {
                // Placeholder: until the Team model and table exist, no team holder prerequisite
                // can be satisfied. Add the Team existence check to prerequisiteHoldersExistSql
                // when it exists and remove this short-circuit.
                teamIds.isNotEmpty() -> Uni.createFrom().failure(
                    RepositoryValidationException(
                        ::createValidatePrerequisiteUsersAndTeams,
                        "One or more supplied organisation role holders do not exist",
                    ),
                )

                userIds.isEmpty() -> Uni.createFrom().item(Unit)

                else ->
                    session
                        .onItem().transformToUni { session ->
                            session
                                .createSelectionQuery(
                                    prerequisiteHoldersExistSql,
                                    Boolean::class.javaObjectType
                                )
                                .setParameter("userIds", userIds)
                                .setParameter("expectedUserCount", userIds.size.toLong())
                                .singleResult
                        }
                        .onItem().transformToUni { holdersExist ->
                            if (holdersExist) {
                                Uni.createFrom().item(Unit)
                            } else {
                                Uni.createFrom().failure(
                                    RepositoryValidationException(
                                        ::createValidatePrerequisiteUsersAndTeams,
                                        "One or more supplied organisation role holders do not exist",
                                    ),
                                )
                            }
                        }
            }

        /**
         * A dynamically scoped find to support hydration
         */
        fun dynamicScopeFind(id: UUID, hydrate: Set<OrganisationHydration>): Uni<Organisation> =
            session
                .onItem().transformToUni { session ->
                    session.createEntityGraph(Organisation::class.java)
                        .apply {
                            val descriptor = serializer<OrganisationHydration>().descriptor
                            hydrate.forEach { h ->
                                this.addAttributeNode<Any>(descriptor.getElementName(h.ordinal))
                            }
                        }
                        .let { entityGraph ->
                            session.get(entityGraph, id)
                        }
                }

        /**
         *
         * Do not use. Only invoke through [getOrganisationState]
         *
         * Get the state of the organisation in the **current tenant** schema.
         *
         * This is deliberately not filtered by an organisation identifier. The tenant schema is the
         * isolation boundary and must hold exactly one `organisation` row: no row is
         * [OrganisationState.NOT_INITIALISED], one row is [OrganisationState.ACTIVE] or
         * [OrganisationState.DISABLED] according to `enabled`, and more than one row is
         * [OrganisationState.ERROR]. A filter would select one row and hide that corruption, so it must
         * not be added.
         */
        @Query(
            """
            SELECT
                CASE
                    WHEN COUNT(*) = 0 THEN ai.hamoni.control_room.data.OrganisationState.NOT_INITIALISED
                    WHEN COUNT(*) = 1 AND o.enabled = TRUE THEN ai.hamoni.control_room.data.OrganisationState.ACTIVE
                    WHEN COUNT(*) = 1 AND o.enabled = FALSE THEN ai.hamoni.control_room.data.OrganisationState.DISABLED
                    ELSE ai.hamoni.control_room.data.OrganisationState.ERROR
                END as organisationState
            FROM
                Organisation o
        """
        )
        fun getExistingOrganisationState(): Uni<OrganisationState>

        /**
         * The consolidated state for [id].
         *
         * [id] is used only as a value for the schema-existence probe; the state row is read from the
         * current tenant, so [id] must be the current tenant. The organisation identifier is never used
         * as a schema or an SQL identifier.
         */
        fun getOrganisationState(id: UUID): Uni<OrganisationState> =
            checkOrganisationSchemaExists(id)
                .onItem().transformToUni { result ->
                    if (result) {
                        getExistingOrganisationState()
                    } else {
                        Uni.createFrom().item(OrganisationState.NOT_CREATED)
                    }
                }

        /**
         * Get a specific setting (always returned as a string from here)
         */
        fun getSetting(key: OrganisationSettingKey<out Any>): Uni<String> =
            session
                .onItem().transformToUni { session ->
                    session
                        .createSelectionQuery(getSettingByKeySql, String::class.java)
                        .setParameter("key", key)
                        .singleResult
                }

        /**
         * Get a set of settings
         */
        fun getSettings(keys: Set<OrganisationSettingKey<out Any>>): Uni<List<Tuple>> =
            session
                .onItem().transformToUni { session ->
                    session
                        .createSelectionQuery(getSettingsByKeysSql, Tuple::class.java)
                        .setParameter("keys", keys)
                        .resultList
                }

        /**
         * The held role rows for [identityId], including the no-role member sentinel.
         *
         * `PFM_*` rows are returned only from the default organisation; team-held rows are excluded.
         */
        fun getRolesHeld(identityId: UUID, defaultOrganisationId: UUID): Uni<List<Role>> =
            session
                .onItem().transformToUni { session ->
                    session
                        .createSelectionQuery(rolesSql, Role::class.java)
                        .setParameter("identityId", identityId)
                        .setParameter("defaultOrganisationId", defaultOrganisationId)
                        .resultList
                }

        /**
         * Blind insert of a setting. Caller needs to ensure it does not exist. The SQL is built once at startup;
         * this method only binds the values and executes the native mutation.
         */
        fun insertSetting(organisationId: UUID, setting: OrganisationSetting): Uni<Int> =
            session
                .onItem().transformToUni { session ->
                    session
                        .createNativeMutationQuery(insertSettingSql)
                        .setParameter("organisationId", organisationId)
                        .setParameter("key", setting.key.code)
                        .setParameter("value", setting.value)
                        .setParameter("created", setting.created)
                        .setParameter("updated", setting.updated)
                        .executeUpdate()
                }

        /**
         * Blind insert of a role grant. Caller needs to ensure it does not exist. The SQL is built once at startup;
         * this method only binds the values and executes the native mutation.
         */
        fun insertRole(organisationId: UUID, role: OrganisationRole): Uni<Int> =
            session
                .onItem().transformToUni { session ->
                    session
                        .createNativeMutationQuery(insertRoleSql)
                        .setParameter("organisationId", organisationId)
                        .setParameter("role", role.role.name)
                        .setParameter("holderId", role.holderId)
                        .setParameter("holderType", role.holderType.name)
                        .setParameter("created", role.created)
                        .setParameter("updated", role.updated)
                        .executeUpdate()
                }

        /**
         * A standard user's relationship to the organisation [objectId] in the current organisation schema. A
         * disabled organisation resolves to [Relationship.NONE].
         *
         * [objectId] is matched to the organisation identifier, [identityId] is the caller's authentication
         * profile identifier, and [defaultOrganisationId] identifies the default organisation; a null value binds
         * SQL NULL, so the default-organisation condition is false.
         */
        override fun evaluateRelationship(
            objectId: UUID?,
            identityId: UUID,
            defaultOrganisationId: UUID?,
        ): Uni<Relationship> =
            session
                .onItem().transformToUni { session ->
                    session
                        .createSelectionQuery(relationshipSql, Relationship::class.java)
                        .setParameter("objectId", objectId)
                        .setParameter("identityId", identityId)
                        .setParameter("defaultOrganisationId", defaultOrganisationId)
                        .singleResult
                }
    }

    /**
     * Compare organisations by their technical identifier, never by the display
     * name (CODING-STANDARDS §9).
     */
    override fun equals(other: Any?): Boolean = other is Organisation && id == other.id

    /**
     * Hash the technical identifier (CODING-STANDARDS §9).
     */
    override fun hashCode(): Int = Objects.hash(id)
}

/**
 * Custom serializer to filter out read-only/write-only fields.
 */
object OrganisationSerializer : ScopedFilteringSerializer<Organisation>(
    Organisation.generatedSerializer(),
    setOf("id", "created", "updated")
)

/**
 * A projection of [Organisation] for a list.
 *
 * The header is the identity of an organisation only; it grows into a genuine
 * projection as the organisation gains fields a list does not need.
 */
@Serializable
data class OrganisationHeader(
    @Serializable(with = UUIDSerializer::class)
    val id: UUID,

    val name: String,
) {
    constructor(organisation: Organisation) : this(organisation.id!!, organisation.name)
}

/**
 * A persistent role grant held on an object in its role collection.
 *
 * An element-collection row has no technical identifier. The grant tuple (`role`, `holderId`, `holderType`) is the
 * compound business key and identity used for equality and hash code (CODING-STANDARDS §9).
 */
@Embeddable
@PermissionScope(Organisation::class)
@Serializable
class OrganisationRole(
    /**
     * The granted role, stored by enum name.
     */
    @field:AttributeScope(read = AccessScope.NORMAL, update = AccessScope.NEVER)
    @field:Column(name = "role", nullable = false, updatable = false, comment = "Role")
    @field:Enumerated(EnumType.STRING)
    override var role: Role,

    /**
     * The individual identity identifier or the delegate team identifier.
     */
    @field:AttributeScope(read = AccessScope.NORMAL, update = AccessScope.NEVER)
    @field:Column(name = "holder_id", nullable = false, updatable = false, comment = "Role holder identifier")
    @Serializable(with = UUIDSerializer::class)
    override var holderId: UUID,

    /**
     * Whether the holder is an individual or a delegate team.
     */
    @field:AttributeScope(read = AccessScope.NORMAL, update = AccessScope.NEVER)
    @field:Column(name = "holder_type", nullable = false, updatable = false, comment = "Role holder type")
    @field:Enumerated(EnumType.STRING)
    override var holderType: RoleHolderType,
) : CommonCollection(),
    RoleHolderEntity {

    override fun equals(other: Any?): Boolean =
        other is OrganisationRole &&
            role == other.role &&
            holderId == other.holderId &&
            holderType == other.holderType

    override fun hashCode(): Int = Objects.hash(role, holderId, holderType)
}

/**
 * The related data [OrganisationService] can attach to an organisation.
 */
@Schema(enumeration = ["settings", "identityProviders", "roles"])
@Serializable
enum class OrganisationHydration(override val readRequiresFull: Boolean, override val updateRequiresFull: Boolean) :
    HydrationSecurityLevel {
    @SerialName("identityProviders")
    IDENTITY_PROVIDERS(true, false),

    @SerialName("roles")
    ROLES(true, false),

    @SerialName("settings")
    SETTINGS(true, false),
}

/**
 * The identity providers an organisation has enabled for sign-in.
 *
 * This is a separate entity, but managed under the organisation scope. It requires full read and update permission.
 *
 * scope: platform
 *
 */
@Entity
@KeepGeneratedSerializer
@PermissionScope(Organisation::class)
@Serializable(with = OrganisationIdentityProviderSerializer::class)
@Table(name = "organisation_identity_provider", comment = "Organisation identify providers (OIDC)")
class OrganisationIdentityProvider(
    /**
     * Security note: the name appears on the login page, do not choose names that are identifying. It will be shown as
     * "continue with <name>".
     */
    @field:AttributeScope(read = AccessScope.NORMAL, update = AccessScope.NORMAL)
    @Column(
        name = "name",
        nullable = false,
        updatable = true,
        unique = true,
        comment = "The display name for the OIDC provider"
    )
    var name: String,

    @field:AttributeScope(read = AccessScope.NORMAL, update = AccessScope.NORMAL)
    @Column(name = "url", nullable = false, updatable = true, unique = true, comment = "URL for the OIDC provider")
    var url: String,

    // A client id is scoped to its issuer, so it is not unique across identity providers. The issuer URL identifies
    // the provider (ADR-0055); the client id is an attribute of that provider.
    @field:AttributeScope(read = AccessScope.FULL, update = AccessScope.NORMAL)
    @Column(name = "client_id", nullable = false, updatable = true, unique = false, comment = "The client id")
    var clientId: String,

    /**
     * On write, this value is stored or updated in the credential store. It is not available by read.
     */
    @field:AttributeScope(read = AccessScope.NEVER, update = AccessScope.NORMAL)
    @param:Schema(writeOnly = true)
    @field:Transient
    var clientSecret: String? = null,

    /**
     * True if this identity provider is enabled.
     */
    @field:AttributeScope(read = AccessScope.NORMAL, update = AccessScope.NORMAL)
    @Column(name = "enabled", nullable = false, updatable = true, unique = false, comment = "Enabled status")
    var enabled: Boolean,

    /**
     * Display order of the identity providers.
     */
    @field:AttributeScope(read = AccessScope.NORMAL, update = AccessScope.NORMAL)
    @Column(name = "order", nullable = false, updatable = true, unique = true, comment = "Display order")
    var order: Int,
) : KeyedEntity() {

    /**
     * The entity repository
     */
    internal interface Repo : RecordRepository.Reactive.CustomId<OrganisationIdentityProvider, UUID>

    override fun hashCode(): Int = Objects.hash(id)

    override fun equals(other: Any?): Boolean = other is OrganisationIdentityProvider && id == other.id
}

/**
 * Custom serializer to filter out read-only/write-only fields.
 */
object OrganisationIdentityProviderSerializer : ScopedFilteringSerializer<OrganisationIdentityProvider>(
    OrganisationIdentityProvider.generatedSerializer(),
    setOf("id", "created", "updated"),
    writeOnlyFields = setOf("clientSecret")
)

/**
 * A projection of [OrganisationIdentityProvider] for a list.
 *
 * The header is the identity of an organisation only; it grows into a genuine
 * projection as the organisation gains fields a list does not need.
 *
 * WARNING: this object is available unauthenticated.
 */
@Serializable
data class OrganisationIdentityProviderHeader(
    @Serializable(with = UUIDSerializer::class)
    val id: UUID,
    val name: String,
) {
    constructor(
        organisationIdentityProvider: OrganisationIdentityProvider,
    ) : this(organisationIdentityProvider.id!!, organisationIdentityProvider.name)
}

/**
 * A projection of [OrganisationIdentityProvider] for public use. This is a special case
 *
 * WARNING: this object is available unauthenticated.
 */
@Serializable
data class OrganisationIdentityProviderHeaderWithDisplayPreference(
    @Serializable(with = UUIDSerializer::class)
    val id: UUID,
    val name: String,
    /**
     * If true, indicates that this provider is from the default organisation.
     */
    val default: Boolean,
    /**
     * If true, this should be highlighted
     */
    val highlighted: Boolean,
) {
    constructor(
        organisationIdentityProvider: OrganisationIdentityProvider,
        default: Boolean = false,
        highlight: Boolean = false,
    ) : this(organisationIdentityProvider.id!!, organisationIdentityProvider.name, default, highlight)
}

/**
 * The settings that configure how an organisation works.
 *
 * This is an empty placeholder until the settings are modelled.
 *
 * scope: schema
 *
 */
@Embeddable
@Serializable
class OrganisationSetting(
    /**
     * The key for the key/value pair.
     */
    @field:Column(name = "key", nullable = false, updatable = false, unique = true, comment = "Settings key")
    @field:Convert(converter = OrganisationSettingKeyConverter::class)
    @field:Schema(
        implementation = String::class,
        type = SchemaType.STRING,
        enumeration = [
            "country",
            "language",
            "timezone",
            "includeDefaultAuthenticationMethods",
            "highlightFirstAuthenticationMethod",
        ]
    )
    override var key: OrganisationSettingKey<out Any>,

    /**
     * The key for the key/value pair.
     */
    @Column(name = "value", nullable = true, updatable = true, comment = "Settings value", columnDefinition = "TEXT")
    override var value: String,
) : CommonCollection(),
    SettingsHolderEntity<OrganisationSettingKey<out Any>> {

    override fun equals(other: Any?): Boolean = other is OrganisationSetting && key == other.key

    override fun hashCode(): Int = key.hashCode()
}

/**
 * A key in the [OrganisationSetting] table, together with its value type,
 * default and stored-text conversion.
 *
 * The key is invariant because settings are both read and written: [decode]
 * returns [T] and [encode] accepts [T].
 */
@Serializable(with = OrganisationSettingKeySerializer::class)
sealed class OrganisationSettingKey<T : Any>(override val code: String, override val default: T) : SettingKey<T> {
    /**
     * Decode the stored text representation.
     */
    abstract override fun decode(value: String): T

    /**
     * Encode the value to its stored text representation.
     */
    abstract override fun encode(value: T): String

    /**
     * Defines the calendar.
     */
    data object Country : OrganisationSettingKey<String>("country", "HK") {
        override fun decode(value: String): String = value

        override fun encode(value: String): String = value
    }

    /**
     * Defines the default application language.
     */
    data object Language : OrganisationSettingKey<String>("language", "en") {
        override fun decode(value: String): String = value

        override fun encode(value: String): String = value
    }

    /**
     * Defines the time zone as a BCP 47 `-tz-` key, for example `utc` for UTC
     * or `gbldn` for London. The key is stored as text; translating it to a
     * time zone is a separate concern.
     */
    data object Timezone : OrganisationSettingKey<String>("timezone", "utc") {
        override fun decode(value: String): String = value

        override fun encode(value: String): String = value
    }

    /**
     * Defines whether an organisation also uses the default organisation auth
     * methods in addition to its own.
     */
    data object IncludeDefaultAuthenticationMethods :
        OrganisationSettingKey<Boolean>("includeDefaultAuthenticationMethods", true) {
        override fun decode(value: String): Boolean = value.toBooleanStrict()

        override fun encode(value: Boolean): String = value.toString()
    }

    /**
     * Defines if the first method on the login page is highlighted. Only applies to identity providers in
     * the current organisation.
     *
     * We *DO NOT* reccomend enabling this in the default domain if multi-organisation is enabled. It creates
     * and information exposure that can expose the default organisation through enumeration.
     */
    data object HighlightFirstAuthenticationMethod :
        OrganisationSettingKey<Boolean>("highlightFirstAuthenticationMethod", true) {
        override fun decode(value: String): Boolean = value.toBooleanStrict()

        override fun encode(value: Boolean): String = value.toString()
    }

    companion object {
        /**
         * Resolve a persisted key code.
         */
        fun fromCode(code: String): OrganisationSettingKey<*> =
            when (code) {
                Country.code -> Country
                Language.code -> Language
                Timezone.code -> Timezone
                IncludeDefaultAuthenticationMethods.code -> IncludeDefaultAuthenticationMethods
                HighlightFirstAuthenticationMethod.code -> HighlightFirstAuthenticationMethod
                else -> throw IllegalArgumentException("Unknown organisation setting: $code")
            }
    }
}

/**
 * Serialises an [OrganisationSettingKey] as its stable code.
 *
 * The key is a closed hierarchy, so the code is the complete wire
 * representation. The entity's JPA converter uses the same code for storage.
 */
@Converter
class OrganisationSettingKeyConverter : AttributeConverter<OrganisationSettingKey<out Any>, String> {
    override fun convertToDatabaseColumn(attribute: OrganisationSettingKey<out Any>?): String? = attribute?.code

    override fun convertToEntityAttribute(dbData: String?): OrganisationSettingKey<out Any>? =
        dbData?.let { OrganisationSettingKey.fromCode(it) }
}

object OrganisationSettingKeySerializer : KSerializer<OrganisationSettingKey<out Any>> {
    override val descriptor =
        PrimitiveSerialDescriptor(OrganisationSettingKey::class.java.name, PrimitiveKind.STRING)

    override fun serialize(encoder: Encoder, value: OrganisationSettingKey<out Any>) {
        encoder.encodeString(value.code)
    }

    override fun deserialize(decoder: Decoder): OrganisationSettingKey<out Any> =
        OrganisationSettingKey.fromCode(decoder.decodeString())
}

/**
 * The organisation state
 */
@Schema(enumeration = ["not-created", "not-initialised", "active", "disabled", "error"])
@Serializable
enum class OrganisationState {
    /**
     * Organisation has not been created.
     */
    @SerialName("not-created")
    NOT_CREATED,

    /**
     * Organisation has not been initialised.
     */
    @SerialName("not-initialised")
    NOT_INITIALISED,

    /**
     * Organisation has been and appears in good order.
     */
    @SerialName("active")
    ACTIVE,

    /**
     * Organisation has been administratively disabled.
     */
    @SerialName("disabled")
    DISABLED,

    /**
     * Organisation is in error (corrupted data).
     */
    @SerialName("error")
    ERROR,
}

/**
 * The membership of an identity in an organisation, keyed by the identity identifier.
 *
 * The row's enabled state controls whether the identity belongs to the organisation. Provisioning and management of
 * the profile are out of scope for this feature; the entity exists as authorisation data.
 *
 * scope: schema
 */
@Entity
@Serializable
@Table(name = "user_profile", comment = "Organisation user profiles")
class UserProfile(
    /**
     * True if the identity is an enabled member of the organisation.
     */
    @field:AttributeScope(read = AccessScope.NORMAL, update = AccessScope.FULL)
    @Column(name = "enabled", nullable = false, updatable = false, unique = false, comment = "Enabled status")
    var enabled: Boolean,
) : KeyedEntity(),
    PermissibleEntity,
    SettingsEntity<UserProfileSetting> {
    /**
     * The profile's settings, populated when the profile settings are read.
     */
    @field:AttributeScope(read = AccessScope.FULL, update = AccessScope.NORMAL)
    @ElementCollection
    @CollectionTable(
        name = "user_profile_setting",
        joinColumns = [JoinColumn(name = "user_profile_id")],
        foreignKey = ForeignKey(name = "fk_user_profile_settings"),
        uniqueConstraints = [
            UniqueConstraint(name = "uk_user_profile_setting", columnNames = ["user_profile_id", "key"])
        ]
    )
    override var settings: MutableSet<UserProfileSetting> = mutableSetOf()

    /**
     * The entity repository
     */
    internal interface Repo :
        RecordRepository.Reactive.CustomId<UserProfile, UUID>,
        PermissibleRepo {
        /**
         * Workarounds for the buggy annotation processor
         */
        companion object {
            private lateinit var relationshipSql: String

            fun registerQueries(sessionFactory: Mutiny.SessionFactory): Uni<Unit> {
                val actual = if (sessionFactory is ClientProxy) {
                    sessionFactory.arc_contextualInstance() as Mutiny.SessionFactory
                } else {
                    sessionFactory
                }

                // Relationship of the current identity to the user profile. The caller's profile and the
                // organisation must be enabled; a disabled organisation resolves to NONE.
                relationshipSql = """
                    select
                        case max(case
                            when r.role in (
                                ai.hamoni.control_room.Role.ORG_ORGANISATION_OWNER,
                                ai.hamoni.control_room.Role.ORG_USER_ADMIN
                            ) then 3
                            when caller.id = :objectId then 2
                            when target.id is not null then 1
                            else 0
                        end)
                            when 3 then ai.hamoni.common.core.Relationship.STEWARD
                            when 2 then ai.hamoni.common.core.Relationship.OWNER
                            when 1 then ai.hamoni.common.core.Relationship.AFFILIATED
                            else ai.hamoni.common.core.Relationship.NONE
                        end as relationship
                    from Organisation o
                        left outer join o.roles r
                            on r.holderId = :identityId
                                and r.holderType = ai.hamoni.control_room.data.RoleHolderType.INDIVIDUAL
                                and r.role in (
                                    ai.hamoni.control_room.Role.ORG_ORGANISATION_OWNER,
                                    ai.hamoni.control_room.Role.ORG_USER_ADMIN
                                )
                        join UserProfile caller
                            on caller.id = :identityId
                                and caller.enabled = true
                        left outer join UserProfile target
                            on target.id = :objectId
                                and target.enabled = true
                    where
                        o.enabled = true
                """.trimIndent()

                return actual.withStatelessSession { session ->
                    val eventLoopContext = Vertx.currentContext()
                    Uni.createFrom()
                        .item {
                            session.createSelectionQuery(
                                relationshipSql,
                                Relationship::class.java
                            )
                            Unit
                        }
                        .runSubscriptionOn(Infrastructure.getDefaultWorkerPool())
                        .emitOn { command -> eventLoopContext.runOnContext { command.run() } }
                }
            }
        }

        /**
         * A standard user's relationship to the user profile in the current organisation. The default organisation
         * identifier is not referenced because the current tenant schema is the organisation.
         *
         */
        override fun evaluateRelationship(
            objectId: UUID?,
            identityId: UUID,
            defaultOrganisationId: UUID?,
        ): Uni<Relationship> =
            session
                .onItem().transformToUni { session ->
                    session
                        .createSelectionQuery(relationshipSql, Relationship::class.java)
                        .setParameter("objectId", objectId)
                        .setParameter("identityId", identityId)
                        .singleResult
                }
    }

    /**
     * Compare user profiles by their technical identifier, never by a display field
     * (CODING-STANDARDS §9).
     */
    override fun equals(other: Any?): Boolean = other is UserProfile && id == other.id

    /**
     * Hash the technical identifier (CODING-STANDARDS §9).
     */
    override fun hashCode(): Int = Objects.hash(id)
}

/**
 * A setting on a [UserProfile]. No concrete settings keys are defined yet.
 *
 * scope: schema
 */
@Embeddable
@Serializable
class UserProfileSetting(
    /**
     * The key for the key/value pair.
     */
    @field:Column(name = "key", nullable = false, updatable = false, comment = "Settings key")
    @field:Convert(converter = UserProfileSettingKeyConverter::class)
    @field:Schema(implementation = String::class, type = SchemaType.STRING)
    override var key: UserProfileSettingKey<out Any>,

    /**
     * The value for the key/value pair.
     */
    @Column(name = "value", nullable = true, updatable = true, comment = "Settings value", columnDefinition = "TEXT")
    override var value: String,
) : CommonCollection(),
    SettingsHolderEntity<UserProfileSettingKey<out Any>> {

    override fun equals(other: Any?): Boolean = other is UserProfileSetting && key == other.key

    override fun hashCode(): Int = key.hashCode()
}

/**
 * A key in the [UserProfileSetting] table. The hierarchy is empty; no user profile settings keys are defined yet.
 */
@Serializable(with = UserProfileSettingKeySerializer::class)
sealed class UserProfileSettingKey<T : Any>(override val code: String, override val default: T) : SettingKey<T> {
    /**
     * Decode the stored text representation.
     */
    abstract override fun decode(value: String): T

    /**
     * Encode the value to its stored text representation.
     */
    abstract override fun encode(value: T): String

    companion object {
        /**
         * Resolve a persisted key code. No user profile setting keys exist yet, so every code is rejected.
         */
        fun fromCode(code: String): UserProfileSettingKey<*> =
            throw IllegalArgumentException("Unknown user profile setting: $code")
    }
}

/**
 * Maps a [UserProfileSettingKey] to and from its stable code.
 */
@Converter
class UserProfileSettingKeyConverter : AttributeConverter<UserProfileSettingKey<out Any>, String> {
    override fun convertToDatabaseColumn(attribute: UserProfileSettingKey<out Any>?): String? = attribute?.code

    override fun convertToEntityAttribute(dbData: String?): UserProfileSettingKey<out Any>? =
        dbData?.let { UserProfileSettingKey.fromCode(it) }
}

/**
 * Serialises a [UserProfileSettingKey] as its stable code.
 */
object UserProfileSettingKeySerializer : KSerializer<UserProfileSettingKey<out Any>> {
    override val descriptor =
        PrimitiveSerialDescriptor(UserProfileSettingKey::class.java.name, PrimitiveKind.STRING)

    override fun serialize(encoder: Encoder, value: UserProfileSettingKey<out Any>) {
        encoder.encodeString(value.code)
    }

    override fun deserialize(decoder: Decoder): UserProfileSettingKey<out Any> =
        UserProfileSettingKey.fromCode(decoder.decodeString())
}
