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

import ai.hamoni.common.core.PLATFORM_SCHEMA
import ai.hamoni.common.core.Relationship
import ai.hamoni.common.core.annotation.AccessScope
import ai.hamoni.common.core.annotation.AttributeScope
import ai.hamoni.common.core.annotation.PermissionScope
import ai.hamoni.common.core.data.HydrationSecurityLevel
import ai.hamoni.common.core.data.PermissibleEntity
import ai.hamoni.common.core.data.PermissibleRepo
import ai.hamoni.common.platform.serialization.UUIDSerializer
import io.quarkus.arc.ClientProxy
import io.quarkus.data.hibernate.RecordRepository
import io.smallrye.mutiny.Uni
import io.smallrye.mutiny.infrastructure.Infrastructure
import io.vertx.mutiny.core.Vertx
import jakarta.data.repository.First
import jakarta.data.repository.Query
import jakarta.persistence.AttributeOverride
import jakarta.persistence.CollectionTable
import jakarta.persistence.Column
import jakarta.persistence.ElementCollection
import jakarta.persistence.Embeddable
import jakarta.persistence.Entity
import jakarta.persistence.ForeignKey
import jakarta.persistence.Index
import jakarta.persistence.JoinColumn
import jakarta.persistence.Table
import jakarta.persistence.Transient
import jakarta.persistence.UniqueConstraint
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KeepGeneratedSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import org.hibernate.engine.jdbc.spi.JdbcServices
import org.hibernate.reactive.common.spi.Implementor
import org.hibernate.reactive.mutiny.Mutiny
import java.util.Objects
import java.util.UUID

/*
 * All frontend specific entities and data types (including any projections) for the platform schema go in here.
 * Entities and data types that are common to the frontend and backend should go into one of the common projects.
 */

/**
 * Entity for an authentication profile. In this table we keep an active/enabled status, however,
 * this is for globally blocking an authentication profile. This is because we always need to keep the
 * authentication profile header, for data integrity as there are links from the organisation schema tables.
 * The active flags allow us to clear the PII, but retain the database integrity.
 *
 * This is a special case because the hashCode and equals methods check for semantic equivalence rather than the
 * general object equivalence. This is because the issuer/issuerSubject act like a foreign key to and external
 * system.
 *
 * scope: global
 */
