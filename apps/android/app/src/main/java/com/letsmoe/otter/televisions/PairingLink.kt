package com.letsmoe.otter.televisions

import java.net.URLDecoder

/** What a TV's QR code opens; the pairing itself sits in the fragment (internal/phonelink/link.go). */
const val PAIRING_LINK_PREFIX = "https://otter.letsmoe.com/pair/#"

private const val MAX_NAME_LENGTH = 40

/** The TV's name in a scanned pairing link; null for any other link. */
fun televisionNameIn(link: String): String? {
    if (!link.startsWith(PAIRING_LINK_PREFIX)) {
        return null
    }
    val encodedName = link.removePrefix(PAIRING_LINK_PREFIX).split('&').firstOrNull { part -> part.startsWith("n=") }
    val name = decoded(encodedName.orEmpty().removePrefix("n=")).trim()
    if (name.isEmpty()) {
        return "your TV"
    }
    return name.take(MAX_NAME_LENGTH)
}

private fun decoded(text: String): String {
    return try {
        URLDecoder.decode(text, "UTF-8")
    } catch (error: IllegalArgumentException) {
        ""
    }
}
