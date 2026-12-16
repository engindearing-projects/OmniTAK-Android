package soy.engindearing.omnitak.mobile.data

import kotlinx.serialization.Serializable

/*
 * A TAK Server mission (Data Sync) as OmniTAK reads it: the forms TAK Server's Marti API answers
 * with (MissionApi, Mission, MissionRole, MissionChange, MissionSubscription), and the notices it
 * sends on the CoT stream (DistributedSubscriptionManager.createMissionMessage), which
 * [MissionXml] reads.
 */

/**
 * The person's role in a mission, as TAK Server names it, with the permissions it carries. A
 * role the server names without its permissions gets TAK Server's own ones for that role.
 */
@Serializable
data class MissionRole(val type: String, val permissions: Set<String>) {
    val canRead: Boolean get() = READ in permissions
    /** Markers, shapes and files can be added to the mission, and taken out of it. */
    val canWrite: Boolean get() = WRITE in permissions
    val canDelete: Boolean get() = DELETE in permissions

    companion object {
        const val OWNER = "MISSION_OWNER"
        const val SUBSCRIBER = "MISSION_SUBSCRIBER"
        const val READ_ONLY = "MISSION_READONLY_SUBSCRIBER"

        const val READ = "MISSION_READ"
        const val WRITE = "MISSION_WRITE"
        const val DELETE = "MISSION_DELETE"
        const val SET_ROLE = "MISSION_SET_ROLE"
        const val SET_PASSWORD = "MISSION_SET_PASSWORD"
        const val UPDATE_GROUPS = "MISSION_UPDATE_GROUPS"
        const val MANAGE_FEEDS = "MISSION_MANAGE_FEEDS"
        const val MANAGE_LAYERS = "MISSION_MANAGE_LAYERS"

        /** TAK Server's permissions for each of its roles (its role_permission table). */
        private val DEFAULTS: Map<String, Set<String>> = mapOf(
            OWNER to setOf(READ, WRITE, DELETE, SET_ROLE, SET_PASSWORD, UPDATE_GROUPS, MANAGE_FEEDS, MANAGE_LAYERS),
            SUBSCRIBER to setOf(READ, WRITE),
            READ_ONLY to setOf(READ),
        )

        /**
         * The role [type] with [permissions], or with TAK Server's own ones for [type] when none
         * are given. Null without a type.
         */
        fun of(type: String?, permissions: Collection<String>?): MissionRole? {
            val t = type?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            val given = permissions?.map { it.trim() }?.filter { it.isNotEmpty() }?.toSet().orEmpty()
            return MissionRole(t, given.ifEmpty { DEFAULTS[t].orEmpty() })
        }
    }
}

/** A marker or shape in a mission, as the mission's list describes it (the CoT itself is apart). */
@Serializable
data class MissionItemInfo(
    val uid: String,
    val type: String? = null,
    val callsign: String? = null,
    val title: String? = null,
    val lat: Double? = null,
    val lon: Double? = null,
    val creatorUid: String? = null,
) {
    /** What to call it in a list: its callsign, its title, or its uid. */
    val label: String get() = callsign?.takeIf { it.isNotBlank() } ?: title?.takeIf { it.isNotBlank() } ?: uid
}

/** A file in a mission, kept on the server by its SHA-256. */
@Serializable
data class MissionFile(
    val hash: String,
    val name: String,
    val mimeType: String? = null,
    val size: Long? = null,
    val submitter: String? = null,
    val creatorUid: String? = null,
    val uid: String? = null,
)

/** One mission as `GET /Marti/api/missions/{name}` answers it. */
data class TakMissionDetail(
    val name: String,
    val description: String? = null,
    val creatorUid: String? = null,
    val createTime: String? = null,
    val tool: String? = null,
    val keywords: List<String> = emptyList(),
    val passwordProtected: Boolean = false,
    val inviteOnly: Boolean = false,
    /** The role a new subscriber gets. */
    val defaultRole: MissionRole? = null,
    val items: List<MissionItemInfo> = emptyList(),
    val files: List<MissionFile> = emptyList(),
)

/** One subscriber, as `GET {name}/subscriptions/roles` lists them. */
data class MissionSubscriber(val clientUid: String, val username: String?, val role: MissionRole?)

/** What `PUT {name}/subscription` answered: the subscription's token and role, when it gave them. */
data class MissionSubscribed(val token: String?, val role: MissionRole?)

/**
 * One change to a mission: a marker or shape ([contentUid]) or a file ([file]) added or taken out,
 * or something else about the mission ([type] then says what, e.g. `CREATE_MISSION`).
 */
data class MissionChange(
    val type: String,
    val missionName: String?,
    /** When it happened, by the server's clock; null when the server gave no time it could read. */
    val timestampMs: Long?,
    val creatorUid: String? = null,
    val contentUid: String? = null,
    /** What the server says about the item: its type, callsign and place. */
    val item: MissionItemInfo? = null,
    val file: MissionFile? = null,
) {
    val isAdd: Boolean get() = type == ADD_CONTENT
    val isRemove: Boolean get() = type == REMOVE_CONTENT

    companion object {
        const val ADD_CONTENT = "ADD_CONTENT"
        const val REMOVE_CONTENT = "REMOVE_CONTENT"

        /** A time as TAK Server writes one (`2026-12-16T21:41:16.148Z`, any number of fraction digits), or null. */
        fun parseTime(text: String?): Long? {
            val t = text?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            return runCatching { java.time.Instant.parse(t).toEpochMilli() }.getOrNull()
                ?: runCatching { java.time.OffsetDateTime.parse(t).toInstant().toEpochMilli() }.getOrNull()
        }
    }
}
