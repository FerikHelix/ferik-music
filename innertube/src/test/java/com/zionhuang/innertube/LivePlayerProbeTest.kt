package com.zionhuang.innertube

import com.zionhuang.innertube.models.YouTubeClient
import org.junit.Test
import java.io.File

class LivePlayerProbeTest {
    @Test
    fun probePlayer() {
        val videoId = "Ei8UnOPJX7w"
        val vd = kotlinx.coroutines.runBlocking { YouTube.visitorData() }
        vd.getOrNull()?.let { YouTube.visitorData = it }
        println("VISITOR_OK=${vd.isSuccess}")
        val out = StringBuilder()
        for (client in listOf(YouTubeClient.VISIONOS, YouTubeClient.IOS)) {
            val ts = if (client.useSignatureTimestamp) {
                NewPipeUtils.getSignatureTimestamp(videoId).getOrNull()
            } else null
            val result = kotlinx.coroutines.runBlocking {
                YouTube.player(videoId, client = client, signatureTimestamp = ts)
            }
            result.onSuccess { resp ->
                println("CLIENT ${client.clientName} STATUS ${resp.playabilityStatus.status}")
                val format = resp.streamingData?.adaptiveFormats.orEmpty()
                    .filter { it.isAudio }
                    .maxByOrNull { it.bitrate + if (it.mimeType.startsWith("audio/webm")) 10240 else 0 }
                if (format != null) {
                    val url = NewPipeUtils.getStreamUrl(format, videoId).getOrElse { format.url }
                    println("CLIENT ${client.clientName} FORMAT itag=${format.itag} mime=${format.mimeType} len=${format.contentLength}")
                    out.append(client.clientName).append("\t").append(url).append("\n")
                }
            }.onFailure { e -> println("CLIENT ${client.clientName} FAILED ${e.message?.take(200)}") }
        }
        File("/tmp/opencode/urls.txt").writeText(out.toString())
        println("WROTE urls=${out.lines().count { it.isNotBlank() }}")
    }
}
