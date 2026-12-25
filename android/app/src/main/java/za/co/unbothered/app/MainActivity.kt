package za.co.unbothered.app

import android.content.ContentValues
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.LinearGradient
import android.graphics.Shader
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import androidx.media3.transformer.Effects
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.Crop
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.OkHttpClient
import org.json.JSONObject
import java.io.File
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import kotlin.math.max
import kotlin.math.min

private const val EXPECTED_CHANNEL_ID = "UCdsKa4l6YB-HMHZkKWAPmvA"
private const val DRIVE_READONLY = "https://www.googleapis.com/auth/drive.readonly"
private const val YOUTUBE_UPLOAD = "https://www.googleapis.com/auth/youtube.upload"
private const val YOUTUBE_READONLY = "https://www.googleapis.com/auth/youtube.readonly"

private val http = OkHttpClient.Builder()
    .connectTimeout(60, TimeUnit.SECONDS)
    .readTimeout(20, TimeUnit.MINUTES)
    .writeTimeout(20, TimeUnit.MINUTES)
    .callTimeout(25, TimeUnit.MINUTES)
    .build()

private data class PreparedVideo(
    val file: File,
    val title: String,
    val thumbnail: Bitmap,
    val durationMs: Long,
    val suggestedStartMs: Long,
    val width: Int,
    val height: Int
)

@OptIn(UnstableApi::class)
class MainActivity : ComponentActivity() {
    private var accessToken by mutableStateOf<String?>(null)
    private var accountConnected by mutableStateOf(false)
    private var driveLink by mutableStateOf("")
    private var status by mutableStateOf("Connect the Google account that owns the Unbothered2 YouTube channel.")
    private var busy by mutableStateOf(false)
    private var prepared by mutableStateOf<PreparedVideo?>(null)
    private var selectedStartMs by mutableLongStateOf(0L)
    private var publishedUrl by mutableStateOf<String?>(null)
    private var reelPath by mutableStateOf<String?>(null)

