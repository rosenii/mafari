package com.rosenii.mafari

import com.rosenii.mafari.data.SearchEngine
import com.rosenii.mafari.ui.SuggestionProvider
import com.rosenii.mafari.ui.parseSearchSuggestions
import com.rosenii.mafari.ui.suggestionProviderFor
import org.junit.Assert.assertEquals
import org.junit.Test

class SearchSuggestionsTest {
    @Test fun recognizesBuiltInEngines() {
        assertEquals(SuggestionProvider.BAIDU, suggestionProviderFor(SearchEngine("百度", "https://www.baidu.com/s?wd=%s")))
        assertEquals(SuggestionProvider.BING, suggestionProviderFor(SearchEngine("必应", "https://www.bing.com/search?q=%s")))
        assertEquals(SuggestionProvider.GOOGLE, suggestionProviderFor(SearchEngine("Google", "https://www.google.com/search?q=%s")))
        assertEquals(SuggestionProvider.DUCKDUCKGO, suggestionProviderFor(SearchEngine("DuckDuckGo", "https://duckduckgo.com/?q=%s")))
        assertEquals(SuggestionProvider.UNKNOWN, suggestionProviderFor(SearchEngine("Custom", "https://example.com/s?q=%s")))
    }

    @Test fun parsesOpenSearchArrayAndDropsDuplicates() {
        val body = """["music",["musicfree","musicfree 插件","musicfree"],"",[]]"""
        assertEquals(listOf("musicfree", "musicfree 插件"), parseSearchSuggestions(body))
    }

    @Test fun parsesBaiduSugrec() {
        val body = """{"q":"music","g":[{"q":"musicfree"},{"q":"music 官网"}]}"""
        assertEquals(listOf("musicfree", "music 官网"), parseSearchSuggestions(body))
    }

    @Test fun malformedBodyReturnsEmpty() {
        assertEquals(emptyList<String>(), parseSearchSuggestions("<html>blocked</html>"))
    }
}
