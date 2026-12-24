package za.co.unbothered.app

import android.content.Intent
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Navy = Color(0xFF080D24)
private val Panel = Color(0xFF151B35)
private val Red = Color(0xFFFF263D)
private val Blue = Color(0xFF236BFF)
private val Purple = Color(0xFF8A35E8)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { UnbotheredApp() }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UnbotheredApp() {
    var page by remember { mutableStateOf("Home") }
    var driveLink by remember { mutableStateOf("") }
    var privacy by remember { mutableStateOf("Private") }
    var videoName by remember { mutableStateOf("No video selected") }
    var status by remember { mutableStateOf("Choose a tool to get started.") }
    var duration by remember { mutableStateOf("") }
    var privacyExpanded by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val videoPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            videoName = uri.lastPathSegment ?: "Selected video"
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, uri)
                val ms = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                duration = "%d min %02d sec".format(ms / 60000, (ms / 1000) % 60)
                status = "Video ready • $duration"
            } catch (_: Exception) { status = "Video selected. Could not read duration." }
            finally { retriever.release() }
        }
    }

    MaterialTheme(colorScheme = darkColorScheme(primary = Red, secondary = Blue, background = Navy, surface = Panel)) {
        Column(Modifier.fillMaxSize().background(Navy).verticalScroll(rememberScrollState()).padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(48.dp).background(Red, RoundedCornerShape(15.dp)), contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.PlayArrow, null, tint = Color.White, modifier = Modifier.size(34.dp))
                }
                Spacer(Modifier.width(12.dp))
                Column {
                    Text("UNBOTHERED", color = Color.White, fontWeight = FontWeight.Black, fontSize = 23.sp)
                    Text("CREATE  •  UPLOAD  •  SHARE", color = Color.LightGray, fontSize = 9.sp, letterSpacing = 1.4.sp)
                }
            }
            Spacer(Modifier.height(24.dp))
            Text(page.uppercase(), color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.Bold)
            Text("Your video workspace", color = Color.LightGray)
            Spacer(Modifier.height(18.dp))
            if (page == "Home") {
                ToolCard("Upload to YouTube", "Publish a video to your Unbothered channel", Red) { page = "YouTube" }
                ToolCard("Upload to Facebook", "Publish a standard Facebook video", Blue) { page = "Facebook" }
                ToolCard("Facebook Reels", "Prepare a Reel using the full source duration", Purple) { page = "Reels" }
                ToolCard("Create Thumbnail", "Make a thumbnail from a video frame", Color(0xFF9C55E8)) { page = "Thumbnail" }
                ToolCard("Privacy Control", "Choose who can view each upload", Color(0xFF24A45A)) { page = "Privacy" }
            } else {
                OutlinedButton(onClick = { page = "Home" }) { Icon(Icons.Default.ArrowBack, null); Text("  All tools") }
                Spacer(Modifier.height(16.dp))
                if (page != "Thumbnail") {
                    Text("Google Drive video link", color = Color.White, fontWeight = FontWeight.SemiBold)
                    OutlinedTextField(value = driveLink, onValueChange = { driveLink = it }, modifier = Modifier.fillMaxWidth(), placeholder = { Text("Paste a Google Drive link") }, singleLine = true)
                    Spacer(Modifier.height(12.dp))
                }
                if (page == "Thumbnail") {
                    Button(onClick = { videoPicker.launch(arrayOf("video/*")) }, modifier = Modifier.fillMaxWidth()) { Icon(Icons.Default.VideoLibrary, null); Text("  Choose video from phone") }
                    Text(videoName, color = Color.LightGray, modifier = Modifier.padding(vertical = 10.dp))
                    if (duration.isNotBlank()) Text("Video duration: $duration", color = Color.White)
                    Text("Thumbnail frame extraction is being prepared; image export will be added in the next build.", color = Color.LightGray)
                } else if (page == "Privacy") {
                    Text("Default privacy for YouTube", color = Color.White)
                    ExposedDropdownMenuBox(expanded = privacyExpanded, onExpandedChange = { privacyExpanded = !privacyExpanded }) {
                        OutlinedTextField(value = privacy, onValueChange = {}, readOnly = true, modifier = Modifier.menuAnchor().fillMaxWidth(), trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(privacyExpanded) })
                        ExposedDropdownMenu(expanded = privacyExpanded, onDismissRequest = { privacyExpanded = false }) {
                            listOf("Private", "Unlisted", "Public").forEach { option -> DropdownMenuItem(text = { Text(option) }, onClick = { privacy = option; privacyExpanded = false }) }
                        }
                    }
                    Text("Facebook audience choices will be shown when Facebook publishing is connected.", color = Color.LightGray, modifier = Modifier.padding(top = 12.dp))
                } else {
                    Text("Video privacy", color = Color.White, fontWeight = FontWeight.SemiBold)
                    ExposedDropdownMenuBox(expanded = privacyExpanded, onExpandedChange = { privacyExpanded = !privacyExpanded }) {
                        OutlinedTextField(value = privacy, onValueChange = {}, readOnly = true, modifier = Modifier.menuAnchor().fillMaxWidth(), trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(privacyExpanded) })
                        ExposedDropdownMenu(expanded = privacyExpanded, onDismissRequest = { privacyExpanded = false }) {
                            listOf("Private", "Unlisted", "Public").forEach { option -> DropdownMenuItem(text = { Text(option) }, onClick = { privacy = option; privacyExpanded = false }) }
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    Button(onClick = { status = "Ready to connect: $page • $privacy. Publishing service is not connected yet." }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Default.CloudUpload, null); Text("  Continue")
                    }
                    if (page == "Reels") Text("The app will not intentionally trim your clip. Facebook may enforce its own Reel duration and format rules.", color = Color.LightGray, modifier = Modifier.padding(top = 12.dp))
                }
                Spacer(Modifier.height(18.dp))
                Text(status, color = Color(0xFFB8C5E8))
            }
            Spacer(Modifier.height(30.dp))
            Text("Uploads start only when you choose the relevant tool.", color = Color.Gray, fontSize = 11.sp)
        }
    }
}

@Composable
fun ToolCard(title: String, subtitle: String, tint: Color, action: () -> Unit) {
    Card(onClick = action, modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp), colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(18.dp)) {
        Row(Modifier.padding(17.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(44.dp).background(tint.copy(alpha = .18f), RoundedCornerShape(13.dp)), contentAlignment = Alignment.Center) {
                Icon(Icons.Default.PlayCircle, null, tint = tint, modifier = Modifier.size(27.dp))
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Text(subtitle, color = Color.LightGray, fontSize = 12.sp)
            }
            Icon(Icons.Default.ChevronRight, null, tint = Color.LightGray)
        }
    }
}