    private val authorizationLauncher =
        registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
            if (result.resultCode == RESULT_OK && result.data != null) {
                try {
                    val authResult = Identity.getAuthorizationClient(this)
                        .getAuthorizationResultFromIntent(result.data!!)
                    acceptToken(authResult.accessToken)
                } catch (e: Exception) {
                    status = "Google authorization did not finish: ${e.message ?: "Please try again."}"
                }
            } else {
                status = "Google authorization was cancelled."
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = androidx.compose.ui.graphics.Color(0xFFFFD54F),
                    background = androidx.compose.ui.graphics.Color(0xFF101722),
                    surface = androidx.compose.ui.graphics.Color(0xFF182333)
                )
            ) {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Screen()
                }
            }
        }
    }

    @Composable
    private fun Screen() {
        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text("UNBOTHERED", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            Text("Video Uploader", fontSize = 30.sp, fontWeight = FontWeight.Bold)
            Text("YouTube original + Facebook Reel preparation", color = MaterialTheme.colorScheme.onSurfaceVariant)

            Card {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("YOUTUBE DESTINATION", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    Text("Unbothered2", fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                    Text(EXPECTED_CHANNEL_ID, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Button(onClick = { connectGoogle() }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                        Text(if (accountConnected) "Reconnect Google account" else "Connect Unbothered2")
                    }
                    Text(
                        if (accountConnected) "Channel verified. Uploads are restricted to this channel."
                        else "Sign in with the Google account linked to Unbothered2.",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            OutlinedTextField(
                value = driveLink,
                onValueChange = { driveLink = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Google Drive video link") },
                placeholder = { Text("Paste the Drive link here") },
                singleLine = false,
                minLines = 2,
                enabled = !busy
            )
            Button(
                onClick = { prepareVideo() },
                enabled = accountConnected && !busy && driveLink.isNotBlank(),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Prepare video and thumbnail")
            }

            prepared?.let { item ->
                Card {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("THUMBNAIL PREVIEW", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        Image(
                            bitmap = item.thumbnail.asImageBitmap(),
                            contentDescription = "Generated YouTube thumbnail",
                            modifier = Modifier.fillMaxWidth().height(190.dp)
                        )
                        Text(item.title, fontWeight = FontWeight.SemiBold)
                        Text("Facebook Reel: automatic visual highlight, vertical 9:16, up to 60 seconds.")
                        val maxStart = max(0L, item.durationMs - min(item.durationMs, 60_000L))
                        Text("Adjust Reel start: ${formatTime(selectedStartMs)}")
                        Slider(
                            value = selectedStartMs.toFloat(),
                            onValueChange = { selectedStartMs = it.toLong() },
                            valueRange = 0f..max(1f, maxStart.toFloat()),
                            enabled = maxStart > 0L && !busy
                        )
                        Text("The Reel will be saved on this phone. Facebook publishing will be added later.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Button(
                            onClick = { exportReelThenUpload(item) },
                            enabled = !busy,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Approve and upload to YouTube")
                        }
                    }
                }
            }

            publishedUrl?.let { url ->
                Card {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("YOUTUBE UPLOAD COMPLETE", fontWeight = FontWeight.Bold)
                        Text(url)
                        Button(onClick = {
                            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                        }, modifier = Modifier.fillMaxWidth()) { Text("Open YouTube video") }
                    }
                }
            }
            reelPath?.let {
                Text("Facebook Reel saved to Movies / Unbothered Reels.")
            }
            if (busy) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            Card {
                Text(status, modifier = Modifier.fillMaxWidth().padding(16.dp), fontSize = 13.sp)
            }
        }
    }

    private fun connectGoogle() {
        status = "Requesting secure Google permissions…"
        val request = AuthorizationRequest.builder()
            .setRequestedScopes(
                listOf(
                    Scope(DRIVE_READONLY),
                    Scope(YOUTUBE_UPLOAD),
                    Scope(YOUTUBE_READONLY)
                )
            )
            .build()
        Identity.getAuthorizationClient(this).authorize(request)
            .addOnSuccessListener { result ->
                if (result.hasResolution()) {
                    val pending = result.pendingIntent
                    if (pending != null) {
                        authorizationLauncher.launch(
                            IntentSenderRequest.Builder(pending.intentSender).build()
                        )
                    } else {
                        status = "Google returned an incomplete authorization request."
                    }
                } else {
                    acceptToken(result.accessToken)
                }
            }
            .addOnFailureListener { error ->
                status = "Google connection failed: ${error.message ?: "Please try again."}"
            }
    }

    private fun acceptToken(token: String?) {
        if (token.isNullOrBlank()) {
            status = "Google did not return an access token."
            return
        }
        busy = true
        status = "Checking that this Google account controls Unbothered2…"
        lifecycleScope.launch {
            try {
                val matches = withContext(Dispatchers.IO) { verifyChannel(token) }
                if (matches) {
                    accessToken = token
                    accountConnected = true
                    status = "Connected and verified: Unbothered2."
                } else {
                    accessToken = null
                    accountConnected = false
                    status = "This Google account does not control Unbothered2. Connect using perfectndumiso1@gmail.com."
                }
            } catch (e: Exception) {
                accessToken = null
                accountConnected = false
                status = "Could not verify the YouTube channel: ${e.message ?: "Try again."}"
            } finally {
                busy = false
            }
        }
    }

    private fun prepareVideo() {
        val token = accessToken ?: return
        busy = true
        prepared = null
        publishedUrl = null
        reelPath = null
        status = "Reading the Google Drive link and downloading the video…"
        lifecycleScope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    val id = extractDriveId(driveLink)
                    val meta = driveMetadata(token, id)
                    val mime = meta.optString("mimeType")
                    if (!mime.startsWith("video/")) throw IllegalArgumentException("The Drive link does not point to a video file.")
                    val name = meta.optString("name", "Unbothered video")
                    val safeName = name.replace(Regex("[^A-Za-z0-9._ -]"), "_")
                    val local = File(cacheDir, safeName).also { downloadDriveVideo(token, id, it) }
                    if (local.length() < 1024) throw IllegalStateException("The downloaded video is empty or incomplete.")
                    analyzeAndCreateThumbnail(local, name)
                }
                prepared = result
                selectedStartMs = result.suggestedStartMs
                status = "Video ready. Review the thumbnail and adjust the Reel start if needed."
            } catch (e: Exception) {
                status = "Preparation failed: ${e.message ?: e.javaClass.simpleName}"
            } finally {
                busy = false
            }
        }
    }

    private fun exportReelThenUpload(item: PreparedVideo) {
        val token = accessToken ?: return
        busy = true
        publishedUrl = null
        status = "Creating the vertical Facebook Reel on this phone…"
        val maxStart = max(0L, item.durationMs - min(item.durationMs, 60_000L))
        val start = selectedStartMs.coerceIn(0L, maxStart)
        val end = min(item.durationMs, start + 60_000L)
        val reelFile = File(cacheDir, "unbothered_reel_${System.currentTimeMillis()}.mp4")

        val input = MediaItem.Builder()
            .setUri(Uri.fromFile(item.file))
            .setClippingConfiguration(
                MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionMs(start)
                    .setEndPositionMs(end)
                    .build()
            )
            .build()

        val aspect = item.width.toFloat() / max(1, item.height).toFloat()
        val targetAspect = 9f / 16f
        val crop = if (aspect > targetAspect) {
            val halfWidth = (targetAspect / aspect) / 2f
            Crop(-halfWidth, halfWidth, -0.5f, 0.5f)
        } else {
            val halfHeight = (aspect / targetAspect) / 2f
            Crop(-0.5f, 0.5f, -halfHeight, halfHeight)
        }
        val edited = androidx.media3.transformer.EditedMediaItem.Builder(input)
            .setEffects(Effects(emptyList(), listOf(crop, Presentation.createForHeight(1920))))
            .build()

        val transformer = Transformer.Builder(this)
            .setVideoMimeType(MimeTypes.VIDEO_H264)
            .addListener(object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                    lifecycleScope.launch {
                        try {
                            val saved = withContext(Dispatchers.IO) { saveReelToMovies(reelFile) }
                            reelPath = saved
                            status = "Reel saved. Uploading the original video to Unbothered2…"
                            val url = withContext(Dispatchers.IO) { uploadOriginalAndThumbnail(token, item) }
                            publishedUrl = url
                            status = "YouTube upload complete. The Facebook Reel is saved on your phone and ready for Facebook integration."
                        } catch (e: Exception) {
                            status = "The Reel was created, but the YouTube upload failed: ${e.message ?: e.javaClass.simpleName}"
                        } finally {
                            busy = false
                        }
                    }
                }

                override fun onError(
                    composition: Composition,
                    exportResult: ExportResult,
                    exportException: ExportException
                ) {
                    busy = false
                    status = "Could not create the Facebook Reel: ${exportException.message ?: "Video export failed."}"
                }
            })
            .build()
        transformer.start(edited, reelFile.absolutePath)
    }

    private fun verifyChannel(token: String): Boolean {
        val request = Request.Builder()
            .url("https://youtube.googleapis.com/youtube/v3/channels?part=id&mine=true")
            .header("Authorization", "Bearer $token")
            .get().build()
        http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IllegalStateException("YouTube channel check returned HTTP ${response.code}.")
            val items = JSONObject(response.body!!.string()).optJSONArray("items") ?: return false
            for (i in 0 until items.length()) {
                if (items.getJSONObject(i).optString("id") == EXPECTED_CHANNEL_ID) return true
            }
        }
        return false
    }

    private fun extractDriveId(link: String): String {
        val match = Regex("(?:/d/|id=)([A-Za-z0-9_-]{10,})").find(link)
        return match?.groupValues?.get(1) ?: throw IllegalArgumentException("Paste a full Google Drive file link.")
    }

    private fun driveMetadata(token: String, id: String): JSONObject {
        val fields = URLEncoder.encode("name,mimeType,size", "UTF-8")
        val request = Request.Builder()
            .url("https://www.googleapis.com/drive/v3/files/$id?fields=$fields")
            .header("Authorization", "Bearer $token")
            .get().build()
        http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                if (response.code == 404 || response.code == 403) {
                    throw IllegalStateException("Drive cannot access this file. Share it with perfectndumiso1@gmail.com as Viewer, then try again.")
                }
                throw IllegalStateException("Google Drive returned HTTP ${response.code}.")
            }
            return JSONObject(response.body!!.string())
        }
    }

    private fun downloadDriveVideo(token: String, id: String, destination: File) {
        val request = Request.Builder()
            .url("https://www.googleapis.com/drive/v3/files/$id?alt=media")
            .header("Authorization", "Bearer $token")
            .get().build()
        http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IllegalStateException("Drive download returned HTTP ${response.code}.")
            val body = response.body ?: throw IllegalStateException("Drive returned an empty response.")
            destination.outputStream().use { output -> body.byteStream().use { it.copyTo(output) } }
        }
    }

    private fun analyzeAndCreateThumbnail(file: File, title: String): PreparedVideo {
        val retriever = MediaMetadataRetriever()
        retriever.setDataSource(file.absolutePath)
        val duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        val width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 1280
        val height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 720
        if (duration <= 0L) {
            retriever.release()
            throw IllegalStateException("Could not read the video duration.")
        }
        val clipLength = min(duration, 60_000L)
        var bestStart = 0L
        var bestScore = Double.NEGATIVE_INFINITY
        if (duration > clipLength + 2_000L) {
            val scores = mutableListOf<Pair<Long, Double>>()
            var previous: Bitmap? = null
            var t = 0L
            while (t < duration) {
                val frame = retriever.getFrameAtTime(t * 1000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                if (frame != null) {
                    val score = frameInterestScore(frame, previous)
                    scores.add(t to score)
                    previous?.recycle()
                    previous = frame
                }
                t += 2_000L
            }
            previous?.recycle()
            val window = max(1, (clipLength / 2_000L).toInt())
            for (i in 0..max(0, scores.size - window)) {
                val avg = scores.subList(i, min(scores.size, i + window)).map { it.second }.average()
                if (avg > bestScore) {
                    bestScore = avg
                    bestStart = scores[i].first
                }
            }
        }
        val thumbTime = min(duration - 1L, bestStart + clipLength / 2L)
        val frame = retriever.getFrameAtTime(thumbTime * 1000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            ?: retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            ?: throw IllegalStateException("Could not extract a thumbnail frame.")
        retriever.release()
        val thumbnail = makeThumbnail(frame, title)
        frame.recycle()
        return PreparedVideo(file, title.substringBeforeLast('.', title), thumbnail, duration, bestStart, width, height)
    }

    private fun frameInterestScore(bitmap: Bitmap, previous: Bitmap?): Double {
        val w = 32
        val h = 18
        val values = DoubleArray(w * h)
        var sum = 0.0
        var sumSq = 0.0
        var motion = 0.0
        var index = 0
        for (y in 0 until h) {
            for (x in 0 until w) {
                val px = bitmap.getPixel(x * bitmap.width / w, y * bitmap.height / h)
                val r = (px shr 16) and 255
                val g = (px shr 8) and 255
                val b = px and 255
                val luma = (0.2126 * r + 0.7152 * g + 0.0722 * b) / 255.0
                values[index] = luma
                sum += luma
                sumSq += luma * luma
                if (previous != null) {
                    val pp = previous.getPixel(x * previous.width / w, y * previous.height / h)
                    val pr = (pp shr 16) and 255
                    val pg = (pp shr 8) and 255
                    val pb = pp and 255
                    val pl = (0.2126 * pr + 0.7152 * pg + 0.0722 * pb) / 255.0
                    motion += kotlin.math.abs(luma - pl)
                }
                index++
            }
        }
        val mean = sum / values.size
        val variance = max(0.0, sumSq / values.size - mean * mean)
        return variance * 3.0 + motion / values.size
    }

    private fun makeThumbnail(source: Bitmap, title: String): Bitmap {
        val out = Bitmap.createBitmap(1280, 720, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val srcAspect = source.width.toFloat() / source.height
        val dstAspect = 1280f / 720f
        val srcRect = if (srcAspect > dstAspect) {
            val cropW = (source.height * dstAspect).toInt()
            val left = (source.width - cropW) / 2
            Rect(left, 0, left + cropW, source.height)
        } else {
            val cropH = (source.width / dstAspect).toInt()
            val top = (source.height - cropH) / 2
            Rect(0, top, source.width, top + cropH)
        }
        canvas.drawBitmap(source, srcRect, RectF(0f, 0f, 1280f, 720f), paint)
        paint.shader = LinearGradient(0f, 300f, 0f, 720f, 0x00000000, 0xDD000000.toInt(), Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 250f, 1280f, 720f, paint)
        paint.shader = null
        paint.color = android.graphics.Color.WHITE
        paint.textSize = 58f
        paint.typeface = android.graphics.Typeface.create("sans-serif-condensed", android.graphics.Typeface.BOLD)
        paint.setShadowLayer(5f, 2f, 3f, android.graphics.Color.BLACK)
        val words = title.split(" ")
        val lines = mutableListOf<String>()
        var line = ""
        for (word in words) {
            val candidate = if (line.isEmpty()) word else "$line $word"
            if (paint.measureText(candidate) > 1120f && line.isNotEmpty()) {
                lines.add(line)
                line = word
            } else line = candidate
        }
        if (line.isNotEmpty()) lines.add(line)
        val visible = lines.takeLast(3)
        val startY = 650f - (visible.size - 1) * 66f
        visible.forEachIndexed { i, text ->
            canvas.drawText(text, 64f, startY + i * 66f, paint)
        }
        paint.clearShadowLayer()
        paint.color = 0xFFFFD54F.toInt()
        paint.textSize = 28f
        canvas.drawText("UNBOTHERED", 64f, 78f, paint)
        return out
    }

    private fun uploadOriginalAndThumbnail(token: String, item: PreparedVideo): String {
        if (!verifyChannel(token)) throw IllegalStateException("Channel verification failed. Nothing was uploaded.")
        val metadata = JSONObject().apply {
            put("snippet", JSONObject().apply {
                put("title", item.title.take(100))
                put("description", "")
                put("categoryId", "22")
            })
            put("status", JSONObject().apply {
                put("privacyStatus", "private")
                put("selfDeclaredMadeForKids", false)
            })
        }
        val init = Request.Builder()
            .url("https://youtube.googleapis.com/upload/youtube/v3/videos?uploadType=resumable&part=snippet,status")
            .header("Authorization", "Bearer $token")
            .header("X-Upload-Content-Type", "video/mp4")
            .header("X-Upload-Content-Length", item.file.length().toString())
            .post(metadata.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()
        val uploadUrl = http.newCall(init).execute().use { response ->
            if (!response.isSuccessful) throw IllegalStateException("YouTube upload session returned HTTP ${response.code}.")
            response.header("Location") ?: throw IllegalStateException("YouTube did not return an upload session.")
        }
        val mediaRequest = Request.Builder()
            .url(uploadUrl)
            .header("Authorization", "Bearer $token")
            .put(item.file.asRequestBody("video/mp4".toMediaType()))
            .build()
        val videoId = http.newCall(mediaRequest).execute().use { response ->
            if (!response.isSuccessful) throw IllegalStateException("YouTube video upload returned HTTP ${response.code}.")
            JSONObject(response.body!!.string()).optString("id").takeIf { it.isNotBlank() }
                ?: throw IllegalStateException("YouTube did not return a video ID.")
        }
        val thumbFile = File(cacheDir, "youtube_thumbnail_${System.currentTimeMillis()}.jpg")
        thumbFile.outputStream().use { output ->
            item.thumbnail.compress(Bitmap.CompressFormat.JPEG, 90, output)
        }
        val thumbRequest = Request.Builder()
            .url("https://youtube.googleapis.com/upload/youtube/v3/thumbnails/set?videoId=$videoId")
            .header("Authorization", "Bearer $token")
            .post(thumbFile.asRequestBody("image/jpeg".toMediaType()))
            .build()
        var thumbSet = false
        repeat(5) {
            if (!thumbSet) {
                Thread.sleep(5_000)
                http.newCall(thumbRequest).execute().use { response -> thumbSet = response.isSuccessful }
            }
        }
        if (!thumbSet) throw IllegalStateException("Video uploaded, but YouTube has not accepted the thumbnail yet. Video ID: $videoId")
        return "https://www.youtube.com/watch?v=$videoId"
    }

    private fun saveReelToMovies(file: File): String {
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, "Unbothered_Facebook_Reel_${System.currentTimeMillis()}.mp4")
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/Unbothered Reels")
            put(MediaStore.Video.Media.IS_PENDING, 1)
        }
        val uri = contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
            ?: throw IllegalStateException("Could not create the Reel in Movies.")
        try {
            contentResolver.openOutputStream(uri)?.use { output -> file.inputStream().use { it.copyTo(output) } }
                ?: throw IllegalStateException("Could not write the Reel to Movies.")
            val complete = ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }
            contentResolver.update(uri, complete, null, null)
        } catch (e: Exception) {
            contentResolver.delete(uri, null, null)
            throw e
        }
        return "Movies/Unbothered Reels"
    }

    private fun formatTime(ms: Long): String {
        val seconds = ms / 1000L
        return "%02d:%02d".format(seconds / 60L, seconds % 60L)
    }
}
