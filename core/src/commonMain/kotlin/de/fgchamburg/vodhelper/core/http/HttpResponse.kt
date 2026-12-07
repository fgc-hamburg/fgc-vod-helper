package de.fgchamburg.vodhelper.core.http

/** [headers]: names in lower case, values in the order received. */
data class HttpResponse(val status: Int, val body: String, val headers: Map<String, List<String>> = emptyMap()) {
    val isSuccess: Boolean get() = status in 200..299

    /** The first value of header [name], matched ignoring case. */
    fun header(name: String): String? =
        headers.entries.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value?.firstOrNull()
}
