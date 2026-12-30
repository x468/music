package com.lingyin.player.data.model

enum class PlaybackMode(val label: String) {
    SEQUENTIAL("顺序播放"),
    REPEAT_ALL("列表循环"),
    REPEAT_ONE("单曲循环"),
    SHUFFLE("随机播放");

    fun next(): PlaybackMode = when (this) {
        SEQUENTIAL -> REPEAT_ALL
        REPEAT_ALL -> REPEAT_ONE
        REPEAT_ONE -> SHUFFLE
        SHUFFLE -> SEQUENTIAL
    }

    companion object {
        fun fromName(name: String?): PlaybackMode =
            entries.firstOrNull { it.name == name } ?: REPEAT_ALL
    }
}

enum class SortOrder(val label: String) {
    DATE_ADDED("按添加时间"),
    TITLE("按歌名"),
    ARTIST("按歌手");

    companion object {
        fun fromName(name: String?): SortOrder =
            entries.firstOrNull { it.name == name } ?: DATE_ADDED
    }
}

enum class SleepTimerPreset(val label: String, val minutes: Int?) {
    OFF("关闭定时", null),
    MIN_15("15 分钟后停止", 15),
    MIN_30("30 分钟后停止", 30),
    MIN_45("45 分钟后停止", 45),
    MIN_60("60 分钟后停止", 60),
    END_OF_TRACK("播完当前歌曲后停止", -1)
}

data class ImportResult(
    val importedCount: Int,
    val skippedCount: Int,
    val lyricsMatchedCount: Int
)

data class LrcLine(
    val timeMs: Long,
    val text: String
)
