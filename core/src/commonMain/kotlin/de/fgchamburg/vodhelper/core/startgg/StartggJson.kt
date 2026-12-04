package de.fgchamburg.vodhelper.core.startgg

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

// encodeDefaults stays false, so a request without variables is written as {"query":...} only.
internal val startggJson = Json { ignoreUnknownKeys = true }

@Serializable
internal class GraphQlRequest(val query: String, val variables: JsonObject? = null)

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

/** The answer to both event queries: the event's details, or one page of its sets. */
@Serializable
internal class EventResponse(
    val data: EventData? = null,
    val errors: List<StartggError> = emptyList(),
)

@Serializable
internal class EventData(val event: EventNode? = null)

@Serializable
internal class EventNode(
    val name: String? = null,
    val tournament: TournamentNode? = null,
    val videogame: VideogameNode? = null,
    val sets: SetConnectionNode? = null,
)

@Serializable
internal class TournamentNode(val name: String? = null)

@Serializable
internal class VideogameNode(
    val name: String? = null,
    val displayName: String? = null,
    val characters: List<CharacterNode?>? = null,
)

@Serializable
internal class CharacterNode(val id: JsonPrimitive? = null, val name: String? = null)

@Serializable
internal class SetConnectionNode(val pageInfo: PageInfoNode? = null, val nodes: List<SetNode?>? = null)

@Serializable
internal class PageInfoNode(val totalPages: Int? = null)

/** Preview sets (bracket not started) have string ids like "preview_9_1_0". */
@Serializable
internal class SetNode(
    val id: JsonPrimitive,
    val fullRoundText: String? = null,
    val slots: List<SlotNode?>? = null,
    val games: List<GameNode?>? = null,
)

@Serializable
internal class SlotNode(val entrant: EntrantNode? = null)

@Serializable
internal class EntrantNode(val id: JsonPrimitive? = null, val name: String? = null)

@Serializable
internal class GameNode(val orderNum: Int? = null, val selections: List<SelectionNode?>? = null)

/** For a character pick, [selectionValue] is the character's id in the event's videogame. */
@Serializable
internal class SelectionNode(val entrant: EntrantNode? = null, val selectionValue: Int? = null)
