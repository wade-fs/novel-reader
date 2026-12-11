package com.novel.reader.util

import org.junit.Assert.*
import org.junit.Test
import java.nio.charset.Charset

class WebNovelParserTest {

    @Test
    fun testIsWebNovelUrlDistinguishesFromGitHub() {
        assertTrue(WebNovelParser.isWebNovelUrl("https://www.piaotia.com/html/3/3759/"))
        assertTrue(WebNovelParser.isWebNovelUrl("https://czbooks.net/n/ucpije"))
        assertTrue(WebNovelParser.isWebNovelUrl("https://uukanshu.cc/book/27525/"))
        assertTrue(WebNovelParser.isWebNovelUrl("look.thisiscm.com/0511657136"))
        assertTrue(WebNovelParser.isWebNovelUrl("192.168.1.10:8080/book"))
        assertFalse(WebNovelParser.isWebNovelUrl("https://github.com/wade-fs/novel/tree/main/yuan"))
        assertFalse(WebNovelParser.isWebNovelUrl("github.com/wade-fs/novel/tree/main/yuan"))
        assertFalse(WebNovelParser.isWebNovelUrl("not a url"))
        assertFalse(WebNovelParser.isWebNovelUrl("hello"))
        assertFalse(WebNovelParser.isWebNovelUrl("ftp://example.com/book"))
        assertFalse(WebNovelParser.isWebNovelUrl("javascript:alert(1)"))
    }

    @Test
    fun testBuildCandidateUrlsSchemeOrder() {
        assertEquals(
            listOf("https://look.thisiscm.com/0511657136", "http://look.thisiscm.com/0511657136"),
            WebNovelParser.buildCandidateUrls("look.thisiscm.com/0511657136")
        )
        assertEquals(
            listOf("https://czbooks.net/n/ucpije", "http://czbooks.net/n/ucpije"),
            WebNovelParser.buildCandidateUrls("//czbooks.net/n/ucpije")
        )
        assertEquals(
            listOf("https://192.168.1.10:8080/book", "http://192.168.1.10:8080/book"),
            WebNovelParser.buildCandidateUrls("192.168.1.10:8080/book")
        )
        assertEquals(
            listOf("http://example.com/book"),
            WebNovelParser.buildCandidateUrls("http://example.com/book")
        )
        assertEquals(
            listOf("https://example.com/book"),
            WebNovelParser.buildCandidateUrls("https://example.com/book")
        )
        assertTrue(WebNovelParser.buildCandidateUrls("not a url").isEmpty())
        assertTrue(WebNovelParser.buildCandidateUrls("ftp://example.com/book").isEmpty())
        assertTrue(WebNovelParser.buildCandidateUrls("javascript:alert(1)").isEmpty())
    }

    @Test
    fun testDetectCloudflareChallengePage() {
        val cfChallenge = "<!DOCTYPE html><html><head><title>Just a moment...</title></head><body></body></html>"
        val cfBlock = "<!DOCTYPE html><html><head><title>Attention Required! | Cloudflare</title></head><body></body></html>"
        val normal = "<!DOCTYPE html><html><head><title>奧術神座</title></head><body><h1>奧術神座</h1></body></html>"

        assertTrue(WebNovelParser.isChallengePage(cfChallenge, 403))
        assertTrue(WebNovelParser.isChallengePage(cfBlock, 403))
        assertFalse(WebNovelParser.isChallengePage(normal, 200))
    }

    @Test
    fun testDecodeGbkHtmlBytes() {
        val gbkHtml = """
            <html><head><meta http-equiv="Content-Type" content="text/html; charset=gbk" />
            <title>奥术神座</title></head><body>正文测试</body></html>
        """.trimIndent()
        val gbkBytes = gbkHtml.toByteArray(Charset.forName("GB18030"))
        val decoded = WebNovelParser.decodeHtmlBytes(gbkBytes, "text/html")
        assertTrue(decoded.contains("奥术神座"))
        assertTrue(decoded.contains("正文测试"))
    }

