package com.novel.reader.util

import com.novel.reader.model.BookMetadata
import com.novel.reader.model.Chapter
import com.novel.reader.model.ChapterContent
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode
import java.net.URI
import java.nio.charset.Charset

data class ParsedWebChapterRef(
    val volumeIndex: Int,
    val volumeName: String,
    val chapterNumber: Int,
    val title: String,
    val url: String
)

data class ParsedWebBook(
    val title: String,
    val chapters: List<ParsedWebChapterRef>,
    val sourceUrl: String,
    val metadata: BookMetadata = BookMetadata(title = title)
)

/**
 * 網頁小說 HTML 解析器：
 * - 專屬支援：飄天文學 (piaotia.com)、小說狂人 (czbooks.net)、UU看書 (uukanshu.cc)、愛下電子書 (ixdzs.tw)
 * - 通用啟發式備援：適用多數靜態／動態中文小說網站
 * - 自動偵測編碼 (UTF-8 / GB18030 / GBK / Big5) 並過濾網站廣告字句
 */
object WebNovelParser {

    private val CHARSET_HEADER_REGEX = Regex("""charset\s*=\s*["']?([a-zA-Z0-9_\-]+)""", RegexOption.IGNORE_CASE)
    private val META_CHARSET_REGEX = Regex("""<meta[^>]+charset\s*=\s*["']?([a-zA-Z0-9_\-]+)""", RegexOption.IGNORE_CASE)
    private val NON_HTTP_SCHEME_REGEX = Regex("""^[a-zA-Z][a-zA-Z0-9+.-]*:(?://|[^0-9])""")

    private val NAV_LINK_BLACKLIST = setOf(
        "首頁", "首页", "返回首頁", "返回首页", "書架", "书架", "我的書架", "我的书架",
        "加入書架", "加入书架", "加入書籤", "加入书签", "推薦本書", "推荐本书", "收藏本書", "收藏本书",
        "上一章", "下一章", "上一頁", "上一页", "下一頁", "下一页", "返回目錄", "返回目录", "目錄", "目录",
        "返回書頁", "返回书页", "書籍介紹", "书籍介绍", "登入", "登录", "註冊", "注册", "排行榜", "排行",
        "全本", "分類", "分类", "搜尋", "搜索", "聯絡我們", "联系我们", "章節報錯", "章节报错",
        "返回頂部", "返回顶部", "繁體中文", "简体中文", "最新章節", "最新章节"
    )

    private val AD_TEXT_PATTERNS = listOf(
        Regex("""\{?\s*飘天文学[^\n]*?(?:感谢|动力|piaotia)[^\n]*\}?""", RegexOption.IGNORE_CASE),
        Regex("""\{?\s*飄天文學[^\n]*?(?:感謝|動力|piaotia)[^\n]*\}?""", RegexOption.IGNORE_CASE),
        Regex("""(?:www\.)?(?:piaotia|czbooks|uukanshu|ixdzs)\.[a-z]+""", RegexOption.IGNORE_CASE),
        Regex("""^.*愛下電子書.*$"""),
        Regex("""^.*(?:請收藏本站|请收藏本站|天才一秒記住|天才一秒记住|一秒記住|一秒记住).*$"""),
        Regex("""^.*(?:章節報錯|章节报错|點此舉報|点此举报|手機用戶請瀏覽|手机用户请浏览).*$"""),
        Regex("""^.*(?:本章未完|請點擊下一頁繼續閱讀|请点击下一页继续阅读|請點選下一頁).*$"""),
        Regex("""^.*(?:喜歡.*請大家收藏|喜欢.*请大家收藏|更新速度全網最快|更新速度全网最快).*$"""),
        Regex("""^.*(?:最新章節地址|最新章节地址|全文閱讀地址|全文阅读地址).*$"""),
        Regex("""^.*(?:溫馨提示|温馨提示).*(?:加入書架|加入书架|收藏|找不到).*$"""),
        Regex("""^[\s;；,，·•\-_=*~]+$""")
    )

    private val FOOTER_TIP_REGEX = Regex("""[\[【(（]?\s*(?:溫馨提示|温馨提示)\s*[\]】)）]?\s*[:：]""")

    private val PAGE_FRACTION_REGEX = Regex("""[\(（\[【]\s*(\d+)\s*/\s*(\d+)\s*[\)）\]】]""")
    private val TRAILING_PAGE_FRACTION_REGEX = Regex("""\s*[\(（\[【]\s*\d+\s*/\s*\d+\s*[\)）\]】]\s*$""")
    private val INLINE_NEXT_URL_REGEX = Regex("""(?:var\s+nextUrl|next_page)\s*=\s*['"]([^'"]+)['"]""", RegexOption.IGNORE_CASE)
    private val CHAPTER_EXT_REGEX = Regex("""\.(?:html?|shtml|php)$""", RegexOption.IGNORE_CASE)
    private val SUBPAGE_SUFFIX_REGEX = Regex("""^(.*)[_\-/](\d+)$""")
    private val EXPLICIT_NEXT_PAGE_TEXTS = setOf("下一頁", "下一页", "下頁", "下页", "繼續閱讀", "继续阅读")
    private val CHAPTER_NEXT_TEXTS = setOf("下一章", "下章")
    private val NON_NEXT_NAV_TEXTS = setOf("上一章", "上章", "上一頁", "上一页", "上頁", "上页", "目錄", "目录", "返回目錄", "返回目录", "首頁", "首页", "書頁", "书页")

