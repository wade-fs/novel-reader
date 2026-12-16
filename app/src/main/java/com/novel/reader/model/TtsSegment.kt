package com.novel.reader.model

enum class SegmentType {
    CHAPTER_TITLE,
    BODY_PARAGRAPH,
    WORK_RECORD_HEADER,
    WORK_RECORD_CONTENT
}

/**
 * 單一段落拆解後的 TTS 執行動作：朗讀文字或停頓指定毫秒數。
 */
sealed class TtsSpeechPart {
    data class Speak(val text: String) : TtsSpeechPart()
    data class Pause(val durationMs: Long) : TtsSpeechPart()
}

/**
 * 送入 TTS 朗讀佇列的最小單元
 */
data class TtsSegment(
    val id: String,                     // 唯一識別碼
    val type: SegmentType,
    val category: WorkRecordCategory? = null,
    val displayText: String,            // 畫面顯示的文字
    val speechText: String,             // 經文字清洗後適合語音合成朗讀的文字
    val uiPosition: Int,                // 對應 RecyclerView adapter 的位置
    val speechParts: List<TtsSpeechPart> = emptyList()
)