@Entity
@KeepGeneratedSerializer
@Serializable(with = AuthenticationProfileSerializer::class)
@Table(
    name = "authnprofile",
    comment = "Authentication profile",
    schema = PLATFORM_SCHEMA,
    indexes = [
        Index(
            name = "idx_authnprofile_id_issuer_issuersubject",
            columnList = "id, issuer, issuerSubject",
            unique = true
        ),
        Index(name = "idx_authnprofile_issuer_issuersubject", columnList = "issuer, issuerSubject", unique = true),
    ]
)
class AuthenticationProfile(
    @Column(name = "family_name", nullable = true, updatable = true, comment = "Family name")
    var familyName: String?,

    @Column(name = "given_name", nullable = true, updatable = true, comment = "Given name")
    var givenName: String?,

    @Column(name = "name", nullable = true, updatable = true, comment = "Display name")
    var name: String?,

    /**
     * We store the email address, but not the verified flag. Since the user can create custom identity providers,
     * then they can also control the email_verified flag. Therefore, we will do our best to verify the email
     * address. If we see problems, then we won't send email until we verify the email ourselves (or maybe trust
     * a few particular providers).
     */
    @field:AttributeScope(read = AccessScope.FULL)
    @Column(name = "email", nullable = true, updatable = true, unique = false, comment = "Email address")
    var email: String?,

    @field:AttributeScope(read = AccessScope.FULL, update = AccessScope.NEVER)
    @Column(name = "issuer", nullable = false, updatable = false, unique = false, comment = "OIDC issuer")
    var issuer: String,

    @field:AttributeScope(read = AccessScope.FULL, update = AccessScope.NEVER)
    @Column(
        name = "issuerSubject",
        nullable = false,
        updatable = false,
        unique = false,
        comment = "OIDC issuer subject"
    )
    var issuerSubject: String,

    /**
     * Not directly updatable so that an update of the object does not overwrite this value. Requires
     * full update permission to modify.
     */
    @field:AttributeScope(read = AccessScope.FULL, update = AccessScope.FULL)
    @Column(
        name = "enabled",
        nullable = false,
        updatable = false,
        unique = false,
        comment = "Enabled status (for banning users)"
    )
    var enabled: Boolean,

) : KeyedEntity(),
    PermissibleEntity {
    @field:AttributeScope(read = AccessScope.FULL)
    @CollectionTable(
        name = "authnprofile_organisations",
        schema = PLATFORM_SCHEMA,
        joinColumns = [JoinColumn(name = "authnprofile_id")],
        foreignKey = ForeignKey(name = "fk_authnprofile_organisations")
    )
    @ElementCollection
    @Serializable(with = AuthenticationProfileOrganisationsSerializer::class)
    var organisations: List<AuthenticationProfileOrganisation>? = null

    /**
     * The entity repository
     */
    internal interface Repo : RecordRepository.Reactive.CustomId<AuthenticationProfile, UUID>, PermissibleRepo {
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

                // caller is the current identity
                // Must allow access even if the default organisation is disabled, however in that case, only the
                // owner result is valid because the enhanced role comes from the organisation.
                relationshipSql = """
                    select
                        case max(case
                            when r.role = PFM_AUTHENTICATION_PROFILE_ADMIN and o.enabled = TRUE and
                                caller.enabled = TRUE then 2
                            when :objectId = :identityId then 1
                            else 0
                        end)
                            when 2 then ai.hamoni.common.core.Relationship.STEWARD
                            when 1 then ai.hamoni.common.core.Relationship.OWNER
                            else ai.hamoni.common.core.Relationship.NONE
                        end as relationship
                    from
                        Organisation o
                            left outer join o.roles r on r.holderId = :identityId and
                                                         r.holderType = INDIVIDUAL and
                                                         r.role = PFM_AUTHENTICATION_PROFILE_ADMIN
                            left outer join UserProfile caller on caller.id = :identityId
                    where
                        o.id = :defaultOrganisationId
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
         * A dynamically scoped find to support hydration
         */
        fun dynamicScopeFind(id: UUID, hydrate: Set<AuthenticationProfileHydration>): Uni<AuthenticationProfile> =
            session
                .onItem().transformToUni { session ->
                    session.createEntityGraph(AuthenticationProfile::class.java)
                        .apply {
                            val descriptor = kotlinx.serialization.serializer<AuthenticationProfileHydration>()
                                .descriptor
                            hydrate.forEach { h ->
                                this.addAttributeNode<Any>(descriptor.getElementName(h.ordinal))
                            }
                        }
                        .let { entityGraph ->
                            session.get(entityGraph, id)
                        }
                }

        /**
         * A standard user's relationship to the authentication profile. Both the self owner and the platform
         * administrator role are evaluated in the same aggregate query.
         *
         * *only called on the default organisation*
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
                        // Will fail if the default organisation is null, but that's okay because it is only used
                        // from compile time locations.
                        .setParameter("defaultOrganisationId", defaultOrganisationId!!)
                        .singleResult
                }
    }

    override fun hashCode(): Int = Objects.hash(issuer, issuerSubject)

    override fun equals(other: Any?): Boolean =
        other is AuthenticationProfile && issuer == other.issuer && issuerSubject == other.issuerSubject
}

/**
 * Custom serializer to filter out read-only/write-only fields.
 */
object AuthenticationProfileSerializer : ScopedFilteringSerializer<AuthenticationProfile>(
    AuthenticationProfile.generatedSerializer(),
    setOf("id", "created", "updated")
)

/**
 * Custom serializer for the organisations field
 */
object AuthenticationProfileOrganisationsSerializer :
    LazyAwareListSerializer<AuthenticationProfileOrganisation>(AuthenticationProfileOrganisation.serializer())

/**
 * Projection of authentication profile.
 *
 */
@Serializable
data class AuthenticationProfileHeader(
    @Serializable(with = UUIDSerializer::class) val id: UUID,
    val name: String?,
    val email: String?,
) {
    constructor(c: AuthenticationProfile) : this(c.id!!, c.name, c.email)
}

/**
 * hydration types for AuthenticationProfileService
 */
@Serializable
enum class AuthenticationProfileHydration(
    override val readRequiresFull: Boolean,
    override val updateRequiresFull: Boolean,
) : HydrationSecurityLevel {
    @SerialName("organisations")
    ORGANISATIONS(false, true),
}

/**
 * Entity for authentication profile organisations. These are the organisations that an authentication profile has
 * access to. It is updated behind the scenes by invites and authentication profile blocking. Note this is different to
 * the main organisations object which is used for managing tenants. This is an embedded collection and so prefixed
 * with the main table.
 *
 * The name is not stored. On retrieval, the organisation access is checked and if access is granted, the organisation
 * name is inserted. This is because the organisation name can change at any time.
 *
 * scope: global
 *
 */
@Embeddable
@Serializable
class AuthenticationProfileOrganisation(
    @Column(name = "id", nullable = false, updatable = false, comment = "The organisation identifier")
    @Serializable(with = UUIDSerializer::class)
    var id: UUID,
    @Transient
    var name: String,
) {
    override fun hashCode(): Int = Objects.hash(id)

    override fun equals(other: Any?): Boolean = other is AuthenticationProfileOrganisation && id == other.id
}

/**
 * The organisation identity provider index. This is because we need to backtrack from an identity provider
 * identifier to the organisation identity providers for full configuration. This has a by-product of making
 * identity provider ids unique across all organisations.
 *
 * This is a very special entity as it is a global index. Access to the index is managed under the Organisation
 * scope to updates (in sequence with the identity provider). There is no access for read because it is needed
 * in an unauthenticated request.
 */
@AttributeOverride(
    name = "id",
    column = Column(
        name = "identity_provider_id",
        updatable = false,
        nullable = false,
        unique = true,
        comment = "Identity Provider identifier"
    )
)
@Entity
@KeepGeneratedSerializer
@PermissionScope(Organisation::class)
@Serializable(with = IdentityProviderIndexSerializer::class)
@Table(
    name = "idpindex",
    comment = "Organisation Identity Provider index.",
    schema = PLATFORM_SCHEMA,
    indexes = [],
    uniqueConstraints = [
        UniqueConstraint(
            "uk_idpindex_identity_provider_id_organisation_id",
            ["identity_provider_id", "organisation_id"]
        )
    ]
)
class IdentityProviderIndex(
    @AttributeScope(read = AccessScope.FULL, update = AccessScope.NORMAL)
    @Column(
        name = "organisation_id",
        nullable = false,
        updatable = false,
        unique = false,
        comment = "Organisation identifier"
    )
    @Serializable(with = UUIDSerializer::class)
    var organisationId: UUID,
) : AutoKeyedEntity() {
    /**
     * The entity repository
     */
    internal interface Repo : RecordRepository.Reactive.CustomId<IdentityProviderIndex, UUID> {
        /**
         * Find an identity provider within the scope of one or more organisations.
         */
        @First
        @Query(
            """
            SELECT
                i
            FROM
                IdentityProviderIndex i
            WHERE
                i.id = :id
                AND i.organisationId in (:scope)
        """
        )
        fun findInScope(id: UUID, scope: Set<UUID>): Uni<IdentityProviderIndex>
    }

    override fun hashCode(): Int = Objects.hash(id)

    override fun equals(other: Any?): Boolean = other is IdentityProviderIndex && id == other.id
}

/**
 * Custom serializer to filter out read-only/write-only fields.
 */
object IdentityProviderIndexSerializer : ScopedFilteringSerializer<IdentityProviderIndex>(
    IdentityProviderIndex.generatedSerializer(),
    setOf("id", "created", "updated")
)