    @Test
    fun testParsePiaotiaTocAndChapter() {
        val tocHtml = """
            <html><head>
              <title>奥术神座最新章节,奥术神座无弹窗全文阅读_飘天文学</title>
              <meta name="author" content="爱潜水的乌贼" />
              <meta name="description" content="知识就是力量。" />
            </head>
            <body>
              <h1>奥术神座最新章节</h1>
              <div class="centent">
                <div class="list">第一部 圣咏之城卷</div>
                <ul>
                  <li><a href="1881421.html">第一章 燃烧的火刑架</a></li>
                  <li><a href="1881422.html">第二章 随自己而来的</a></li>
                </ul>
              </div>
            </body></html>
        """.trimIndent()

        val book = WebNovelParser.parseToc(tocHtml, "https://www.piaotia.com/html/3/3759/")
        assertEquals("奥术神座", book.title)
        assertEquals("爱潜水的乌贼", book.metadata.author)
        assertEquals("知识就是力量。", book.metadata.description)
        assertEquals(2, book.chapters.size)
        assertEquals("第一章 燃烧的火刑架", book.chapters[0].title)
        assertEquals("https://www.piaotia.com/html/3/3759/1881421.html", book.chapters[0].url)
        assertEquals("第一部 圣咏之城卷", book.chapters[0].volumeName)

        val chapterHtml = """
            <html><body>
              <div class="mainbody">
                <h1><a href="https://www.piaotia.com/bookinfo/3/3759.html">奥术神座</a> 第一章 燃烧的火刑架</h1>
                <div class="toplink"><a href="index.html">上一章</a><a href="1881422.html">下一章</a></div>
                <table><tr><td><script src="/scripts/read/style12.js"></script></td></tr></table>
                <br>
                &nbsp;&nbsp;&nbsp;&nbsp;浓烟滚滚，夏风的意识很快就模糊起来。<br /><br />
                &nbsp;&nbsp;&nbsp;&nbsp;“清醒，必须清醒！”<br /><br />
                &nbsp;&nbsp;&nbsp;&nbsp;;<br /><br />
                &nbsp;&nbsp;&nbsp;&nbsp;{飘天文学<a href="https://www.piaotia.com">www.piaotia.com</a>感谢各位书友的支持，您的支持就是我们最大的动力}
                <div class="bottomlink"><a href="1881422.html">下一章</a></div>
              </div>
            </body></html>
        """.trimIndent()

        val chapter = WebNovelParser.parseChapter(chapterHtml, "https://www.piaotia.com/html/3/3759/1881421.html")
        assertEquals("第一章 燃烧的火刑架", chapter.title)
        assertEquals(2, chapter.bodyParagraphs.size)
        assertEquals("浓烟滚滚，夏风的意识很快就模糊起来。", chapter.bodyParagraphs[0])
        assertEquals("“清醒，必须清醒！”", chapter.bodyParagraphs[1])
    }

    @Test
    fun testParseCzbooksTocAndChapter() {
        val tocHtml = """
            <html><body>
              <div class="info"><span class="title">《測試仙俠傳》</span></div>
              <ul class="chapter-list">
                <li class="volume">第一卷 初入江湖</li>
                <li><a href="//czbooks.net/n/ucpije/c1">第一章 少年出山</a></li>
                <li><a href="//czbooks.net/n/ucpije/c2">第二章 劍氣如霜</a></li>
              </ul>
            </body></html>
        """.trimIndent()

        val book = WebNovelParser.parseToc(tocHtml, "https://czbooks.net/n/ucpije")
        assertEquals("測試仙俠傳", book.title)
        assertEquals(2, book.chapters.size)
        assertEquals("https://czbooks.net/n/ucpije/c1", book.chapters[0].url)
        assertEquals("第一卷 初入江湖", book.chapters[0].volumeName)

        val chapterHtml = """
            <html><body>
              <div class="chapter-detail">
                <div class="name">第一章 少年出山</div>
                <div class="content">
                  晨霧漫過山谷，青石階微涼。
                  <br><br>
                  少年背起長劍，頭也不回地走下山道。
                </div>
              </div>
            </body></html>
        """.trimIndent()

        val chapter = WebNovelParser.parseChapter(chapterHtml, "https://czbooks.net/n/ucpije/c1")
        assertEquals("第一章 少年出山", chapter.title)
        assertEquals(2, chapter.bodyParagraphs.size)
        assertTrue(chapter.bodyParagraphs[0].contains("晨霧漫過山谷"))
        assertTrue(chapter.bodyParagraphs[1].contains("少年背起長劍"))
    }

