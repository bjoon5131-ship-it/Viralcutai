package com.viralcutaiai.app

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.MediaItem
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.TimeUnit

private val Bg = Color(0xFF101116)
private val Panel = Color(0xFF1A1C25)
private val Purple = Color(0xFF9B87F5)
private val Muted = Color(0xFF9AA0AE)

class MainActivity : ComponentActivity() {
    private val http = OkHttpClient.Builder().connectTimeout(45, TimeUnit.SECONDS).readTimeout(180, TimeUnit.SECONDS).writeTimeout(180, TimeUnit.SECONDS).build()
    private var selectedUri by mutableStateOf<Uri?>(null)
    private var selectedName by mutableStateOf("")
    private var selectedMime by mutableStateOf("video/mp4")
    private var status by mutableStateOf("Upload a video to get started")
    private var busy by mutableStateOf(false)
    private var resultText by mutableStateOf("")
    private var script by mutableStateOf("")
    private var startSec by mutableStateOf(0.0)
    private var endSec by mutableStateOf(30.0)
    private var outputPath by mutableStateOf("")
    private var apiKey by mutableStateOf("")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(background = Bg, surface = Panel, primary = Purple, onBackground = Color.White, onSurface = Color.White)) {
                val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
                    if (uri != null) {
                        selectedUri = uri
                        selectedName = displayName(contentResolver, uri)
                        selectedMime = contentResolver.getType(uri) ?: "video/mp4"
                        status = "Video ready • $selectedName"
                        resultText = ""
                        outputPath = ""
                    }
                }
                Screen(
                    apiKey = apiKey, onApiKey = { apiKey = it },
                    selectedName = selectedName, status = status, busy = busy,
                    resultText = resultText, script = script, onScript = { script = it },
                    startSec = startSec, endSec = endSec,
                    outputPath = outputPath,
                    onPick = { picker.launch("video/*") },
                    onAnalyze = { runAnalyze() },
                    onVoice = { runTts() },
                    onExport = { runExport() },
                    onAsk = { question -> runAsk(question) }
                )
            }
        }
    }

    private fun runAnalyze() {
        val uri = selectedUri ?: run { status = "Choose a video first"; return }
        if (apiKey.isBlank()) { status = "Add your Gemini API key first"; return }
        lifecycleScope.launch {
            busy = true; status = "Preparing video for AI analysis…"
            try {
                val file = withContext(Dispatchers.IO) { copyUriToCache(contentResolver, uri) }
                if (file.length() > 200L * 1024 * 1024) throw Exception("For this MVP, choose a video under 200 MB")
                status = "Uploading video to Gemini…"
                val uploaded = withContext(Dispatchers.IO) { uploadGeminiFile(file, apiKey, selectedMime) }
                status = "Finding the strongest moments…"
                val prompt = "Analyze this uploaded video and find the single strongest 20–45 second YouTube Shorts moment. Return ONLY valid JSON with keys start_seconds, end_seconds, hook, voiceover_script, why_it_works. Choose a continuous segment within the actual video duration. Write a punchy, original 60–90 word voiceover in natural American English. Do not claim facts that are not visible or audible."
                val answer = withContext(Dispatchers.IO) { generateWithVideo(uploaded, selectedMime, prompt, apiKey) }
                val json = extractJson(answer)
                startSec = json.optDouble("start_seconds", 0.0).coerceAtLeast(0.0)
                endSec = json.optDouble("end_seconds", startSec + 30.0).coerceAtLeast(startSec + 5.0)
                script = json.optString("voiceover_script", "")
                resultText = "HOOK: ${json.optString("hook")}\n\nWHY IT WORKS: ${json.optString("why_it_works")}\n\nCLIP: ${formatTime(startSec)} – ${formatTime(endSec)}"
                status = "Analysis complete. Review the clip and script below."
            } catch (e: Exception) { status = "Error: ${e.message ?: "Analysis failed"}" }
            finally { busy = false }
        }
    }

    private fun runTts() {
        if (apiKey.isBlank()) { status = "Add your Gemini API key first"; return }
        if (script.isBlank()) { status = "Analyze a video or write a voiceover first"; return }
        lifecycleScope.launch {
            busy = true; status = "Generating natural American English voice…"
            try {
                val audio = withContext(Dispatchers.IO) { generateTts(script, apiKey) }
                val out = File(getExternalFilesDir(null), "ViralCut_voiceover.wav")
                withContext(Dispatchers.IO) { writeWav(out, audio, 24000, 1) }
                outputPath = out.absolutePath
                status = "Voiceover saved: ${out.name}"
            } catch (e: Exception) { status = "TTS error: ${e.message ?: "Generation failed"}" }
            finally { busy = false }
        }
    }

    private fun runExport() {
        val uri = selectedUri ?: run { status = "Choose a video first"; return }
        if (endSec <= startSec) { status = "End time must be after start time"; return }
        busy = true; status = "Exporting selected clip…"
        val out = File(getExternalFilesDir(null), "ViralCut_Short_${System.currentTimeMillis()}.mp4")
        val mediaItem = MediaItem.Builder().setUri(uri).setClippingConfiguration(
            MediaItem.ClippingConfiguration.Builder().setStartPositionMs((startSec * 1000).toLong()).setEndPositionMs((endSec * 1000).toLong()).build()
        ).build()
        val transformer = Transformer.Builder(this).addListener(object : Transformer.Listener {
            override fun onCompleted(composition: androidx.media3.transformer.Composition, exportResult: ExportResult) {
                busy = false; outputPath = out.absolutePath; status = "Clip exported: ${out.name}"
                val srt = File(getExternalFilesDir(null), "ViralCut_captions.srt")
                srt.writeText(makeSrt(script, (endSec - startSec).coerceAtLeast(1.0)))
            }
            override fun onError(composition: androidx.media3.transformer.Composition, exportResult: ExportResult, exportException: ExportException) {
                busy = false; status = "Export failed: ${exportException.message}"
            }
        }).build()
        transformer.start(EditedMediaItem.Builder(mediaItem).build(), out.absolutePath)
    }

    private fun runAsk(question: String) {
        if (apiKey.isBlank()) { status = "Add your Gemini API key first"; return }
        lifecycleScope.launch {
            busy = true; status = "Ask AI is thinking…"
            try {
                val prompt = "You are ViralCut AI, a concise YouTube Shorts editor. Current clip: ${formatTime(startSec)} to ${formatTime(endSec)}. Current voiceover: $script. User request: $question. Give practical editing advice and, if relevant, a revised voiceover script."
                val answer = withContext(Dispatchers.IO) { generateText(prompt, apiKey) }
                resultText = answer
                val match = Regex("(?is)(?:revised script|voiceover script|script)\\s*:?\\s*(.+)$").find(answer)
                if (match != null && match.groupValues[1].isNotBlank()) script = match.groupValues[1].trim()
                status = "Ask AI response ready"
            } catch (e: Exception) { status = "Ask AI error: ${e.message}" }
            finally { busy = false }
        }
    }

    private fun uploadGeminiFile(file: File, key: String, mimeType: String): String {
        val start = URL("https://generativelanguage.googleapis.com/upload/v1beta/files?key=$key").openConnection() as HttpURLConnection
        start.requestMethod = "POST"; start.doOutput = true; start.setRequestProperty("X-Goog-Upload-Protocol", "resumable")
        start.setRequestProperty("X-Goog-Upload-Command", "start"); start.setRequestProperty("X-Goog-Upload-Header-Content-Length", file.length().toString())
        start.setRequestProperty("X-Goog-Upload-Header-Content-Type", mimeType); start.setRequestProperty("Content-Type", "application/json")
        start.outputStream.use { it.write(JSONObject().put("file", JSONObject().put("display_name", file.name)).toString().toByteArray()) }
        if (start.responseCode !in 200..299) throw Exception("Gemini upload start failed (${start.responseCode})")
        val uploadUrl = start.getHeaderField("X-Goog-Upload-URL") ?: throw Exception("Gemini did not return an upload URL")
        val put = URL(uploadUrl).openConnection() as HttpURLConnection
        put.requestMethod = "POST"; put.doOutput = true; put.setRequestProperty("Content-Length", file.length().toString())
        put.setRequestProperty("X-Goog-Upload-Offset", "0"); put.setRequestProperty("X-Goog-Upload-Command", "upload, finalize")
        put.setRequestProperty("Content-Type", mimeType)
        file.inputStream().use { input -> put.outputStream.use { output -> input.copyTo(output) } }
        val response = readResponse(put)
        val fileObj = JSONObject(response).optJSONObject("file") ?: JSONObject(response)
        val name = fileObj.optString("name")
        var uri = fileObj.optString("uri")
        if (name.isBlank() && uri.isBlank()) throw Exception("Gemini upload response did not contain a file URI")
        if (name.isNotBlank()) {
            // Gemini may need a short processing period before the uploaded video is usable.
            repeat(30) {
                val get = Request.Builder().url("https://generativelanguage.googleapis.com/v1beta/$name?key=$key").get().build()
                val stateText = http.newCall(get).execute().use { r ->
                    val body = r.body?.string().orEmpty()
                    if (!r.isSuccessful) throw Exception("Could not check uploaded video status (${r.code})")
                    body
                }
                val stateObj = JSONObject(stateText).optJSONObject("file") ?: JSONObject(stateText)
                val state = stateObj.optString("state")
                uri = stateObj.optString("uri", uri)
                if (state == "ACTIVE" || (state.isBlank() && uri.isNotBlank())) return uri
                if (state == "FAILED") throw Exception("Gemini could not process this video")
                Thread.sleep(2000)
            }
        }
        if (uri.isBlank()) throw Exception("Video processing timed out. Try a shorter MP4.")
        return uri
    }

    private fun generateWithVideo(fileUri: String, mimeType: String, prompt: String, key: String): String {
        val filePart = JSONObject().put("file_data", JSONObject().put("mime_type", mimeType).put("file_uri", fileUri))
        val textPart = JSONObject().put("text", prompt)
        return postGenerate("gemini-3.8-flash", JSONArray().put(JSONObject().put("parts", JSONArray().put(filePart).put(textPart))), key)
    }

    private fun generateText(prompt: String, key: String): String = postGenerate("gemini-3.8-flash", JSONArray().put(JSONObject().put("parts", JSONArray().put(JSONObject().put("text", prompt)))), key)

    private fun postGenerate(model: String, parts: JSONArray, key: String): String {
        val body = JSONObject().put("contents", JSONArray().put(JSONObject().put("parts", parts)))
        val req = Request.Builder().url("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=$key")
            .post(body.toString().toRequestBody("application/json".toMediaType())).build()
        http.newCall(req).execute().use { response ->
            val text = response.body?.string().orEmpty()
            if (!response.isSuccessful) throw Exception("Gemini request failed (${response.code}): ${text.take(400)}")
            val obj = JSONObject(text)
            val contentParts = obj.getJSONArray("candidates").getJSONObject(0).getJSONObject("content").getJSONArray("parts")
            return buildString { for (i in 0 until contentParts.length()) append(contentParts.getJSONObject(i).optString("text")) }
        }
    }

    private fun generateTts(text: String, key: String): ByteArray {
        val requestText = "Speak the following script in natural, confident American English for a high-retention YouTube Short. Use an energetic but believable creator voice, clear pronunciation, medium-fast pace, and expressive emphasis. Do not add or omit words.\n\n$text"
        val speechConfig = JSONObject().put("voiceConfig", JSONObject().put("prebuiltVoiceConfig", JSONObject().put("voiceName", "Kore")))
        val body = JSONObject().put("contents", JSONArray().put(JSONObject().put("parts", JSONArray().put(JSONObject().put("text", requestText)))))
            .put("generationConfig", JSONObject().put("responseModalities", JSONArray().put("AUDIO")).put("speechConfig", speechConfig))
        val req = Request.Builder().url("https://generativelanguage.googleapis.com/v1beta/models/gemini-3.8-flash-lite-tts:generateContent?key=$key")
            .post(body.toString().toRequestBody("application/json".toMediaType())).build()
        http.newCall(req).execute().use { response ->
            val payload = response.body?.string().orEmpty()
            if (!response.isSuccessful) throw Exception("TTS request failed (${response.code}): ${payload.take(500)}")
            val parts = JSONObject(payload).getJSONArray("candidates").getJSONObject(0).getJSONObject("content").getJSONArray("parts")
            for (i in 0 until parts.length()) {
                val inline = parts.getJSONObject(i).optJSONObject("inlineData")
                if (inline != null) return android.util.Base64.decode(inline.getString("data"), android.util.Base64.DEFAULT)
            }
            throw Exception("TTS response did not contain audio data")
        }
    }

    private fun extractJson(raw: String): JSONObject {
        val cleaned = raw.replace("```json", "").replace("```", "").trim()
        val start = cleaned.indexOf('{'); val end = cleaned.lastIndexOf('}')
        if (start < 0 || end <= start) throw Exception("AI returned an unexpected format: ${cleaned.take(250)}")
        return JSONObject(cleaned.substring(start, end + 1))
    }

    private fun copyUriToCache(resolver: ContentResolver, uri: Uri): File {
        val file = File(cacheDir, "viralcut_input_${System.currentTimeMillis()}.mp4")
        resolver.openInputStream(uri).use { input -> if (input == null) throw Exception("Cannot read selected video"); file.outputStream().use { input.copyTo(it) } }
        return file
    }

    private fun displayName(resolver: ContentResolver, uri: Uri): String {
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) return c.getString(0) }
        return "Selected video"
    }

    private fun readResponse(conn: HttpURLConnection): String {
        val stream = if (conn.responseCode in 200..299) conn.inputStream else conn.errorStream
        val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
        if (conn.responseCode !in 200..299) throw Exception("Upload failed (${conn.responseCode}): ${text.take(300)}")
        return text
    }

    private fun writeWav(file: File, pcm: ByteArray, sampleRate: Int, channels: Int) {
        FileOutputStream(file).use { out ->
            val dataSize = pcm.size; val byteRate = sampleRate * channels * 2
            out.write("RIFF".toByteArray()); writeInt(out, 36 + dataSize); out.write("WAVEfmt ".toByteArray())
            writeInt(out, 16); writeShort(out, 1); writeShort(out, channels); writeInt(out, sampleRate); writeInt(out, byteRate)
            writeShort(out, channels * 2); writeShort(out, 16); out.write("data".toByteArray()); writeInt(out, dataSize); out.write(pcm)
        }
    }
    private fun writeInt(out: FileOutputStream, n: Int) { out.write(n and 255); out.write((n shr 8) and 255); out.write((n shr 16) and 255); out.write((n shr 24) and 255) }
    private fun writeShort(out: FileOutputStream, n: Int) { out.write(n and 255); out.write((n shr 8) and 255) }
    private fun formatTime(sec: Double): String = "%02d:%02d".format((sec / 60).toInt(), sec.toInt() % 60)
    private fun makeSrt(text: String, duration: Double): String {
        val words = text.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
        if (words.isEmpty()) return ""
        val chunks = words.chunked(5); val step = duration / chunks.size
        return chunks.mapIndexed { i, chunk -> "${i + 1}\n${srtTime(i * step)} --> ${srtTime((i + 1) * step)}\n${chunk.joinToString(" ")}\n" }.joinToString("\n")
    }
    private fun srtTime(sec: Double): String { val ms = (sec * 1000).toLong(); return "%02d:%02d:%02d,%03d".format(ms / 3600000, (ms / 60000) % 60, (ms / 1000) % 60, ms % 1000) }
}

