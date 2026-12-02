/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

package dev.dsh.miuixbrowser

import dev.dsh.miuixbrowser.books.data.BookImportLink
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 网页「一键导入到开源阅读」链接（legado:// / yuedu://）：认出书源 / 订阅源导入，取出 http(s) 订阅地址。 */
class BookImportLinkTest {
    @Test fun legadoBookSourceWithEncodedSrc() {
        assertEquals(
            "https://example.com/a/b.json?x=1&y=2",
            BookImportLink.parse("legado://import/bookSource?src=https%3A%2F%2Fexample.com%2Fa%2Fb.json%3Fx%3D1%26y%3D2"),
        )
    }

    @Test fun legadoSchemeIsCaseInsensitiveAndPlainSrcWorks() {
        assertEquals(
            "https://example.com/s.json",
            BookImportLink.parse("Legado://import/BookSource?src=https://example.com/s.json"),
        )
    }

    @Test fun rssSourceAndOldYueduScheme() {
        assertEquals("http://example.com/rss.json", BookImportLink.parse("legado://import/rssSource?src=http%3A%2F%2Fexample.com%2Frss.json"))
        assertEquals("https://example.com/s.json", BookImportLink.parse("yuedu://booksource/importonline?src=https%3A%2F%2Fexample.com%2Fs.json"))
        assertEquals("https://example.com/r.json", BookImportLink.parse("yuedu://rsssource/importonline?src=https%3A%2F%2Fexample.com%2Fr.json"))
    }

    @Test fun otherLinksAreNotIntercepted() {
        // 替换规则 / 主题 / 加入书架等别的导入类型不处理
        assertNull(BookImportLink.parse("legado://import/replaceRule?src=https%3A%2F%2Fexample.com%2Fr.json"))
        assertNull(BookImportLink.parse("legado://import/addToBookshelf?src=https%3A%2F%2Fexample.com%2Fb"))
        // src 内嵌 JSON、缺 src、非 http(s) 地址都不处理
        assertNull(BookImportLink.parse("legado://import/bookSource?src=%5B%7B%22bookSourceUrl%22%3A%22x%22%7D%5D"))
        assertNull(BookImportLink.parse("legado://import/bookSource"))
        assertNull(BookImportLink.parse("legado://import/bookSource?src=file%3A%2F%2F%2Fsdcard%2Fa.json"))
        assertNull(BookImportLink.parse("https://example.com/legado://import/bookSource?src=https://a.b/c.json"))
        assertNull(BookImportLink.parse("weixin://dl/business/?t=abc"))
    }
}
