package de.fgchamburg.vodhelper.core.youtube

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

internal val youtubeJson = Json { ignoreUnknownKeys = true }

@Serializable
internal class GoogleTokenResponse(
    @SerialName("access_token") val accessToken: String,
    @SerialName("expires_in") val expiresIn: Long,
    // Google sends a refresh token on the first exchange (with prompt=consent), usually not on refresh.
    @SerialName("refresh_token") val refreshToken: String? = null,
)

@Serializable
internal class GoogleError(
    val error: String = "",
    @SerialName("error_description") val errorDescription: String = "",
)

@Serializable
internal class ChannelsResponse(val items: List<Channel> = emptyList())

@Serializable
internal class Channel(val id: String, val snippet: ChannelSnippet)

@Serializable
internal class ChannelSnippet(val title: String)