@Composable
private fun Screen(
    apiKey: String, onApiKey: (String) -> Unit, selectedName: String, status: String, busy: Boolean,
    resultText: String, script: String, onScript: (String) -> Unit, startSec: Double, endSec: Double,
    outputPath: String, onPick: () -> Unit, onAnalyze: () -> Unit, onVoice: () -> Unit, onExport: () -> Unit, onAsk: (String) -> Unit
) {
    var ask by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize().background(Bg).verticalScroll(rememberScrollState()).padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(42.dp).background(Purple, RoundedCornerShape(13.dp)), contentAlignment = Alignment.Center) { Icon(Icons.Default.Movie, null, tint = Color.White) }
            Spacer(Modifier.width(11.dp))
            Column(Modifier.weight(1f)) { Text("ViralCut AI", fontSize = 23.sp, fontWeight = FontWeight.Bold); Text("SHORTS STUDIO  •  BETA", color = Muted, fontSize = 10.sp, letterSpacing = 1.4.sp) }
            Surface(color = Color(0xFF24372F), shape = RoundedCornerShape(20.dp)) { Text("MVP", color = Color(0xFF9DE4BC), fontSize = 11.sp, modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp)) }
        }
        Text("Turn a video into a Short.", fontSize = 25.sp, fontWeight = FontWeight.Bold)
        Text("Upload • Find a moment • Write • Voice • Export", color = Muted, fontSize = 13.sp)
        Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(18.dp)) {
            Column(Modifier.padding(15.dp), verticalArrangement = Arrangement.spacedBy(11.dp)) {
                Label("GEMINI API KEY")
                OutlinedTextField(value = apiKey, onValueChange = onApiKey, modifier = Modifier.fillMaxWidth(), placeholder = { Text("Paste your Google AI Studio API key") }, singleLine = true)
                Text("Your key is kept in this app session only. Don't share it.", color = Muted, fontSize = 11.sp)
            }
        }
        Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(18.dp)) {
            Column(Modifier.padding(15.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Default.CloudUpload, tint = Purple, contentDescription = null); Spacer(Modifier.width(8.dp)); Text("1. Source video", fontWeight = FontWeight.SemiBold) }
                OutlinedButton(onClick = onPick, modifier = Modifier.fillMaxWidth()) { Text(if (selectedName.isBlank()) "Choose video from phone" else "Change video") }
                if (selectedName.isNotBlank()) Text("Selected: $selectedName", color = Color(0xFFB7E6C9), fontSize = 12.sp)
                Button(onClick = onAnalyze, enabled = !busy && selectedName.isNotBlank(), modifier = Modifier.fillMaxWidth()) { Icon(Icons.Default.AutoAwesome, null); Spacer(Modifier.width(7.dp)); Text("Find best moment + write script") }
            }
        }
        Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(18.dp)) {
            Column(Modifier.padding(15.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("2. AI moment & voiceover", fontWeight = FontWeight.SemiBold)
                if (resultText.isNotBlank()) Text(resultText, color = Color(0xFFD6D0FF), fontSize = 13.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = "${startSec.toInt()}s", onValueChange = {}, readOnly = true, label = { Text("Start") }, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = "${endSec.toInt()}s", onValueChange = {}, readOnly = true, label = { Text("End") }, modifier = Modifier.weight(1f))
                }
                Label("VOICEOVER SCRIPT • AMERICAN ENGLISH")
                OutlinedTextField(value = script, onValueChange = onScript, modifier = Modifier.fillMaxWidth().heightIn(min = 130.dp), placeholder = { Text("AI-generated narration will appear here. You can edit it.") })
                Button(onClick = onVoice, enabled = !busy && script.isNotBlank(), modifier = Modifier.fillMaxWidth()) { Icon(Icons.Default.Mic, null); Spacer(Modifier.width(7.dp)); Text("Generate natural AI voice") }
            }
        }
        Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(18.dp)) {
            Column(Modifier.padding(15.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("3. Export your clip", fontWeight = FontWeight.SemiBold)
                Text("Exports the AI-selected segment as MP4. A caption SRT file is also created. Voiceover audio is saved separately in this MVP.", color = Muted, fontSize = 12.sp)
                Button(onClick = onExport, enabled = !busy && selectedName.isNotBlank(), modifier = Modifier.fillMaxWidth()) { Icon(Icons.Default.ContentCut, null); Spacer(Modifier.width(7.dp)); Text("Export selected MP4 clip") }
            }
        }
        Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(18.dp)) {
            Column(Modifier.padding(15.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Text("Ask AI", fontWeight = FontWeight.SemiBold)
                OutlinedTextField(value = ask, onValueChange = { ask = it }, modifier = Modifier.fillMaxWidth(), placeholder = { Text("e.g. Make the hook more surprising…") })
                OutlinedButton(onClick = { if (ask.isNotBlank()) { onAsk(ask); ask = "" } }, enabled = !busy && ask.isNotBlank(), modifier = Modifier.fillMaxWidth()) { Icon(Icons.Default.AutoAwesome, null); Spacer(Modifier.width(7.dp)); Text("Ask ViralCut AI") }
            }
        }
        Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF242536)), shape = RoundedCornerShape(14.dp)) {
            Row(Modifier.padding(13.dp), verticalAlignment = Alignment.CenterVertically) { if (busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = Purple) else Icon(Icons.Default.PlayArrow, null, tint = Purple); Spacer(Modifier.width(10.dp)); Text(status, fontSize = 12.sp, color = Color.White) }
        }
        if (outputPath.isNotBlank()) Text("Saved file: $outputPath", color = Color(0xFFB7E6C9), fontSize = 11.sp)
        Text("ViralCut AI • Personal-use MVP • Only edit videos you own or have permission to use.", color = Muted, fontSize = 10.sp)
        Spacer(Modifier.height(20.dp))
    }
}

@Composable private fun Label(text: String) { Text(text, color = Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.1.sp) }
