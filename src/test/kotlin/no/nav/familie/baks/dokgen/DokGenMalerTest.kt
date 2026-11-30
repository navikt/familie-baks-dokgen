package no.nav.familie.baks.dokgen

import org.jsoup.Jsoup
import org.junit.jupiter.api.Test
import tools.jackson.databind.ObjectMapper
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DokGenMalerTest {
    private val dokGen = DokGen()

    @Test
    fun `ordinær barnetrygd viser søker og barn uten valgfrie EØS-opplysninger`() {
        val data =
            testdata("soknad/testdata/minimal-bokmal.json") +
                dokumentfelter("Ordinær barnetrygd") +
                mapOf("antallEøsSteg" to 0)

        val dokument = Jsoup.parse(dokGen.lagHtmlTilPdf("soknad", data))

        assertEquals("Ordinær barnetrygd", dokument.selectFirst("#overskrift")?.text())
        assertEquals("01.01.2026", dokument.selectFirst("#dato")?.text())
        assertTrue(dokument.select("#content").text().contains("Om barna dine"))
        assertTrue(dokument.select("#content").text().contains("Barn Barnessen III"))
        assertFalse(dokument.select("#content").text().contains("Barnetrygd etter EØS-reglene"))
    }

    @Test
    fun `utvidet barnetrygd viser svar og utelater samboer når opplysningene mangler`() {
        val grunnlag = testdata("soknad-utvidet/testdata/minimal-engelsk.json")
        val barn =
            (grunnlag["barn"] as List<*>).map {
                (it as Map<*, *>) + ("registrertBostedType" to felt("IKKE_FYLT_INN", "Address"))
            }
        val data =
            grunnlag +
                dokumentfelter("Extended child benefit") +
                mapOf("barn" to barn, "antallEøsSteg" to 0)

        val dokument = Jsoup.parse(dokGen.lagHtmlTilPdf("soknad-utvidet", data))
        val innhold = dokument.select("#content").text()

        assertEquals("Extended child benefit", dokument.selectFirst("#overskrift")?.text())
        assertEquals("01.01.2026", dokument.selectFirst("#dato")?.text())
        assertTrue(innhold.contains("Your life situation"))
        assertTrue(innhold.contains("I am married, but we have broken up"))
        assertTrue(innhold.contains("About your children"))
        assertFalse(innhold.contains("Former cohabitant 1"))
    }

    @Test
    fun `kontantstøtte viser barn og svar uten valgfrie opplysninger`() {
        val dokument = Jsoup.parse(dokGen.lagHtmlTilPdf("kontantstotte-soknad", kontantstotteData()))
        val innhold = dokument.select("#content").text()

        assertEquals("Kontantstøtte", dokument.selectFirst("#overskrift")?.text())
        assertEquals("01.01.2026", dokument.selectFirst("#dato")?.text())
        assertTrue(innhold.contains("Om deg"))
        assertTrue(innhold.contains("Hvilke barn søker du for?"))
        assertTrue(innhold.contains("Testbarn"))
        assertTrue(innhold.contains("Bor barnet fast med deg? Ja"))
        assertTrue(dokument.select("h3.soknad-seksjon-undertittel").none { it.text() == "Barnets andre forelder" })
        assertTrue(dokument.select("h2.soknad-seksjon-tittel").none { it.text().contains("EØS-reglene") })
    }

    @Test
    fun `kontantstøtte viser valgfri annen forelder og EØS-seksjoner`() {
        val grunnlag = kontantstotteData()
        val barn =
            kontantstotteBarn() +
                mapOf(
                    "harEøsSteg" to true,
                    "andreForelder" to
                        mapOf(
                            "navn" to felt("Den andre forelderen"),
                            "fødselsdato" to felt("2021-09-03", "Fødselsdato"),
                        ),
                )
        val data =
            grunnlag +
                mapOf(
                    "barn" to listOf(barn),
                    "antallEøsSteg" to 1,
                    "søker" to (grunnlag["søker"] as Map<*, *>) + ("harEøsSteg" to true),
                )

        val dokument = Jsoup.parse(dokGen.lagHtmlTilPdf("kontantstotte-soknad", data))
        val innhold = dokument.select("#content").text()
        val overskrifter = dokument.select("#content h2.soknad-seksjon-tittel, #content h3.soknad-seksjon-undertittel")

        assertTrue(overskrifter.any { it.text() == "Barnets andre forelder" })
        assertTrue(innhold.contains("Den andre forelderen"))
        assertTrue(innhold.contains("03.09.2021"))
        assertTrue(overskrifter.any { it.text().contains("Kontantstøtte etter EØS-reglene - Om deg") })
        assertTrue(overskrifter.any { it.text().contains("Kontantstøtte etter EØS-reglene - Om barnet") })
    }

    @Test
    fun `vedleggstekster fra søknaden settes inn som ren tekst og tolkes ikke som formatstreng`() {
        val grunnlag = testdata("soknad/testdata/minimal-bokmal.json")
        val tekster =
            (grunnlag["teksterUtenomSpørsmål"] as Map<*, *>) +
                mapOf(
                    "vedleggXavY" to "Vedlegg %1\$s %20s {antall} av {totalAntall}",
                    "lastetOppAntall" to "Lastet opp <b>%d</b> {antall} vedlegg",
                )
        val data =
            grunnlag +
                dokumentfelter("Ordinær barnetrygd") +
                mapOf("antallEøsSteg" to 0, "teksterUtenomSpørsmål" to tekster)

        val dokument = Jsoup.parse(dokGen.lagHtmlTilPdf("soknad", data))

        val innhold = dokument.select("#content").text()
        assertTrue(innhold.contains("Vedlegg %1\$s %20s 1 av 1: Annen dokumentasjon"))
        assertTrue(innhold.contains("Lastet opp <b>%d</b> 0 vedlegg"))
    }

    @Test
    fun `ordinær barnetrygd viser ingen vedlegg under vedleggsoverskriften når dokumentasjonslisten er tom`() {
        val data =
            medTekst(testdata("soknad/testdata/minimal-bokmal.json"), "teksterUtenomSpørsmål", "Ingen vedlegg") +
                dokumentfelter("Ordinær barnetrygd") +
                mapOf("antallEøsSteg" to 0, "dokumentasjon" to emptyList<Any>())

        val dokument = Jsoup.parse(dokGen.lagHtmlTilPdf("soknad", data))

        val vedleggsseksjon =
            dokument.select("#content div.soknad-section").single {
                it.selectFirst("h3")?.text()?.endsWith("Liste over vedlegg") == true
            }
        assertEquals("6. Liste over vedlegg Ingen vedlegg", vedleggsseksjon.text())
    }

    @Test
    fun `ordinær barnetrygd viser vedlegget og ikke ingen vedlegg når dokumentasjonslisten har ett element`() {
        val data =
            medTekst(testdata("soknad/testdata/minimal-bokmal.json"), "teksterUtenomSpørsmål", "Ingen vedlegg") +
                dokumentfelter("Ordinær barnetrygd") +
                mapOf(
                    "antallEøsSteg" to 0,
                    "dokumentasjon" to
                        listOf(
                            mapOf(
                                "dokumentasjonsbehov" to "AVTALE_DELT_BOSTED",
                                "dokumentasjonSpråkTittel" to "Avtale om delt bosted",
                                "harSendtInn" to false,
                                "opplastedeVedlegg" to emptyList<Any>(),
                            ),
                        ),
                )

        val dokument = Jsoup.parse(dokGen.lagHtmlTilPdf("soknad", data))

        val vedleggsseksjon =
            dokument.select("#content div.soknad-section").single {
                it.selectFirst("h3")?.text()?.endsWith("Liste over vedlegg") == true
            }
        assertTrue(vedleggsseksjon.text().contains("Avtale om delt bosted"))
        assertFalse(vedleggsseksjon.text().contains("Ingen vedlegg"))
    }

    @Test
    fun `utvidet barnetrygd viser ingen vedlegg under vedleggsoverskriften når dokumentasjonslisten er tom`() {
        val grunnlag = medTekst(testdata("soknad-utvidet/testdata/minimal-engelsk.json"), "teksterUtenomSpørsmål", "No attachments")
        val barn =
            (grunnlag["barn"] as List<*>).map {
                (it as Map<*, *>) + ("registrertBostedType" to felt("IKKE_FYLT_INN", "Address"))
            }
        val data =
            grunnlag +
                dokumentfelter("Extended child benefit") +
                mapOf("barn" to barn, "antallEøsSteg" to 0, "dokumentasjon" to emptyList<Any>())

        val dokument = Jsoup.parse(dokGen.lagHtmlTilPdf("soknad-utvidet", data))

        val vedleggsseksjon =
            dokument.select("#content div.soknad-section").single {
                it.selectFirst("h3")?.text()?.endsWith("List of attachments") == true
            }
        assertTrue(vedleggsseksjon.text().endsWith("List of attachments No attachments"))
    }

    @Test
    fun `kontantstøtte viser ingen vedlegg under vedleggsoverskriften når dokumentasjonslisten er tom`() {
        val data = medTekst(kontantstotteData(), "teksterTilPdf", "Ingen vedlegg") + mapOf("dokumentasjon" to emptyList<Any>())

        val dokument = Jsoup.parse(dokGen.lagHtmlTilPdf("kontantstotte-soknad", data))

        val vedleggsseksjon =
            dokument.select("#content section.soknad-seksjon").single {
                it.selectFirst("h2.soknad-seksjon-tittel")?.text()?.endsWith("Vedlegg") == true
            }
        assertTrue(vedleggsseksjon.text().endsWith("Vedlegg Ingen vedlegg"))
    }

    @Test
    fun `kontantstøtte viser vedlegget og ikke ingen vedlegg når dokumentasjonslisten har ett element`() {
        val data =
            medTekst(kontantstotteData(), "teksterTilPdf", "Ingen vedlegg") +
                mapOf(
                    "dokumentasjon" to
                        listOf(
                            mapOf(
                                "dokumentasjonsbehov" to "BEKREFTELESE_PÅ_BARNEHAGEPLASS",
                                "dokumentasjonSpråkTittel" to "Bekreftelse på barnehageplass",
                                "harSendtInn" to false,
                                "opplastedeVedlegg" to emptyList<Any>(),
                            ),
                        ),
                )

        val dokument = Jsoup.parse(dokGen.lagHtmlTilPdf("kontantstotte-soknad", data))

        val vedleggsseksjon =
            dokument.select("#content section.soknad-seksjon").single {
                it.selectFirst("h2.soknad-seksjon-tittel")?.text()?.endsWith("Vedlegg") == true
            }
        assertTrue(vedleggsseksjon.text().contains("Bekreftelse på barnehageplass"))
        assertFalse(vedleggsseksjon.text().contains("Ingen vedlegg"))
    }

    @Test
    fun `tittel for tidligere samboer settes inn som ren tekst og tolkes ikke som formatstreng`() {
        val grunnlag = testdata("soknad-utvidet/testdata/minimal-engelsk.json")
        val søker =
            (grunnlag["søker"] as Map<*, *>) +
                ("tidligereSamboere" to testdata("soknad-utvidet/testdata/tidligereSamboere.json")["tidligereSamboere"])
        val tekster =
            (grunnlag["teksterUtenomSpørsmål"] as Map<*, *>) +
                ("oppsummeringstittel" to "Former cohabitant %20s {antall}")
        val barn =
            (grunnlag["barn"] as List<*>).map {
                (it as Map<*, *>) + ("registrertBostedType" to felt("IKKE_FYLT_INN", "Address"))
            }
        val data =
            grunnlag +
                dokumentfelter("Extended child benefit") +
                mapOf("barn" to barn, "antallEøsSteg" to 0, "søker" to søker, "teksterUtenomSpørsmål" to tekster)

        val dokument = Jsoup.parse(dokGen.lagHtmlTilPdf("soknad-utvidet", data))

        assertEquals("Former cohabitant %20s 1", dokument.selectFirst("p.periode-tittel")?.text())
    }

    private fun kontantstotteData(): Map<String, Any> =
        dokumentfelter("Kontantstøtte") +
            mapOf(
                "søker" to mapOf("navn" to felt("Testsøker"), "sivilstand" to felt("UGIFT", "Sivilstand")),
                "barn" to listOf(kontantstotteBarn()),
                "antallEøsSteg" to 0,
                "teksterTilPdf" to
                    mapOf(
                        "soeker" to "Søker",
                        "bekreftelsesboksBroedtekst" to "Bekreftelse",
                        "bekreftelsesboksErklaering" to "Jeg bekrefter opplysningene",
                        "omDegTittel" to "Om deg",
                        "dinLivssituasjonTittel" to "Din livssituasjon",
                        "velgBarnTittel" to "Hvilke barn søker du for?",
                        "omBarnaTittel" to "Om barna",
                        "omBarnetTittel" to "Om barnet",
                        "barnetsAndreForelder" to "Barnets andre forelder",
                        "bosted" to "Bosted",
                        "vedlegg" to "Vedlegg",
                        "ja" to "Ja",
                        "nei" to "Nei",
                        "eoesForSoekerTittel" to "Kontantstøtte etter EØS-reglene - Om deg",
                        "eoesForBarnTittel" to "Kontantstøtte etter EØS-reglene - Om barnet",
                    ),
            )

    private fun medTekst(
        data: Map<String, Any>,
        tekstnøkkel: String,
        ingenVedlegg: String,
    ): Map<String, Any> = data + (tekstnøkkel to ((data[tekstnøkkel] as Map<*, *>) + ("ingenVedlegg" to ingenVedlegg)))

    private fun kontantstotteBarn(): Map<String, Any> =
        mapOf(
            "navn" to felt("Testbarn"),
            "registrertBostedType" to felt("IKKE_FYLT_INN", "Bosted"),
            "borFastMedSøker" to felt("JA", "Bor barnet fast med deg?"),
        )

    private fun felt(
        verdi: String,
        label: String = "Navn",
    ): Map<String, String> = mapOf("label" to label, "verdi" to verdi)

    private fun dokumentfelter(label: String): Map<String, Any> =
        mapOf(
            "fodselsnummer" to "00000000000",
            "navn" to "Testsøker",
            "dokumentDato" to "01.01.2026",
            "maalform" to "NB",
            "label" to label,
        )

    private fun testdata(path: String): Map<String, Any> {
        val json = requireNotNull(javaClass.getResource("/templates/$path")) { "Mangler testdata: $path" }.readText()
        @Suppress("UNCHECKED_CAST")
        return ObjectMapper().readValue(json, Map::class.java) as Map<String, Any>
    }
}
