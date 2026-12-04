package de.fgchamburg.vodhelper.core.startgg

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive

internal val startggJson = Json { ignoreUnknownKeys = true }

@Serializable
internal class GraphQlRequest(val query: String)

@Serializable
internal class CurrentUserResponse(
    val data: CurrentUserData? = null,
    val errors: List<StartggError> = emptyList(),
)

@Serializable
internal class CurrentUserData(val currentUser: StartggUser? = null)

/** start.gg sends ids as numbers; a primitive keeps them whatever their JSON type. */
@Serializable
internal class StartggUser(val id: JsonPrimitive, val slug: String? = null, val player: StartggPlayer? = null)

@Serializable
internal class StartggPlayer(val gamerTag: String? = null)

/** Both GraphQL errors and start.gg's own error answers (`{"success":false,"message":...}`) carry a message. */
@Serializable
internal class StartggError(val message: String = "")
