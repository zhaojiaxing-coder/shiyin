package com.shiyin.core.network

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import retrofit2.http.GET
import retrofit2.http.Query

/**
 * lrclib.net：开放歌词库，无需 API Key，返回 LRC 原文。
 * 只做「按曲目元信息检索」这一件事，符合播放器按需拉歌词的场景。
 */
interface LrclibApi {

    @GET("api/search")
    suspend fun search(
        @Query("track_name") trackName: String,
        @Query("artist_name") artistName: String,
        @Query("album_name") albumName: String? = null,
    ): List<LrclibTrackDto>
}

@Serializable
data class LrclibTrackDto(
    val id: Long = 0,
    @SerialName("trackName") val trackName: String = "",
    @SerialName("artistName") val artistName: String = "",
    @SerialName("albumName") val albumName: String = "",
    /** lrclib 的时长是秒（Double），与本地毫秒不是同一单位，映射时必须换算。 */
    val duration: Double = 0.0,
    @SerialName("syncedLyrics") val syncedLyrics: String? = null,
    @SerialName("plainLyrics") val plainLyrics: String? = null,
)