    @Test
    fun testParseUukanshuTocAndChapter() {
        val tocHtml = """
            <html><body>
              <h1 class="booktitle">星海紀元</h1>
              <dl id="list-chapterAll" class="chapterlist">
                <dt>正文卷</dt>
                <dd><a href="/book/27525/101.html">第1章 啟航</a></dd>
                <dd><a href="/book/27525/102.html">第2章 星門</a></dd>
              </dl>
            </body></html>
        """.trimIndent()

        val book = WebNovelParser.parseToc(tocHtml, "https://uukanshu.cc/book/27525/")
        assertEquals("星海紀元", book.title)
        assertEquals(2, book.chapters.size)
        assertEquals("https://uukanshu.cc/book/27525/101.html", book.chapters[0].url)

        val chapterHtml = """
            <html><body>
              <h1 class="readTitle">第1章 啟航</h1>
              <div class="readcotent">
                <p>星艦引擎發出低沉轟鳴。</p>
                <p>艦橋上的星圖緩緩展開。</p>
                <p>請收藏本站 www.uukanshu.cc 更新速度全網最快</p>
              </div>
            </body></html>
        """.trimIndent()

        val chapter = WebNovelParser.parseChapter(chapterHtml, "https://uukanshu.cc/book/27525/101.html")
        assertEquals("第1章 啟航", chapter.title)
        assertEquals(2, chapter.bodyParagraphs.size)
        assertEquals("星艦引擎發出低沉轟鳴。", chapter.bodyParagraphs[0])
        assertEquals("艦橋上的星圖緩緩展開。", chapter.bodyParagraphs[1])
    }

    // ---- 愛下電子書 (ixdzs.tw) ----

    /** 真實頁面結構：最新章節倒序 + 抽樣目錄（前幾章連續，之後跳號）。完整清單要另外 POST /novel/html */
    private val ixdzsTocHtml = """
        <html><head>
          <meta property="og:novel:book_name" content="老登！我鬼火停玄武門外安全嗎！" />
          <meta property="og:novel:author" content="雲間燉星辰" />
          <meta property="og:novel:status" content="連載中" />
          <title>老登！我鬼火停玄武門外安全嗎！－雲間燉星辰（主角：張紹欽）｜線上看－愛下電子書</title>
        </head><body>
          <div class="n-text"><h1>老登！我鬼火停玄武門外安全嗎！</h1></div>
          <ul class="u-chapter cfirst">
            <li><a href="/read/645209/p10.html">第10章:最新</a></li><li><a href="/read/645209/p9.html">第9章:次新</a></li>
          </ul>
          <div class="clist" id="a-list"><ul class="u-chapter">
            <li><a href="/read/645209/p1.html">第1章：一條龍服務</a></li><li><a href="/read/645209/p2.html">第2章：二</a></li>
            <li><a href="/read/645209/p5.html">第5章：五</a></li><li><a href="/read/645209/p8.html">第8章：八</a></li>
          </ul></div>
        </body></html>
    """.trimIndent()

    private fun ixdzsCatalog(order: List<Int>, titleOf: (Int) -> String = { "第${it}章：標題$it" }) =
        order.joinToString("") { """<li><a href="/read/645209/p$it.html">${titleOf(it)}</a></li>""" }

