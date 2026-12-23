package com.novel.reader.util

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class WebNovelPaginationTest {

    private fun buildLookPage(
        title: String,
        paragraphs: List<String>,
        prevHref: String,
        nextHref: String,
        includeWarmTip: Boolean = true,
        includeInlineScript: Boolean = false
    ): String {
        val bodyHtml = paragraphs.joinToString("\n") { "<p> $it </p>" }
        val tipHtml = if (includeWarmTip) {
            """<div><p><span style="color:#ff6666">溫馨提示: </span>如果覺得本書不錯, 避免下次找不到, 請記得加入書架哦</p></div>"""
        } else ""
        val scriptHtml = if (includeInlineScript) {
            """<script> var nextUrl = '$nextHref'; var prevUrl = '$prevHref'; </script>"""
        } else ""
        return """
            <!DOCTYPE html><html lang="zh-cmn-Hant"><head>
              <meta charset="utf-8">
              <title>$title</title>
            </head><body id="read" class="yellow">
              <div class="container">
                <div id="chapterWarp" class="warp mb-5">
                  <div class="chapter-content px-3">
                    <h1> $title </h1>
                    <div class="content py-5">
                      <div class="gadBlock" data-ad="clickforce-336x280"><ins class="clickforceads"></ins></div>
                      $bodyHtml
                      <div class="adBlock" data-ad="pubfuture-mid"><div id="pf-17040-1"></div></div>
                      $tipHtml
                    </div>
                  </div>
                </div>
                <div class="warp my-5 foot-nav">
                  <a href="$prevHref">上一章</a><span>|</span>
                  <a href="/0511657136/dir">目錄</a><span>|</span>
                  <a href="$nextHref">下一章</a>
                </div>
                $scriptHtml
              </div>
            </body></html>
        """.trimIndent()
    }

    @Test
    fun testParseLookPage1AndDetectSubpage() {
        val p1Paras = listOf(
            "當桃花島的潮水再度升起的時候，潮水聲和風聲混合一起，層次分明。",
            "楊過坐在海邊的一處沙灘上，口中叼著一支狗尾巴草。"
        )
        val html1 = buildLookPage(
            title = "第1章 重生楊過，簽到系統 (1/2)",
            paragraphs = p1Paras,
            prevHref = "/0511657136/8096_1.html",
            nextHref = "/0511657136/8096_1_2.html"
        )

        val ch1 = WebNovelParser.parseChapter(html1, "https://look.thisiscm.com/0511657136/8096_1.html")
        assertEquals("第1章 重生楊過，簽到系統 (1/2)", ch1.title)
        assertEquals(p1Paras, ch1.bodyParagraphs)
        assertFalse(ch1.bodyParagraphs.any { it.contains("溫馨提示") })

        val nextUrl = WebNovelParser.findNextSameChapterPageUrl(
            html = html1,
            currentUrl = "https://look.thisiscm.com/0511657136/8096_1.html",
            firstPageUrl = "https://look.thisiscm.com/0511657136/8096_1.html",
            nextChapterUrl = "https://look.thisiscm.com/0511657136/8096_2.html"
        )
        assertEquals("https://look.thisiscm.com/0511657136/8096_1_2.html", nextUrl)
    }

    @Test
    fun testMergeTwoPagesAndStopBeforeNextChapter() = runBlocking {
        val page1Html = buildLookPage(
            title = "第1章 重生楊過，簽到系統 (1/2)",
            paragraphs = listOf("第一頁第一段內容足夠長。", "第一頁第二段內容足夠長。"),
            prevHref = "/0511657136/8096_1.html",
            nextHref = "/0511657136/8096_1_2.html"
        )
        val page2Html = buildLookPage(
            title = "第1章 重生楊過，簽到系統 (2/2)",
            paragraphs = listOf(
                "第1章 重生楊過，簽到系統 (2/2)",
                "第二頁第一段內容足夠長。",
                "第二頁第二段內容足夠長。"
            ),
            prevHref = "/0511657136/8096_1.html",
            nextHref = "/0511657136/8096_2.html"
        )

        val fetchedUrls = mutableListOf<String>()
        val result = WebNovelFetcher.fetchAndMergeChapterPages(
            initialHtml = page1Html,
            initialUrl = "https://look.thisiscm.com/0511657136/8096_1.html",
            fallbackTitle = "第1章 重生楊過，簽到系統",
            nextChapterUrl = "https://look.thisiscm.com/0511657136/8096_2.html"
        ) { url ->
            fetchedUrls.add(url)
            assertEquals("https://look.thisiscm.com/0511657136/8096_1_2.html", url)
            WebHtmlFetchResult.Success(page2Html, url)
        }

        assertTrue(result is WebNovelFetcher.MultiPageChapterResult.Success)
        val success = result as WebNovelFetcher.MultiPageChapterResult.Success
        assertEquals(2, success.pageCount)
        assertEquals(listOf("https://look.thisiscm.com/0511657136/8096_1_2.html"), fetchedUrls)
        assertEquals("第1章 重生楊過，簽到系統", success.content.title)
        assertEquals(
            listOf(
                "第一頁第一段內容足夠長。",
                "第一頁第二段內容足夠長。",
                "第二頁第一段內容足夠長。",
                "第二頁第二段內容足夠長。"
            ),
            success.content.bodyParagraphs
        )
    }

    @Test
    fun testMergeThreePages() = runBlocking {
        val p1 = buildLookPage("第10章 三頁章節 (1/3)", listOf("第一頁正文段落夠長一些。"), "/0511657136/8096_10.html", "/0511657136/8096_10_2.html")
        val p2 = buildLookPage("第10章 三頁章節 (2/3)", listOf("第二頁正文段落夠長一些。"), "/0511657136/8096_10.html", "/0511657136/8096_10_3.html")
        val p3 = buildLookPage("第10章 三頁章節 (3/3)", listOf("第三頁正文段落夠長一些。"), "/0511657136/8096_10_2.html", "/0511657136/8096_11.html")

        val result = WebNovelFetcher.fetchAndMergeChapterPages(
            initialHtml = p1,
            initialUrl = "https://look.thisiscm.com/0511657136/8096_10.html",
            fallbackTitle = "第10章 三頁章節",
            nextChapterUrl = "https://look.thisiscm.com/0511657136/8096_11.html"
        ) { url ->
            when (url) {
                "https://look.thisiscm.com/0511657136/8096_10_2.html" -> WebHtmlFetchResult.Success(p2, url)
                "https://look.thisiscm.com/0511657136/8096_10_3.html" -> WebHtmlFetchResult.Success(p3, url)
                else -> error("Unexpected url: $url")
            }
        }

        val success = result as WebNovelFetcher.MultiPageChapterResult.Success
        assertEquals(3, success.pageCount)
        assertEquals("第10章 三頁章節", success.content.title)
        assertEquals(
            listOf("第一頁正文段落夠長一些。", "第二頁正文段落夠長一些。", "第三頁正文段落夠長一些。"),
            success.content.bodyParagraphs
        )
    }

    @Test
    fun testLastChapterWithoutNextChapterUrlDoesNotJumpToSiblingChapterOrDir() {
        val lastChapterHtmlNoFraction = buildLookPage(
            title = "第500章 大結局",
            paragraphs = listOf("最終章的最後一段正文。"),
            prevHref = "/0511657136/8096_499.html",
            nextHref = "/0511657136/8096_501.html"
        )
        assertNull(
            WebNovelParser.findNextSameChapterPageUrl(
                html = lastChapterHtmlNoFraction,
                currentUrl = "https://look.thisiscm.com/0511657136/8096_500.html",
                firstPageUrl = "https://look.thisiscm.com/0511657136/8096_500.html",
                nextChapterUrl = null
            )
        )

        val lastChapterEndDirHtml = buildLookPage(
            title = "第500章 大結局 (2/2)",
            paragraphs = listOf("最終章的最後一段正文。"),
            prevHref = "/0511657136/8096_500.html",
            nextHref = "/0511657136/dir"
        )
        assertNull(
            WebNovelParser.findNextSameChapterPageUrl(
                html = lastChapterEndDirHtml,
                currentUrl = "https://look.thisiscm.com/0511657136/8096_500_2.html",
                firstPageUrl = "https://look.thisiscm.com/0511657136/8096_500.html",
                nextChapterUrl = null
            )
        )

        val lastChapterPage1Html = buildLookPage(
            title = "第500章 大結局 (1/2)",
            paragraphs = listOf("最終章第一頁正文。"),
            prevHref = "/0511657136/8096_499.html",
            nextHref = "/0511657136/8096_500_2.html"
        )
        assertEquals(
            "https://look.thisiscm.com/0511657136/8096_500_2.html",
            WebNovelParser.findNextSameChapterPageUrl(
                html = lastChapterPage1Html,
                currentUrl = "https://look.thisiscm.com/0511657136/8096_500.html",
                firstPageUrl = "https://look.thisiscm.com/0511657136/8096_500.html",
                nextChapterUrl = null
            )
        )
    }

    @Test
    fun testSinglePageSitesReturnNull() {
        val piaotiaHtml = """
            <html><body><div class="mainbody">
              <h1>第一章 測試</h1>
              <div class="bottomlink"><a href="1881422.html">下一章</a></div>
            </div></body></html>
        """.trimIndent()
        assertNull(
            WebNovelParser.findNextSameChapterPageUrl(
                piaotiaHtml,
                "https://www.piaotia.com/html/3/3759/1881421.html",
                "https://www.piaotia.com/html/3/3759/1881421.html",
                "https://www.piaotia.com/html/3/3759/1881422.html"
            )
        )

        val ixdzsHtml = """
            <html><body>
              <article class="page-content"><h2>第300章</h2><section><p>正文。</p></section></article>
              <div class="chapter-act"><a href="/read/645209/p301.html" class="chapter-paging chapter-next">下一章</a></div>
            </body></html>
        """.trimIndent()
        assertNull(
            WebNovelParser.findNextSameChapterPageUrl(
                ixdzsHtml,
                "https://ixdzs.tw/read/645209/p300.html",
                "https://ixdzs.tw/read/645209/p300.html",
                "https://ixdzs.tw/read/645209/p301.html"
            )
        )
    }

    @Test
    fun testExplicitNextPageButtonTextAndMirrorDomainMatch() {
        val explicitPageHtml = """
            <html><body>
              <h1>第5章 奇遇</h1>
              <div id="content"><p>這是一段足夠長的小說正文內容段落測試。</p></div>
              <div class="nav"><a href="/book/ch5_part2.html">下一頁</a></div>
            </body></html>
        """.trimIndent()
        assertEquals(
            "https://example.com/book/ch5_part2.html",
            WebNovelParser.findNextSameChapterPageUrl(
                explicitPageHtml,
                "https://example.com/book/ch5.html",
                "https://example.com/book/ch5.html",
                "https://example.com/book/ch6.html"
            )
        )

        // 鏡像網域跳轉（look.thisiscm.com -> www.novel543.com）仍能比對 nextChapterUrl 停止
        val mirrorPage2Html = buildLookPage(
            title = "第1章 重生楊過，簽到系統 (2/2)",
            paragraphs = listOf("第二頁正文。"),
            prevHref = "/0511657136/8096_1.html",
            nextHref = "/0511657136/8096_2.html"
        )
        assertNull(
            WebNovelParser.findNextSameChapterPageUrl(
                mirrorPage2Html,
                "https://www.novel543.com/0511657136/8096_1_2.html",
                "https://www.novel543.com/0511657136/8096_1.html",
                "https://look.thisiscm.com/0511657136/8096_2.html"
            )
        )
    }

    @Test
    fun testInlineScriptFallbackAndLoopMaxPagesProtection() = runBlocking {
        val scriptOnlyHtml = """
            <html><head><title>第1章 (1/2)</title></head><body>
              <h1>第1章 (1/2)</h1>
              <div class="content"><p>這裡有足夠長的段落文字內容用於測試備援。</p></div>
              <script> var nextUrl = '/0511657136/8096_1_2.html'; </script>
            </body></html>
        """.trimIndent()
        assertEquals(
            "https://look.thisiscm.com/0511657136/8096_1_2.html",
            WebNovelParser.findNextSameChapterPageUrl(
                scriptOnlyHtml,
                "https://look.thisiscm.com/0511657136/8096_1.html",
                "https://look.thisiscm.com/0511657136/8096_1.html",
                "https://look.thisiscm.com/0511657136/8096_2.html"
            )
        )

        // maxPages 上限保護
        var pageCounter = 1
        val loopRes = WebNovelFetcher.fetchAndMergeChapterPages(
            initialHtml = buildLookPage("第1章 (1/10)", listOf("第1頁正文段落夠長。"), "/0511657136/8096_1.html", "/0511657136/8096_1_2.html"),
            initialUrl = "https://look.thisiscm.com/0511657136/8096_1.html",
            fallbackTitle = "第1章",
            nextChapterUrl = "https://look.thisiscm.com/0511657136/8096_2.html",
            maxPages = 3
        ) { url ->
            pageCounter++
            val next = "/0511657136/8096_1_${pageCounter + 1}.html"
            val html = buildLookPage("第1章 ($pageCounter/10)", listOf("第${pageCounter}頁正文段落夠長。"), "/0511657136/8096_1.html", next)
            WebHtmlFetchResult.Success(html, url)
        }
        val loopSuccess = loopRes as WebNovelFetcher.MultiPageChapterResult.Success
        assertEquals(3, loopSuccess.pageCount)
    }

    @Test
    fun testVerificationAndRetryBehavior() = runBlocking {
        val page1 = buildLookPage("第1章 (1/2)", listOf("第一頁正文段落夠長。"), "/0511657136/8096_1.html", "/0511657136/8096_1_2.html")
        val page2 = buildLookPage("第1章 (2/2)", listOf("第二頁正文段落夠長。"), "/0511657136/8096_1.html", "/0511657136/8096_2.html")

        // 1. 第 2 頁遇驗證不可回傳半章
        val verifyRes = WebNovelFetcher.fetchAndMergeChapterPages(
            initialHtml = page1,
            initialUrl = "https://look.thisiscm.com/0511657136/8096_1.html",
            fallbackTitle = "第1章",
            nextChapterUrl = "https://look.thisiscm.com/0511657136/8096_2.html"
        ) { url ->
            WebHtmlFetchResult.NeedsInteractiveWebView(url, "Cloudflare")
        }
        assertTrue(verifyRes is WebNovelFetcher.MultiPageChapterResult.NeedsInteractiveVerification)

        // 2. 第 2 頁暫時錯誤會重試一次並成功
        var attempts = 0
        val retryOk = WebNovelFetcher.fetchAndMergeChapterPages(
            initialHtml = page1,
            initialUrl = "https://look.thisiscm.com/0511657136/8096_1.html",
            fallbackTitle = "第1章",
            nextChapterUrl = "https://look.thisiscm.com/0511657136/8096_2.html"
        ) { url ->
            attempts++
            if (attempts == 1) WebHtmlFetchResult.Error("timeout") else WebHtmlFetchResult.Success(page2, url)
        }
        assertTrue(retryOk is WebNovelFetcher.MultiPageChapterResult.Success)
        assertEquals(2, attempts)

        // 3. 重試後仍失敗回傳 Error
        val retryFail = WebNovelFetcher.fetchAndMergeChapterPages(
            initialHtml = page1,
            initialUrl = "https://look.thisiscm.com/0511657136/8096_1.html",
            fallbackTitle = "第1章",
            nextChapterUrl = "https://look.thisiscm.com/0511657136/8096_2.html"
        ) {
            WebHtmlFetchResult.Error("HTTP 500")
        }
        assertTrue(retryFail is WebNovelFetcher.MultiPageChapterResult.Error)
    }

    @Test
    fun testHasIncompletePageIndicator() {
        assertTrue(WebNovelParser.hasIncompletePageIndicator("第1章 重生楊過，簽到系統 (1/2)"))
        assertTrue(WebNovelParser.hasIncompletePageIndicator("第1章 重生楊過，簽到系統（2/3）"))
        assertFalse(WebNovelParser.hasIncompletePageIndicator("第1章 重生楊過，簽到系統 (2/2)"))
        assertFalse(WebNovelParser.hasIncompletePageIndicator("第1章 重生楊過，簽到系統"))
    }

    @Test
    fun testSchemeFallbackOrder() = runBlocking {
        // 1. https 成功時不嘗試 http
        val tried1 = mutableListOf<String>()
        val res1 = WebNovelFetcher.fetchHtmlWithSchemeFallback("look.thisiscm.com/0511657136") { u ->
            tried1.add(u)
            WebHtmlFetchResult.Success("<html>ok</html>", u)
        }
        assertTrue(res1 is WebHtmlFetchResult.Success)
        assertEquals(listOf("https://look.thisiscm.com/0511657136"), tried1)

        // 2. https 回傳 NeedsInteractiveWebView 時直接回傳，不降級到 http
        val tried2 = mutableListOf<String>()
        val res2 = WebNovelFetcher.fetchHtmlWithSchemeFallback("look.thisiscm.com/0511657136") { u ->
            tried2.add(u)
            WebHtmlFetchResult.NeedsInteractiveWebView(u, "Cloudflare")
        }
        assertTrue(res2 is WebHtmlFetchResult.NeedsInteractiveWebView)
        assertEquals(listOf("https://look.thisiscm.com/0511657136"), tried2)

        // 3. https 失敗、http 成功時依序測試並回傳 http 結果
        val tried3 = mutableListOf<String>()
        val res3 = WebNovelFetcher.fetchHtmlWithSchemeFallback("example.com/book") { u ->
            tried3.add(u)
            if (u.startsWith("https://")) WebHtmlFetchResult.Error("TLS handshake failed")
            else WebHtmlFetchResult.Success("<html>http ok</html>", u)
        }
        assertTrue(res3 is WebHtmlFetchResult.Success)
        assertEquals(listOf("https://example.com/book", "http://example.com/book"), tried3)

        // 4. 兩者皆失敗時都嘗試過且回傳 Error
        val tried4 = mutableListOf<String>()
        val res4 = WebNovelFetcher.fetchHtmlWithSchemeFallback("example.com/book") { u ->
            tried4.add(u)
            WebHtmlFetchResult.Error("failed: $u")
        }
        assertTrue(res4 is WebHtmlFetchResult.Error)
        assertEquals(listOf("https://example.com/book", "http://example.com/book"), tried4)

        // 5. 明確指定 http:// 失敗時只試一次，不擅自改為 https://
        val tried5 = mutableListOf<String>()
        val res5 = WebNovelFetcher.fetchHtmlWithSchemeFallback("http://example.com/book") { u ->
            tried5.add(u)
            WebHtmlFetchResult.Error("failed")
        }
        assertTrue(res5 is WebHtmlFetchResult.Error)
        assertEquals(listOf("http://example.com/book"), tried5)
    }

    @Test
    fun testFooterWarmTipRemovedWithFollowingParagraphs() {
        val html = """
            <html><head><title>第1章</title></head><body>
              <h1>第1章</h1>
              <div class="content">
                <p>這是第一段正文，內容足夠長。</p>
                <p>這是第二段正文，內容也足夠長。</p>
                <p><span>溫馨提示：</span>網站已改版，請記得收藏新網址。</p>
                <p>第二行提示，與正文無關。</p>
              </div>
            </body></html>
        """.trimIndent()
        val ch = WebNovelParser.parseChapter(html, "https://www.novel543.com/0511657136/8096_1.html")
        assertEquals(listOf("這是第一段正文，內容足夠長。", "這是第二段正文，內容也足夠長。"), ch.bodyParagraphs)

        val inline = """
            <html><body><h1>第2章</h1><div class="content">
              <p>正文最後一句。溫馨提示：請加入書架。</p>
            </div></body></html>
        """.trimIndent()
        val ch2 = WebNovelParser.parseChapter(inline, "https://www.novel543.com/0511657136/8096_2.html")
        assertEquals(listOf("正文最後一句。"), ch2.bodyParagraphs)
    }
}
