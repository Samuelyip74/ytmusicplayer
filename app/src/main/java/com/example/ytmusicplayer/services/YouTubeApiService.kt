package com.example.ytmusicplayer.services

import com.example.ytmusicplayer.database.model.YouTubeSearchResponse
import retrofit2.http.GET
import retrofit2.http.Query
import com.google.gson.annotations.SerializedName

data class VideoMetadata(
    val title: String?,
    @SerializedName("author_name") val author: String?
)

interface YouTubeApiService {

    @GET("https://www.youtube.com/oembed?format=json")
    suspend fun metadata(@Query("url") url: String): VideoMetadata

    @GET("youtube/v3/search")
    suspend fun searchVideos(
        @Query("part") part: String = "snippet",
        @Query("q") query: String,
        @Query("type") type: String = "video",
        @Query("key") apiKey: String,
        @Query("maxResults") maxResults: Int = 20
    ): YouTubeSearchResponse
}