    private val TITLE_SUFFIX_PATTERNS = listOf(
        Regex("""最新章節.*$"""),
        Regex("""最新章节.*$"""),
        Regex("""全文閱讀.*$"""),
        Regex("""全文阅读.*$"""),
        Regex("""無彈窗.*$"""),
        Regex("""无弹窗.*$"""),
        Regex("""目錄.*$"""),
        Regex("""目录.*$"""),
        Regex("""\s*[-_|｜]\s*(?:飄天文學|飘天文学|PT文學|PT文学|小說狂人|小说狂人|UU看書|UU看书|愛下電子書|czbooks|uukanshu|ixdzs).*$""", RegexOption.IGNORE_CASE),
        Regex("""\s*[-_|｜]\s*[^-_｜|]*小說網.*$"""),
        Regex("""\s*[-_|｜]\s*[^-_｜|]*小说网.*$""")
    )

    /**
     * 依輸入網址產生候選的 http/https 網址清單：
     * - 已指定 http:// 或 https:// 時保留原協定（不擅自切換）
     * - 未指定協定時（例如 look.thisiscm.com/0511657136）依序回傳 https:// 與 http://
     */
    fun buildCandidateUrls(rawUrl: String): List<String> {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty() || trimmed.any { it.isWhitespace() }) return emptyList()

        val lower = trimmed.lowercase()
        if (lower.startsWith("http://") || lower.startsWith("https://")) {
            val host = WebAdBlocker.extractHost(trimmed) ?: return emptyList()
            if (!isValidHostOrIp(host)) return emptyList()
            return listOf(trimmed)
        }

        val body = if (trimmed.startsWith("//")) trimmed.removePrefix("//") else trimmed
        if (body.isEmpty() || NON_HTTP_SCHEME_REGEX.containsMatchIn(body)) return emptyList()

