package de.dsadm.zeitkonto.data.backup

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/** Die XML-Regeln des Android-Backups: in die Cloud nur Ende-zu-Ende-verschlüsselt. */
class AndroidSicherungsregelnTest {
    private fun wurzel(pfad: String): Element =
        DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(File("src/main/res/$pfad")).documentElement

    private fun Element.kinder(tag: String): List<Element> =
        getElementsByTagName(tag).let { l -> (0 until l.length).map { l.item(it) as Element } }

    private fun Element.ziel() = getAttribute("domain") to getAttribute("path")

    private val inhalt = listOf("database" to ".", "file" to "datastore/einstellungen.preferences_pb")

    @Test
    fun `Ab Android 12 Cloud nur mit Verschluesselung, Geraeteuebertragung ohne Bedingung`() {
        val regeln = wurzel("xml/data_extraction_rules.xml")
        val cloud = regeln.kinder("cloud-backup").single()
        val geraet = regeln.kinder("device-transfer").single()
        assertThat(cloud.getAttribute("disableIfNoEncryptionCapabilities")).isEqualTo("true")
        assertThat(geraet.attributes.length).isEqualTo(0)
        assertThat(cloud.kinder("include").map { it.ziel() }).containsExactlyElementsIn(inhalt)
        assertThat(geraet.kinder("include").map { it.ziel() }).containsExactlyElementsIn(inhalt)
    }

    @Test
    fun `Android 9 bis 11 - jeder Eintrag verschluesselt in die Cloud oder direkt aufs Geraet`() {
        val eintraege = wurzel("xml-v28/backup_rules.xml").kinder("include")
        val erwartet = inhalt.flatMap { listOf(it to "clientSideEncryption", it to "deviceToDeviceTransfer") }
        assertThat(eintraege.map { it.ziel() to it.getAttribute("requireFlags") }).containsExactlyElementsIn(erwartet)
    }
}
