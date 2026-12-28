package com.letsmoe.otter.televisions

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PairingLinkTest {

    @Test
    fun namesTheTelevision() {
        val link = "https://otter.letsmoe.com/pair/#a=192.168.1.4%3A47834&i=abc&k=def&n=Fire+TV+%26+more"
        assertEquals("Fire TV & more", televisionNameIn(link))
    }

    @Test
    fun aMissingOrBrokenNameStillPairs() {
        assertEquals("your TV", televisionNameIn("https://otter.letsmoe.com/pair/#i=abc"))
        assertEquals("your TV", televisionNameIn("https://otter.letsmoe.com/pair/#n=%ZZ"))
    }

    @Test
    fun otherLinksPairNothing() {
        assertNull(televisionNameIn("https://otter.letsmoe.com/together/K7QD9MZA"))
        assertNull(televisionNameIn("https://example.com/pair/#n=TV"))
    }
}
