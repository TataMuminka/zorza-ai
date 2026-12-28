package pl.tatamuminka.zorza.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WebSearchTest {

    private val ddgHtml = """
        <div class="result results_links web-result">
          <h2 class="result__title">
            <a rel="nofollow" class="result__a" href="//duckduckgo.com/l/?uddg=https%3A%2F%2Fexample.com%2Fpage%3Fa%3D1%26b%3D2&amp;rut=xyz">Example &amp; Title</a>
          </h2>
          <a class="result__snippet" href="//duckduckgo.com/l/?uddg=https%3A%2F%2Fexample.com%2Fpage">First <b>snippet</b> text &amp; more</a>
        </div>
        <div class="result results_links web-result">
          <h2 class="result__title">
            <a class="result__a" rel="nofollow" href="javascript:alert(1)">Bad link</a>
          </h2>
          <a class="result__snippet">nope</a>
        </div>
        <div class="result results_links web-result">
          <h2 class="result__title">
            <a class="result__a" href="https://drugi.example.org/info">Drugi wynik</a>
          </h2>
          <div class="result__snippet">Krótki opis</div>
        </div>
    """.trimIndent()

    @Test
    fun parseDuckDuckGoExtractsResults() {
        val results = WebSearchClient.parseDuckDuckGo(ddgHtml, maxResults = 5)
        assertEquals(2, results.size)
        val first = results[0]
        assertEquals("https://example.com/page?a=1&b=2", first.url)
        assertEquals("Example & Title", first.title)
        assertEquals("First snippet text & more", first.snippet)
        assertEquals("https://drugi.example.org/info", results[1].url)
        assertEquals("Krótki opis", results[1].snippet)
    }

    @Test
    fun parseDuckDuckGoRespectsLimit() {
        val results = WebSearchClient.parseDuckDuckGo(ddgHtml, maxResults = 1)
        assertEquals(1, results.size)
    }

    @Test
    fun parseSearxngParsesJsonAndSkipsInvalidUrls() {
        val body = """
            {"results":[
              {"title":"Pierwszy","url":"https://a.example/1","content":"Opis 1"},
              {"title":"Zły","url":"ftp://a.example/2","content":"x"},
              {"title":"Drugi","url":"http://b.example/2","content":""}
            ]}
        """.trimIndent()
        val results = WebSearchClient.parseSearxng(body, maxResults = 4)
        assertEquals(2, results.size)
        assertEquals("Pierwszy", results[0].title)
        assertEquals("Opis 1", results[0].snippet)
        assertEquals("http://b.example/2", results[1].url)
    }

    @Test
    fun normalizeSearxngBaseHandlesScheme() {
        assertEquals("https://search.example.com", WebSearchClient.normalizeSearxngBase("search.example.com/"))
        assertEquals("http://localhost:8080", WebSearchClient.normalizeSearxngBase("http://localhost:8080"))
        assertNull(WebSearchClient.normalizeSearxngBase("  "))
        assertNull(WebSearchClient.normalizeSearxngBase("ftp://host"))
    }

    @Test
    fun decodeHtmlEntitiesHandlesNamedAndNumeric() {
        assertEquals("a & b < c > d 'e'", WebSearchClient.decodeHtmlEntities("a &amp; b &lt; c &gt; d &#39;e&#39;"))
        assertEquals("Ą", WebSearchClient.decodeHtmlEntities("&#260;"))
        assertEquals("é", WebSearchClient.decodeHtmlEntities("&#xE9;"))
    }

    @Test
    fun formatContextMarksDataAsUntrustedAndListsSources() {
        val text = WebSources.formatContext(
            listOf(
                WebSource("Tytuł", "https://example.com", "Fragment opisu"),
                WebSource("Drugi", "https://two.example", ""),
            ),
            "28 grudnia 2026",
        )
        assertTrue(text.contains("DANYMI"))
        assertTrue(text.contains("ignoruj"))
        assertTrue(text.contains("[1] Tytuł — https://example.com"))
        assertTrue(text.contains("Fragment opisu"))
        assertTrue(text.contains("[2] Drugi — https://two.example"))
        assertTrue(text.contains("28 grudnia 2026"))
    }

    @Test
    fun encodeDecodeRoundTripFiltersInvalidUrls() {
        val sources = listOf(
            WebSource("A", "https://a.example", "x"),
            WebSource("B", "javascript:alert(1)", "y"),
        )
        val encoded = WebSources.encode(sources)
        val decoded = WebSources.decode(encoded)
        assertEquals(1, decoded.size)
        assertEquals("https://a.example", decoded[0].url)
        assertNull(WebSources.encode(emptyList()))
        assertTrue(WebSources.decode(null).isEmpty())
    }
}