        val host = WebAdBlocker.extractHost("https://$body") ?: return emptyList()
        if (!isValidHostOrIp(host)) return emptyList()
        return listOf("https://$body", "http://$body")
    }

    private fun isValidHostOrIp(host: String): Boolean {
        val h = host.trim().lowercase()
        if (h.isEmpty()) return false
        if (h == "localhost") return true
        if (h.startsWith(".") || h.endsWith(".") || h.contains("..")) return false
        return h.contains('.')
    }

    /**
     * 判斷是否為支援的網頁小說網址（支援省略 https:// 或 http:// 的一般網址，且非 GitHub 專案/檔案連結）
     */
    fun isWebNovelUrl(url: String): Boolean {
        if (buildCandidateUrls(url).isEmpty()) return false
        if (GitHubHelper.parseUrl(url) != null) return false
        return true
    }

    /**
     * 偵測是否為 Cloudflare 或人機驗證/攔截頁面
     */
    fun isChallengePage(html: String, httpCode: Int = 200): Boolean {
        if (httpCode == 403 || httpCode == 503 || httpCode == 429) {
            if (html.isBlank()) return true
        }
        val head = html.take(4000).lowercase()
        val hasCfTitle = head.contains("<title>just a moment") ||
                head.contains("<title>attention required") ||
                head.contains("<title>access denied") ||
                head.contains("checking your browser") ||
                head.contains("verify you are human")
        val hasCfChallenge = head.contains("cf-browser-verification") ||
                head.contains("cf_chl_opt") ||
                head.contains("/cdn-cgi/challenge-platform/h/") ||
                head.contains("challenge-running") ||
                head.contains("turnstile")
        return hasCfTitle || (httpCode >= 400 && hasCfChallenge)
    }

    /**
     * 依 HTTP Content-Type 與 HTML meta 標籤自動偵測編碼（GBK/GB2312 統一以超集 GB18030 解碼避免缺字）
     */
    fun decodeHtmlBytes(bytes: ByteArray, contentTypeHeader: String? = null): String {
        val headerCharset = contentTypeHeader?.let { CHARSET_HEADER_REGEX.find(it)?.groupValues?.get(1) }
        val headAscii = String(bytes, 0, minOf(bytes.size, 4096), Charsets.ISO_8859_1)
        val metaCharset = META_CHARSET_REGEX.find(headAscii)?.groupValues?.get(1)

        val chosenName = normalizeCharsetName(metaCharset ?: headerCharset)
        val charset = try {
            Charset.forName(chosenName)
        } catch (_: Exception) {
            Charsets.UTF_8
        }
        return String(bytes, charset)
    }

    private fun normalizeCharsetName(raw: String?): String {
        val lower = raw?.trim()?.lowercase() ?: return "UTF-8"
        return when {
            lower == "gbk" || lower == "gb2312" || lower == "gb18030" || lower == "cp936" -> "GB18030"
            lower == "big5" || lower == "big5-hkscs" || lower == "cp950" -> "Big5"
            lower == "utf8" || lower == "utf-8" -> "UTF-8"
            else -> raw.trim()
        }
    }

    /**
     * 解析書籍目錄頁 HTML，抽出書名與所有章節連結。
     * [catalogHtml] 為網站另以 AJAX 提供的完整章節清單片段（目前只有愛下電子書需要，見 [ixdzsCatalogRequest]）。
     */
    fun parseToc(html: String, baseUrl: String, catalogHtml: String? = null): ParsedWebBook {
        val doc = Jsoup.parse(html, baseUrl)
        val host = WebAdBlocker.extractHost(baseUrl) ?: ""

        val title = extractBookTitle(doc, baseUrl, host)
        val metadata = extractBookMetadata(doc, title, host)
        val chapters = when {
            host.contains("piaotia") -> parsePiaotiaToc(doc)
            host.contains("czbooks") -> parseCzbooksToc(doc)
            host.contains("uukanshu") -> parseUukanshuToc(doc)
            isIxdzsHost(host) -> parseIxdzsToc(doc, baseUrl, catalogHtml)
            else -> emptyList()
        }.ifEmpty {
            parseGenericToc(doc, baseUrl)
        }

        return ParsedWebBook(
            title = title,
            chapters = chapters,
            sourceUrl = baseUrl,
            metadata = metadata
        )
    }

    private fun extractBookMetadata(doc: Document, title: String, host: String): BookMetadata {
        val rawAuthor = listOfNotNull(
            doc.selectFirst("meta[property=og:novel:author]")?.attr("content"),
            doc.selectFirst("meta[name=author]")?.attr("content"),
            doc.selectFirst("span.author a, .author a, .author, .bookinfo .author, .booktag .red")?.text()
        ).firstOrNull { it.isNotBlank() } ?: ""

        val author = rawAuthor
            .replace(Regex("""^(?:作者|著)[：:\s]*"""), "")
            .trim()
            .take(40)

        val category = listOfNotNull(
            doc.selectFirst("meta[property=og:novel:category]")?.attr("content"),
            doc.selectFirst(".category a, .category, .nav-category a")?.text()
        ).firstOrNull { it.isNotBlank() }?.trim()?.take(30) ?: ""

        val status = listOfNotNull(
            doc.selectFirst("meta[property=og:novel:status]")?.attr("content"),
            doc.selectFirst(".state, .status")?.text()
        ).firstOrNull { it.isNotBlank() }?.trim()?.take(30) ?: ""

        val description = listOfNotNull(
            doc.selectFirst(".description, #intro, .intro, .bookintro, .book-intro")?.text(),
            doc.selectFirst("meta[property=og:description]")?.attr("content"),
            doc.selectFirst("meta[name=description]")?.attr("content")
        ).map { it.replace('\u00A0', ' ').trim() }
            .firstOrNull { it.isNotBlank() }
            ?.take(300) ?: ""

        val tags = linkedSetOf<String>()
        doc.select(".hashtag a, .tags a, .tag a, .booktag span").forEach { el ->
            val t = el.text().removePrefix("#").trim()
            if (t.length in 1..20 && t != title && t != author) {
                tags.add(t)
            }
        }
        if (tags.isEmpty() && host.isNotBlank()) {
            val siteLabel = when {
                host.contains("piaotia") -> "飄天文學"
                host.contains("czbooks") -> "小說狂人"
                host.contains("uukanshu") -> "UU看書"
                isIxdzsHost(host) -> "愛下電子書"
                else -> host
            }
            tags.add(siteLabel)
        }

        return BookMetadata(
            title = title,
            author = author,
            series = category,
            era = status,
            description = description,
            tags = tags.take(8)
        )
    }

    private fun extractBookTitle(doc: Document, baseUrl: String, host: String): String {
        val candidates = mutableListOf<String>()
        when {
            host.contains("czbooks") -> {
                doc.selectFirst("span.title, div.info .title, h1.title")?.text()?.let { candidates.add(it) }
            }
            host.contains("uukanshu") -> {
                doc.selectFirst("h1.booktitle, .bookinfo h1, h1")?.text()?.let { candidates.add(it) }
            }
            host.contains("piaotia") -> {
                doc.selectFirst("div.title h1, h1")?.text()?.let { candidates.add(it) }
            }
        }
        doc.selectFirst("meta[property=og:novel:book_name]")?.attr("content")?.let { candidates.add(it) }
        doc.selectFirst("meta[property=og:title]")?.attr("content")?.let { candidates.add(it) }
        doc.selectFirst("h1")?.text()?.let { candidates.add(it) }
        doc.title().takeIf { it.isNotBlank() }?.let { candidates.add(it) }

        for (raw in candidates) {
            val cleaned = cleanBookTitle(raw)
            if (cleaned.isNotBlank() && cleaned.length <= 60) {
                return cleaned
            }
        }
        return try {
            val uri = URI(baseUrl)
            val seg = uri.path.trimEnd('/').substringAfterLast('/')
            seg.ifBlank { uri.host ?: "網路小說" }
        } catch (_: Exception) {
            "網路小說"
        }
    }

    fun cleanBookTitle(raw: String): String {
        var text = raw.trim()
            .removePrefix("《")
            .removeSuffix("》")
            .trim()
        // 處理像 "奥术神座最新章节,奥术神座无弹窗全文阅读_飘天文学"
        if (text.contains(",")) {
            text = text.substringBefore(",").trim()
        }
        for (pattern in TITLE_SUFFIX_PATTERNS) {
            text = pattern.replace(text, "").trim()
        }
        return text.removePrefix("《").removeSuffix("》").trim()
    }

    private fun parsePiaotiaToc(doc: Document): List<ParsedWebChapterRef> {
        val result = mutableListOf<ParsedWebChapterRef>()
        val seen = HashSet<String>()
        var volIndex = 1
        var volName = "正文"
        var chapNum = 1

        // 飄天目錄結構：div.centent / div.centtbody 內的 div.list / div.centertitle (卷名) 與 ul > li > a (章節)
        val container = doc.selectFirst("div.centent, div.centtbody, div.mainbody") ?: doc.body()
        for (el in container.select("div.list, div.centertitle, li.title, li > a[href]")) {
            if (el.tagName().equals("a", ignoreCase = true)) {
                val absUrl = el.absUrl("href").trim()
                val text = el.text().trim()
                if (absUrl.isBlank() || text.isBlank()) continue
                if (!absUrl.lowercase().endsWith(".html") && !absUrl.lowercase().endsWith(".htm")) continue
                if (absUrl.lowercase().endsWith("index.html")) continue
                if (text in NAV_LINK_BLACKLIST) continue
                if (seen.add(absUrl)) {
                    result.add(
                        ParsedWebChapterRef(
                            volumeIndex = volIndex,
                            volumeName = volName,
                            chapterNumber = chapNum++,
                            title = text,
                            url = absUrl
                        )
                    )
                }
            } else {
                val vText = el.text().trim()
                if (vText.isNotBlank() && vText.length <= 40) {
                    if (result.isNotEmpty()) volIndex++
                    volName = vText
                }
            }
        }
        return result
    }

    private fun parseCzbooksToc(doc: Document): List<ParsedWebChapterRef> {
        val result = mutableListOf<ParsedWebChapterRef>()
        val seen = HashSet<String>()
        var volIndex = 1
        var volName = "正文"
        var chapNum = 1

        val listItems = doc.select("ul.chapter-list > li, #chapter-list > li, .chapter-list li")
        for (li in listItems) {
            if (li.hasClass("volume")) {
                val vText = li.text().trim()
                if (vText.isNotBlank()) {
                    if (result.isNotEmpty()) volIndex++
                    volName = vText
                }
                continue
            }
            val a = li.selectFirst("a[href]") ?: continue
            val absUrl = a.absUrl("href").trim()
            val text = a.text().trim()
            if (absUrl.isBlank() || text.isBlank() || text in NAV_LINK_BLACKLIST) continue
            if (seen.add(absUrl)) {
                result.add(
                    ParsedWebChapterRef(
                        volumeIndex = volIndex,
                        volumeName = volName,
                        chapterNumber = chapNum++,
                        title = text,
                        url = absUrl
                    )
                )
            }
        }
        return result
    }

    private fun parseUukanshuToc(doc: Document): List<ParsedWebChapterRef> {
        val result = mutableListOf<ParsedWebChapterRef>()
        val seen = HashSet<String>()
        var volIndex = 1
        var volName = "正文"
        var chapNum = 1

        val container = doc.selectFirst("#list-chapterAll, dl.chapterlist, div.booklist, #chapterList")
        if (container != null) {
            for (el in container.select("dt, dd > a[href], li > a[href]")) {
                if (el.tagName().equals("dt", ignoreCase = true)) {
                    val vText = el.text().trim()
                    if (vText.isNotBlank() && !vText.contains("最新")) {
                        if (result.isNotEmpty()) volIndex++
                        volName = vText
                    }
                    continue
                }
                val absUrl = el.absUrl("href").trim()
                val text = el.text().trim()
                if (absUrl.isBlank() || text.isBlank() || text in NAV_LINK_BLACKLIST) continue
                if (seen.add(absUrl)) {
                    result.add(
                        ParsedWebChapterRef(
                            volumeIndex = volIndex,
                            volumeName = volName,
                            chapterNumber = chapNum++,
                            title = text,
                            url = absUrl
                        )
                    )
                }
            }
        }
        return result
    }

    private val IXDZS_BOOK_URL_REGEX = Regex("""^(https?://[^/]+)/read/(\d+)(?:/|/index\.html)?(?:[?#].*)?$""", RegexOption.IGNORE_CASE)
    private val IXDZS_CHAPTER_PATH_REGEX = Regex("""/read/(\d+)/p(\d+)\.html""", RegexOption.IGNORE_CASE)

    fun isIxdzsHost(host: String): Boolean = host == "ixdzs.tw" || host.contains("ixdzs")

    /**
     * 愛下電子書的目錄頁只內嵌「最新 20 章」與一份抽樣目錄（前幾十章連續，之後每隔 27 章抽一章）；
     * 完整章節清單要等使用者按「查看完整章節目錄」才由 `POST {origin}/novel/html`（表單 bid=書號）載入。
     * 回傳 (請求網址, 書號)；不是愛下電子書的目錄頁則回傳 null。
     */
    fun ixdzsCatalogRequest(pageUrl: String): Pair<String, String>? {
        val m = IXDZS_BOOK_URL_REGEX.matchEntire(pageUrl.trim()) ?: return null
        if (!isIxdzsHost(WebAdBlocker.extractHost(pageUrl) ?: return null)) return null
        return "${m.groupValues[1]}/novel/html" to m.groupValues[2]
    }

    /**
     * 愛下電子書章節網址為 /read/書號/p章序.html，以章序遞增排序（站上標題的章號偶有手誤，不能拿來排序）。
     * 有 [catalogHtml]（完整清單）就用它；否則退回頁面內嵌的抽樣目錄，那份是不完整的。
     */
    private fun parseIxdzsToc(doc: Document, baseUrl: String, catalogHtml: String?): List<ParsedWebChapterRef> {
        val bookId = IXDZS_BOOK_URL_REGEX.matchEntire(baseUrl.trim())?.groupValues?.get(2)
            ?: IXDZS_CHAPTER_PATH_REGEX.find(baseUrl)?.groupValues?.get(1)
        val links: List<Element> = if (!catalogHtml.isNullOrBlank()) {
            Jsoup.parseBodyFragment(catalogHtml, baseUrl).select("a[href]")
        } else {
            doc.select("ul.u-chapter a[href]")
        }

        val byOrder = sortedMapOf<Int, Pair<String, String>>()
        for (a in links) {
            val absUrl = a.absUrl("href").trim()
            val m = IXDZS_CHAPTER_PATH_REGEX.find(absUrl) ?: continue
            if (bookId != null && m.groupValues[1] != bookId) continue
            val text = a.text().trim()
            if (text.isBlank()) continue
            byOrder.putIfAbsent(m.groupValues[2].toInt(), text to absUrl)
        }
        return byOrder.values.mapIndexed { idx, (title, url) ->
            ParsedWebChapterRef(
                volumeIndex = 1,
                volumeName = "正文",
                chapterNumber = idx + 1,
                title = title,
                url = url
            )
        }
    }

    /**
     * 通用目錄啟發式解析：找出頁面中章節連結最密集的容器並按順序抽出
     */
    private fun parseGenericToc(doc: Document, baseUrl: String): List<ParsedWebChapterRef> {
        val baseHost = WebAdBlocker.extractHost(baseUrl) ?: ""
        val candidates = doc.select("ul, dl, ol, div.list, div.chapter-list, div#list, div.box_con")

        var bestLinks: List<Pair<String, String>> = emptyList()
        for (container in candidates) {
            val links = extractValidChapterLinks(container, baseHost)
            if (links.size > bestLinks.size) {
                bestLinks = links
            }
        }

        if (bestLinks.size < 3) {
            bestLinks = extractValidChapterLinks(doc.body(), baseHost)
        }

        return bestLinks.mapIndexed { idx, (title, url) ->
            ParsedWebChapterRef(
                volumeIndex = 1,
                volumeName = "正文",
                chapterNumber = idx + 1,
                title = title,
                url = url
            )
        }
    }

    private fun extractValidChapterLinks(container: Element, baseHost: String): List<Pair<String, String>> {
        val result = mutableListOf<Pair<String, String>>()
        val seen = HashSet<String>()
        for (a in container.select("a[href]")) {
            val rawHref = a.attr("href").trim()
            if (rawHref.isEmpty() || rawHref.startsWith("#") || rawHref.startsWith("javascript:", true)) continue
            val absUrl = a.absUrl("href").trim()
            if (!absUrl.startsWith("http://") && !absUrl.startsWith("https://")) continue
            val linkHost = WebAdBlocker.extractHost(absUrl) ?: continue
            if (baseHost.isNotBlank() && linkHost != baseHost && !linkHost.endsWith(".$baseHost")) continue
            if (WebAdBlocker.isAdUrl(absUrl)) continue

            val text = a.text().trim()
            if (text.length < 2 || text.length > 80) continue
            if (text in NAV_LINK_BLACKLIST) continue
            val lowerUrl = absUrl.lowercase()
            if (lowerUrl.contains("bookcase") || lowerUrl.contains("uservote") ||
                lowerUrl.contains("login") || lowerUrl.contains("register") ||
                lowerUrl.contains("newmessage") || lowerUrl.contains("search")) {
                continue
            }

            if (seen.add(absUrl)) {
                result.add(text to absUrl)
            }
        }
        return result
    }

    /**
     * 解析單一章節網頁 HTML 為乾淨的 ChapterContent（只含標題與正文段落，自動去除廣告與導航列）
     */
    fun parseChapter(html: String, pageUrl: String, fallbackTitle: String = ""): ChapterContent {
        val doc = Jsoup.parse(html, pageUrl)
        val host = WebAdBlocker.extractHost(pageUrl) ?: ""

        val title = extractChapterTitle(doc, host, fallbackTitle)
        val rawParagraphs = when {
            host.contains("piaotia") -> parsePiaotiaChapterBody(doc)
            host.contains("czbooks") -> parseCzbooksChapterBody(doc)
            host.contains("uukanshu") -> parseUukanshuChapterBody(doc)
            isIxdzsHost(host) -> parseIxdzsChapterBody(doc)
            else -> emptyList()
        }.ifEmpty {
            parseGenericChapterBody(doc)
        }

        val cleanedParagraphs = truncateFooterTip(rawParagraphs.map { cleanParagraphText(it) })
            .filter { it.isNotBlank() && !isAdParagraph(it) }

        return ChapterContent(
            title = title.ifBlank { fallbackTitle.ifBlank { "章節" } },
            bodyParagraphs = cleanedParagraphs,
            workRecords = emptyList(),
            rawMarkdown = ""
        )
    }

    private fun extractChapterTitle(doc: Document, host: String, fallbackTitle: String): String {
        val raw = when {
            host.contains("czbooks") -> doc.selectFirst("div.name, .chapter-detail .name, h1")?.text()
            host.contains("uukanshu") -> doc.selectFirst("h1.readTitle, .bookname h1, h1")?.text()
            isIxdzsHost(host) -> doc.selectFirst("article.page-content > h2, article h2")?.text()
            host.contains("piaotia") -> {
                val h1 = doc.selectFirst("h1")?.clone()
                h1?.select("a")?.remove() // 飄天 H1 內會包著書名連結 <a href="...">書名</a>
                h1?.text()?.trim()?.ifBlank { doc.selectFirst("h1")?.text() }
            }
            else -> doc.selectFirst("h1, .chapter-title, .bookname h1")?.text()
        }?.trim()

        if (!raw.isNullOrBlank()) return raw
        if (fallbackTitle.isNotBlank()) return fallbackTitle
        return doc.title().substringBefore("_").substringBefore("-").trim().ifBlank { "章節" }
    }

    private fun parsePiaotiaChapterBody(doc: Document): List<String> {
        val explicit = doc.selectFirst("div#content, div.content")
        if (explicit != null) {
            return extractParagraphsFromElement(explicit)
        }

        // 飄天常見版型：正文直接寫在 H1 同層的 div.mainbody 或 body 內，夾在 .toplink / 廣告 table 與 .bottomlink 之間
        val h1 = doc.selectFirst("h1")
        val parent = h1?.parent()?.clone() ?: doc.body().clone()
        parent.select(
            "script, style, noscript, iframe, h1, table, center, " +
                    "#guild, #shop, .toplink, .bottomlink, #feit2, #Commenddiv, " +
                    "div[align=center], a, form"
        ).remove()
        return extractParagraphsFromElement(parent)
    }

    private fun parseCzbooksChapterBody(doc: Document): List<String> {
        val el = doc.selectFirst("div.content, .chapter-detail .content, #content") ?: return emptyList()
        val copy = el.clone()
        copy.select("script, style, noscript, iframe, .ad, .ads, ins").remove()
        return extractParagraphsFromElement(copy)
    }

    /** 愛下電子書：正文是 article.page-content > section 內的 <p>；同層的書名/作者列與廣告區塊都不是正文 */
    private fun parseIxdzsChapterBody(doc: Document): List<String> {
        val section = doc.selectFirst("article.page-content section") ?: return emptyList()
        return section.select("p").map { it.text() }
    }

    private fun parseUukanshuChapterBody(doc: Document): List<String> {
        val el = doc.selectFirst("div.readcotent, div.readcontent, div#content, div.bbb, div#chaptercontent")
            ?: return emptyList()
        val copy = el.clone()
        copy.select("script, style, noscript, iframe, .ad, .ads, ins, .readinline, a").remove()
        return extractParagraphsFromElement(copy)
    }

    private fun parseGenericChapterBody(doc: Document): List<String> {
        val preferredSelectors = listOf(
            "div#content", "div.content", "div.readcotent", "div.readcontent",
            "div#chaptercontent", "div.chapter-content", "div#booktxt", "div.txtnav",
            "div#txt", "div.txt", "div.showtxt", "div.yd_text2", "article"
        )
        var bestPreferredParas: List<String> = emptyList()
        var bestPreferredLen = 0
        for (sel in preferredSelectors) {
            val el = doc.selectFirst(sel)
            if (el != null) {
                val copy = el.clone()
                copy.select("script, style, noscript, iframe, nav, header, footer, form, h1, .ad, .ads, .adBlock, .gadBlock, ins").remove()
                val paras = extractParagraphsFromElement(copy)
                val effectiveLen = paras.map { cleanParagraphText(it) }.filter { !isAdParagraph(it) }.sumOf { it.length }
                if (effectiveLen >= 80) {
                    return paras
                }
                if (effectiveLen > bestPreferredLen) {
                    bestPreferredLen = effectiveLen
                    bestPreferredParas = paras
                }
            }
        }

        // 啟發式：從整個文件找出文字密度最高的 div / article
        val bodyCopy = doc.body().clone()
        bodyCopy.select("script, style, noscript, iframe, nav, header, footer, form, aside, .toplink, .bottomlink, .ad, .ads, .adBlock, .gadBlock").remove()

        var bestEl: Element? = null
        var bestScore = 0
        for (div in bodyCopy.select("div, article, section, main")) {
            val ownAndPText = div.ownText().length + div.children().filter { it.tagName() == "p" }.sumOf { it.text().length }
            val linkText = div.select("a").sumOf { it.text().length }
            val score = ownAndPText - linkText * 2
            if (score > bestScore) {
                bestScore = score
                bestEl = div
            }
        }
        val heuristicParas = bestEl?.let { extractParagraphsFromElement(it) } ?: extractParagraphsFromElement(bodyCopy)
        val heuristicEffectiveLen = heuristicParas.map { cleanParagraphText(it) }.filter { !isAdParagraph(it) }.sumOf { it.length }
        return if (bestPreferredLen > heuristicEffectiveLen) bestPreferredParas else heuristicParas
    }

    /**
     * 將 HTML 元素內的 <p>、<br>、文字節點轉成乾淨的段落清單
     */
    private fun extractParagraphsFromElement(element: Element): List<String> {
        val paragraphs = mutableListOf<String>()
        val current = StringBuilder()

        fun flush() {
            val raw = current.toString()
            current.clear()
            raw.lines().forEach { line ->
                val trimmed = line.replace('\u00A0', ' ').trim()
                if (trimmed.isNotEmpty()) {
                    paragraphs.add(trimmed)
                }
            }
        }

        fun walk(node: Node) {
            when (node) {
                is TextNode -> {
                    current.append(node.text())
                }
                is Element -> {
                    val tag = node.tagName().lowercase()
                    if (tag in setOf("script", "style", "noscript", "iframe", "ins", "button", "select", "input")) {
                        return
                    }
                    if (tag == "br") {
                        flush()
                        return
                    }
                    val isBlock = tag in setOf("p", "div", "li", "h2", "h3", "h4", "blockquote", "section", "article")
                    if (isBlock) flush()
                    for (child in node.childNodes()) {
                        walk(child)
                    }
                    if (isBlock) flush()
                }
            }
        }

        walk(element)
        flush()
        return paragraphs
    }

    /**
     * 章尾「溫馨提示：…」（例如 novel543 的加入書架提示）整段移除：
     * 從以「溫馨提示」開頭的段落起，連同其後所有段落一併截斷；
     * 若提示接在正文同一段尾端，只截掉提示及其後文字。
     */
    private fun truncateFooterTip(paragraphs: List<String>): List<String> {
        for ((i, p) in paragraphs.withIndex()) {
            val m = FOOTER_TIP_REGEX.find(p) ?: continue
            val head = p.substring(0, m.range.first).trim()
            return if (head.isEmpty()) paragraphs.take(i) else paragraphs.take(i) + head
        }
        return paragraphs
    }

    private fun cleanParagraphText(raw: String): String {
        return raw
            .replace('\u00A0', ' ')
            .replace('\u3000', ' ')
            .trim()
    }

    private fun isAdParagraph(text: String): Boolean {
        if (text.isBlank()) return true
        return AD_TEXT_PATTERNS.any { it.containsMatchIn(text) }
    }

    fun parsePageFraction(title: String): Pair<Int, Int>? {
        val m = PAGE_FRACTION_REGEX.find(title) ?: return null
        val cur = m.groupValues[1].toIntOrNull() ?: return null
        val total = m.groupValues[2].toIntOrNull() ?: return null
        if (cur < 1 || total < 1 || cur > total || total > 20) return null
        return cur to total
    }

    fun hasIncompletePageIndicator(title: String): Boolean {
        val (cur, total) = parsePageFraction(title) ?: return false
        return cur < total
    }

    fun stripPageFractionSuffix(title: String): String {
        return TRAILING_PAGE_FRACTION_REGEX.replace(title, "").trim()
    }

    fun normalizeUrlForCompare(url: String): String {
        val trimmed = url.trim()
        if (trimmed.isEmpty()) return ""
        return try {
            val uri = URI(trimmed.substringBefore('#'))
            val scheme = uri.scheme?.lowercase() ?: ""
            val host = uri.host?.lowercase() ?: ""
            val rawPath = uri.rawPath ?: "/"
            val path = if (rawPath.length > 1) rawPath.trimEnd('/') else rawPath
            val query = uri.rawQuery?.let { "?$it" } ?: ""
            if (scheme.isNotEmpty() && host.isNotEmpty()) {
                val port = if (uri.port != -1 &&
                    !((scheme == "http" && uri.port == 80) || (scheme == "https" && uri.port == 443))
                ) ":${uri.port}" else ""
                "$scheme://$host$port$path$query"
            } else {
                "$path$query"
            }
        } catch (_: Exception) {
            trimmed.substringBefore('#').trimEnd('/')
        }
    }

    fun urlsMatch(urlA: String?, urlB: String?): Boolean {
        if (urlA.isNullOrBlank() || urlB.isNullOrBlank()) return false
        val normA = normalizeUrlForCompare(urlA)
        val normB = normalizeUrlForCompare(urlB)
        if (normA == normB) return true
        return try {
            val uriA = URI(normA)
            val uriB = URI(normB)
            val schemeA = uriA.scheme?.lowercase()
            val schemeB = uriB.scheme?.lowercase()
            if ((schemeA != "http" && schemeA != "https") || (schemeB != "http" && schemeB != "https")) {
                return false
            }
            val pathA = (uriA.rawPath ?: "").trimEnd('/')
            val pathB = (uriB.rawPath ?: "").trimEnd('/')
            if (pathA.isEmpty() || pathA != pathB) return false
            val segments = pathA.split('/').count { it.isNotEmpty() }
            segments >= 2 && (uriA.rawQuery ?: "") == (uriB.rawQuery ?: "")
        } catch (_: Exception) {
            false
        }
    }

    private data class CandidateNextLink(
        val url: String,
        val isExplicitNextPageText: Boolean
    )

    private fun normalizeNavText(raw: String): String {
        return raw.replace(Regex("""[\s▶◀►◄>»]+"""), "")
    }

    private fun extractPathAndQuery(url: String): Pair<String, String> {
        return try {
            val uri = URI(normalizeUrlForCompare(url))
            val path = uri.rawPath ?: "/"
            val query = uri.rawQuery ?: ""
            path to query
        } catch (_: Exception) {
            url.substringBefore('?').substringBefore('#') to url.substringAfter('?', "")
        }
    }

    private fun extractQueryPageNumber(query: String): Int? {
        if (query.isBlank()) return null
        for (pair in query.split('&')) {
            val idx = pair.indexOf('=')
            if (idx <= 0) continue
            val key = pair.substring(0, idx).lowercase()
            if (key == "page" || key == "p") {
                return pair.substring(idx + 1).toIntOrNull()
            }
        }
        return null
    }

    private fun isLikelySameChapterSubpageUrl(
        candidateUrl: String,
        currentUrl: String,
        firstPageUrl: String
    ): Boolean {
        val (firstPath, firstQuery) = extractPathAndQuery(firstPageUrl)
        val (curPath, curQuery) = extractPathAndQuery(currentUrl)
        val (candPath, candQuery) = extractPathAndQuery(candidateUrl)

        // 1. Query 分頁：同路徑且 query 帶 page=k 或 p=k
        if (candPath == firstPath) {
            val candPage = extractQueryPageNumber(candQuery)
            if (candPage != null && candPage >= 2) {
                val curPage = if (urlsMatch(currentUrl, firstPageUrl)) 1 else (extractQueryPageNumber(curQuery) ?: 1)
                return candPage > curPage
            }
        }

        // 2. 路徑後綴分頁：baseStem + (_|-|/) + k
        val firstStem = CHAPTER_EXT_REGEX.replace(firstPath, "")
        val candStem = CHAPTER_EXT_REGEX.replace(candPath, "")
        val curStem = CHAPTER_EXT_REGEX.replace(curPath, "")

        val candSuffixMatch = SUBPAGE_SUFFIX_REGEX.matchEntire(candStem) ?: return false
        val candPrefix = candSuffixMatch.groupValues[1]
        val candPageNum = candSuffixMatch.groupValues[2].toIntOrNull() ?: return false
        if (candPrefix != firstStem || candPageNum < 2) return false

        val curPageNum = if (curStem == firstStem && curQuery == firstQuery) {
            1
        } else {
            val curMatch = SUBPAGE_SUFFIX_REGEX.matchEntire(curStem)
            if (curMatch != null && curMatch.groupValues[1] == firstStem) {
                curMatch.groupValues[2].toIntOrNull() ?: return false
            } else {
                return false
            }
        }
        return candPageNum > curPageNum
    }

    private fun looksLikeIndexOrShallowerUrl(candidateUrl: String, firstPageUrl: String): Boolean {
        val (candPath, _) = extractPathAndQuery(candidateUrl)
        val (firstPath, _) = extractPathAndQuery(firstPageUrl)
        val lowerCand = candPath.lowercase().trimEnd('/')
        if (lowerCand.endsWith("/dir") || lowerCand.endsWith("/index.html") || lowerCand.endsWith("/index.htm")) {
            return true
        }
        val candSegments = candPath.split('/').count { it.isNotEmpty() }
        val firstSegments = firstPath.split('/').count { it.isNotEmpty() }
        return candSegments < firstSegments
    }

    fun findNextSameChapterPageUrl(
        html: String,
        currentUrl: String,
        firstPageUrl: String,
        nextChapterUrl: String? = null
    ): String? {
        val doc = Jsoup.parse(html, currentUrl)
        val host = WebAdBlocker.extractHost(currentUrl) ?: ""
        val chapterTitle = extractChapterTitle(doc, host, "")
        val pageFraction = parsePageFraction(chapterTitle) ?: parsePageFraction(doc.title())
        if (pageFraction != null && pageFraction.first >= pageFraction.second) {
            return null
        }

        val currentHost = WebAdBlocker.extractHost(currentUrl) ?: ""
        val explicitPageCandidates = mutableListOf<CandidateNextLink>()
        val chapterNavCandidates = mutableListOf<CandidateNextLink>()
        val seenUrls = HashSet<String>()

        fun addCandidate(rawUrl: String, isExplicit: Boolean, targetList: MutableList<CandidateNextLink>) {
            val trimmed = rawUrl.trim()
            if (!trimmed.startsWith("http://") && !trimmed.startsWith("https://")) return
            val linkHost = WebAdBlocker.extractHost(trimmed) ?: return
            if (currentHost.isNotBlank() && linkHost != currentHost && !linkHost.endsWith(".$currentHost")) return
            if (WebAdBlocker.isAdUrl(trimmed)) return
            val norm = normalizeUrlForCompare(trimmed)
            if (seenUrls.add(norm)) {
                targetList.add(CandidateNextLink(trimmed, isExplicit))
            }
        }

        for (a in doc.select("a[href]")) {
            val rawHref = a.attr("href").trim()
            if (rawHref.isEmpty() || rawHref.startsWith("#") || rawHref.startsWith("javascript:", true)) continue
            val normText = normalizeNavText(a.text())
            if (normText in NON_NEXT_NAV_TEXTS) continue
            val absUrl = a.absUrl("href").trim()
            if (normText in EXPLICIT_NEXT_PAGE_TEXTS) {
                addCandidate(absUrl, isExplicit = true, explicitPageCandidates)
            } else if (normText in CHAPTER_NEXT_TEXTS) {
                addCandidate(absUrl, isExplicit = false, chapterNavCandidates)
            }
        }

        for (a in doc.select(".foot-nav a[href], .chapter-act a[href], a[rel=next], a.next, a#next, a#next_url, a.chapter-next")) {
            val rawHref = a.attr("href").trim()
            if (rawHref.isEmpty() || rawHref.startsWith("#") || rawHref.startsWith("javascript:", true)) continue
            val normText = normalizeNavText(a.text())
            if (normText in NON_NEXT_NAV_TEXTS) continue
            val absUrl = a.absUrl("href").trim()
            val isExplicit = normText in EXPLICIT_NEXT_PAGE_TEXTS
            addCandidate(absUrl, isExplicit, if (isExplicit) explicitPageCandidates else chapterNavCandidates)
        }

        val scriptCandidates = mutableListOf<CandidateNextLink>()
        if (explicitPageCandidates.isEmpty() && chapterNavCandidates.isEmpty()) {
            val baseUri = try { URI(currentUrl) } catch (_: Exception) { null }
            if (baseUri != null) {
                for (script in doc.select("script")) {
                    val data = script.data()
                    for (m in INLINE_NEXT_URL_REGEX.findAll(data)) {
                        val raw = m.groupValues[1].trim()
                        if (raw.isEmpty()) continue
                        val resolved = try { baseUri.resolve(raw).toString() } catch (_: Exception) { "" }
                        if (resolved.isNotEmpty()) {
                            addCandidate(resolved, isExplicit = false, scriptCandidates)
                        }
                    }
                }
            }
        }

        val hasIncompleteFraction = pageFraction != null && pageFraction.first < pageFraction.second
        val allCandidates = explicitPageCandidates + chapterNavCandidates + scriptCandidates
        for (cand in allCandidates) {
            if (urlsMatch(cand.url, currentUrl) || urlsMatch(cand.url, firstPageUrl)) continue
            if (urlsMatch(cand.url, nextChapterUrl)) continue
            if (looksLikeIndexOrShallowerUrl(cand.url, firstPageUrl)) continue

            val isSubpageUrl = isLikelySameChapterSubpageUrl(cand.url, currentUrl, firstPageUrl)
            if (isSubpageUrl || cand.isExplicitNextPageText || hasIncompleteFraction) {
                return cand.url
            }
        }
        return null
    }

    fun mergeChapterPages(pages: List<ChapterContent>, fallbackTitle: String = ""): ChapterContent {
        if (pages.isEmpty()) {
            return ChapterContent(
                title = stripPageFractionSuffix(fallbackTitle).ifBlank { "章節" },
                bodyParagraphs = emptyList(),
                workRecords = emptyList(),
                rawMarkdown = ""
            )
        }
        if (pages.size == 1) {
            return pages[0]
        }
        val cleanTitle = stripPageFractionSuffix(pages[0].title)
            .ifBlank { stripPageFractionSuffix(fallbackTitle) }
            .ifBlank { "章節" }
        val normalizedTitleKey = cleanTitle.replace(Regex("""\s+"""), "")
        val mergedParagraphs = mutableListOf<String>()
        pages.forEachIndexed { idx, page ->
            val paras = if (idx == 0) {
                page.bodyParagraphs
            } else {
                val firstPara = page.bodyParagraphs.firstOrNull()
                if (firstPara != null &&
                    stripPageFractionSuffix(firstPara).replace(Regex("""\s+"""), "") == normalizedTitleKey
                ) {
                    page.bodyParagraphs.drop(1)
                } else {
                    page.bodyParagraphs
                }
            }
            mergedParagraphs.addAll(paras)
        }
        return ChapterContent(
            title = cleanTitle,
            bodyParagraphs = mergedParagraphs,
            workRecords = emptyList(),
            rawMarkdown = ""
        )
    }

    /**
     * 將解析出的 WebBook 轉換為 Chapter 列表（配合本地快取目錄）
     */
    fun toChapters(parsedBook: ParsedWebBook, cacheDir: java.io.File): List<Chapter> {
        return parsedBook.chapters.map { ref ->
            val cacheFile = WebBookStore.getCachedChapterFile(cacheDir, ref.chapterNumber)
            Chapter(
                id = ref.url,
                volumeIndex = ref.volumeIndex,
                volumeName = ref.volumeName,
                chapterNumber = ref.chapterNumber,
                title = ref.title,
                fileUriString = if (cacheFile.exists()) "file://${cacheFile.absolutePath}" else null,
                remoteUrl = ref.url
            )
        }
    }
}