    @Test
    fun testIxdzsTocUsesFullCatalogInOrderWithoutJumps() {
        val catalog = ixdzsCatalog((1..10).toList())
        val book = WebNovelParser.parseToc(ixdzsTocHtml, "https://ixdzs.tw/read/645209/", catalog)

        assertEquals("老登！我鬼火停玄武門外安全嗎！", book.title)
        assertEquals("雲間燉星辰", book.metadata.author)
        assertEquals(10, book.chapters.size)
        assertEquals((1..10).toList(), book.chapters.map { it.chapterNumber })
        assertEquals((1..10).map { "https://ixdzs.tw/read/645209/p$it.html" }, book.chapters.map { it.url })
    }

    @Test
    fun testIxdzsTocSortsByPageNumberNotByTitleNumber() {
        // 站上真有章號手誤的標題（例如 p161 的標題寫「第191章」、p759 寫「第七百五十九貫」）
        val catalog = ixdzsCatalog(listOf(3, 1, 2)) { n -> if (n == 2) "第191章：手誤" else "第${n}章：標題$n" } +
            """<li><a href="/read/999/p4.html">別的書</a></li>"""
        val book = WebNovelParser.parseToc(ixdzsTocHtml, "https://ixdzs.tw/read/645209/", catalog)

        assertEquals(listOf("p1", "p2", "p3"), book.chapters.map { it.url.substringAfterLast('/').removeSuffix(".html") })
        assertEquals("第191章：手誤", book.chapters[1].title)
    }

    @Test
    fun testIxdzsTocWithoutCatalogIsStillAscendingAndDeduplicated() {
        val book = WebNovelParser.parseToc(ixdzsTocHtml, "https://ixdzs.tw/read/645209/")
        val numbers = book.chapters.map { it.url.substringAfterLast("/p").removeSuffix(".html").toInt() }
        assertEquals(listOf(1, 2, 5, 8, 9, 10), numbers)
        assertEquals((1..6).toList(), book.chapters.map { it.chapterNumber })
    }

    @Test
    fun testIxdzsCatalogRequest() {
        assertEquals(
            "https://ixdzs.tw/novel/html" to "645209",
            WebNovelParser.ixdzsCatalogRequest("https://ixdzs.tw/read/645209/")
        )
        assertEquals(
            "https://ixdzs.tw/novel/html" to "645209",
            WebNovelParser.ixdzsCatalogRequest("https://ixdzs.tw/read/645209")
        )
        assertNull(WebNovelParser.ixdzsCatalogRequest("https://ixdzs.tw/read/645209/p1.html"))
        assertNull(WebNovelParser.ixdzsCatalogRequest("https://www.piaotia.com/html/3/3759/"))
        assertNull(WebNovelParser.ixdzsCatalogRequest("https://example.com/read/645209/"))
    }

    @Test
    fun testParseIxdzsChapterKeepsOnlyStoryParagraphs() {
        val chapterHtml = """
            <html><head><title>第300章：顏老頭！接著！_老登！我鬼火停玄武門外安全嗎！_繁體免費線上看-愛下電子書</title></head><body>
              <article class="page-content">
                <h2>第300章：顏老頭！接著！</h2>
                <div class="chapter-meta"><a href="/read/645209/">《老登！我鬼火停玄武門外安全嗎！》</a><span>·</span><a href="/author/x">雲間燉星辰</a></div>
                <section>
                  <div id="supr-1" class="abg"></div>
                  <script>AotterTrek('suprAd', { selector: '#supr-1' });</script>
                  <p>說完就扛著滑翔機面朝北方縱身一躍。</p><p>「老爺說的真好！」</p>
                </section>
                <div id="cf-top-feed-box"></div>
              </article>
              <div class="chapter-act"><a href="/read/645209/p301.html" class="chapter-paging chapter-next">下一章</a></div>
            </body></html>
        """.trimIndent()

        val chapter = WebNovelParser.parseChapter(chapterHtml, "https://ixdzs.tw/read/645209/p300.html")
        assertEquals("第300章：顏老頭！接著！", chapter.title)
        assertEquals(listOf("說完就扛著滑翔機面朝北方縱身一躍。", "「老爺說的真好！」"), chapter.bodyParagraphs)
    }
}
