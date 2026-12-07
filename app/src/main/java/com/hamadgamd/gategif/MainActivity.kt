package com.hamadgamd.gategif

import android.net.Uri
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.GifBox
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

data class ChatMsg(val sender: String, val text: String, val isUser: Boolean)

class MainActivity : ComponentActivity() {
    private var tts: TextToSpeech? = null
    private lateinit var sdtEngine: SdtEngine
    private lateinit var gifMediaEngine: GifMediaEngine
    private lateinit var imageVaultEngine: ImageVaultEngine
    private lateinit var localDropEngine: LocalDropEngine

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        sdtEngine = SdtEngine(this)
        gifMediaEngine = GifMediaEngine(this)
        imageVaultEngine = ImageVaultEngine(this)
        localDropEngine = LocalDropEngine(this)

        sdtEngine.ensureFreeExecutionAndBuildPolicy()
        sdtEngine.runInternalDoctor(forceRepair = true)

        Thread.setDefaultUncaughtExceptionHandler { _, throwable ->
            android.util.Log.e("GateGifSelfHeal", "Recovered: ${throwable.message}")
        }

        tts = TextToSpeech(this) { status ->
            if (status == TextToSpeech.SUCCESS) {
                tts?.language = Locale("ar")
            }
        }

        setContent {
            GateGifApp(
                sdtEngine = sdtEngine,
                gifMediaEngine = gifMediaEngine,
                imageVaultEngine = imageVaultEngine,
                localDropEngine = localDropEngine,
                onSpeak = { msg ->
                    tts?.speak(msg, TextToSpeech.QUEUE_FLUSH, null, null)
                }
            )
        }
    }

    override fun onDestroy() {
        tts?.stop()
        tts?.shutdown()
        if (::localDropEngine.isInitialized) {
            localDropEngine.stopSharedRoom()
        }
        super.onDestroy()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GateGifApp(
    sdtEngine: SdtEngine,
    gifMediaEngine: GifMediaEngine,
    imageVaultEngine: ImageVaultEngine,
    localDropEngine: LocalDropEngine,
    onSpeak: (String) -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val prefs = remember { context.getSharedPreferences("gategif_prefs", 0) }

    var currentScreen by remember { mutableStateOf("chat") }
    var persona by remember {
        mutableStateOf(
            prefs.getString("persona", "مساعد شخصي ذكي وسريع") ?: "مساعد شخصي ذكي وسريع"
        )
    }
    var pinnedInstructions by remember {
        mutableStateOf(
            sdtEngine.getCustomInstructions().ifBlank {
                prefs.getString("pinned", "ردود واضحة ومباشرة بدون إنترنت") ?: "ردود واضحة ومباشرة بدون إنترنت"
            }
        )
    }
    var fontSize by remember { mutableFloatStateOf(prefs.getFloat("font_size", 16f)) }
    var autoSpeak by remember { mutableStateOf(prefs.getBoolean("auto_speak", true)) }

    var inputText by remember { mutableStateOf("") }
    val messages = remember {
        mutableStateListOf(
            ChatMsg("GateGif", "أهلاً بك في GateGif. مساعدك الخاص يعمل محلياً وبخصوصية تامة.", false)
        )
    }

    var pendingGifImages by remember { mutableStateOf<List<Uri>>(emptyList()) }
    var showGifStudioDialog by remember { mutableStateOf(false) }

    var pendingVaultImageUri by remember { mutableStateOf<Uri?>(null) }
    var showVaultSaveDialog by remember { mutableStateOf(false) }
    var showVaultListDialog by remember { mutableStateOf(false) }
    var vaultLabelInput by remember { mutableStateOf("") }
    var vaultPinInput by remember { mutableStateOf("") }
    var vaultLockChecked by remember { mutableStateOf(true) }

    var roomIp by remember { mutableStateOf("") }
    var roomPort by remember { mutableIntStateOf(0) }
    var nearbyDevices by remember { mutableStateOf<List<LocalDropEngine.NearbyDevice>>(emptyList()) }
    var selectedTargetDevice by remember { mutableStateOf<LocalDropEngine.NearbyDevice?>(null) }

    val pickImagesForGifLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetMultipleContents()
    ) { uris ->
        if (uris.isNotEmpty()) {
            pendingGifImages = uris
            showGifStudioDialog = true
        } else {
            messages.add(ChatMsg("النظام", "لم يتم اختيار صور لإنشاء GIF.", false))
        }
    }

    val pickAudioForGifLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { audioUri ->
        val imagesSnapshot = pendingGifImages
        if (audioUri != null && imagesSnapshot.isNotEmpty()) {
            messages.add(ChatMsg("GitGif", "جاري دمج ${imagesSnapshot.size} صور مع الصوت المختار...", false))
            coroutineScope.launch(Dispatchers.IO) {
                try {
                    val result = gifMediaEngine.createAnimatedMediaWithAudio(imagesSnapshot, audioUri)
                    withContext(Dispatchers.Main) {
                        messages.add(
                            ChatMsg(
                                "GitGif",
                                "تم إنشاء الفيديو المتحرك مع الصوت بنجاح (${result.framesCount} إطارات):\n${result.outputFile.absolutePath}",
                                false
                            )
                        )
                    }
                } catch (e: Exception) {
                    withContext(Dispatchers.Main) {
                        messages.add(ChatMsg("النظام", "تعذر دمج الصوت: ${e.message ?: "خطأ غير متوقع"}", false))
                    }
                }
            }
        }
    }

    val pickImageForVaultLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            pendingVaultImageUri = uri
            vaultLabelInput = ""
            vaultPinInput = ""
            vaultLockChecked = true
            showVaultSaveDialog = true
        }
    }

    val pickFileForRoomLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { fileUri ->
        val target = selectedTargetDevice
        if (fileUri != null && target != null) {
            messages.add(ChatMsg("GitGif", "جاري إرسال الملف عبر الواي فاي المحلي إلى ${target.deviceTitle}...", false))
            localDropEngine.sendFileToDevice(
                targetHost = target.hostAddress,
                targetPort = target.port,
                fileUri = fileUri,
                onSuccess = { sentName ->
                    coroutineScope.launch(Dispatchers.Main) {
                        messages.add(ChatMsg("GitGif", "تم إرسال الملف بنجاح: $sentName", false))
                    }
                },
                onError = { err ->
                    coroutineScope.launch(Dispatchers.Main) {
                        messages.add(ChatMsg("النظام", "تعذر الإرسال: $err", false))
                    }
                }
            )
        }
    }

    LaunchedEffect(currentScreen) {
        if (currentScreen == "room") {
            localDropEngine.startSharedRoom(
                onFileReceived = { file, sender ->
                    coroutineScope.launch(Dispatchers.Main) {
                        messages.add(
                            ChatMsg(
                                "الغرفة المشتركة",
                                "تم استلام ملف من ($sender):\n${file.absolutePath}",
                                false
                            )
                        )
                    }
                },
                onDevicesUpdated = { devices ->
                    coroutineScope.launch(Dispatchers.Main) {
                        nearbyDevices = devices
                    }
                }
            )
            roomIp = localDropEngine.getLocalWifiIpAddress()
            roomPort = localDropEngine.getListeningPort()
            nearbyDevices = localDropEngine.getCurrentDevices()
        }
    }

    if (showGifStudioDialog) {
        AlertDialog(
            onDismissRequest = { showGifStudioDialog = false },
            title = { Text("استوديو GIF (${pendingGifImages.size} صور)") },
            text = { Text("اختر تصدير الصور كملف GIF متحرك أو دمجها مع مقطع صوتي.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showGifStudioDialog = false
                        val imagesSnapshot = pendingGifImages
                        messages.add(ChatMsg("GitGif", "جاري تحويل ${imagesSnapshot.size} صور إلى GIF...", false))
                        coroutineScope.launch(Dispatchers.IO) {
                            try {
                                val res = gifMediaEngine.createAnimatedGif(imagesSnapshot)
                                withContext(Dispatchers.Main) {
                                    messages.add(
                                        ChatMsg(
                                            "GitGif",
                                            "تم إنشاء الـ GIF بنجاح (${res.framesCount} إطارات):\n${res.outputFile.absolutePath}",
                                            false
                                        )
                                    )
                                }
                            } catch (e: Exception) {
                                withContext(Dispatchers.Main) {
                                    messages.add(ChatMsg("النظام", "تعذر إنشاء الـ GIF: ${e.message ?: "خطأ"}", false))
                                }
                            }
                        }
                    }
                ) {
                    Text("تصدير GIF")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showGifStudioDialog = false
                        pickAudioForGifLauncher.launch("audio/*")
                    }
                ) {
                    Text("دمج مع صوت")
                }
            }
        )
    }

    if (showVaultSaveDialog && pendingVaultImageUri != null) {
        AlertDialog(
            onDismissRequest = { showVaultSaveDialog = false },
            title = { Text("حفظ صورة في الخزنة") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = vaultLabelInput,
                        onValueChange = { vaultLabelInput = it },
                        label = { Text("اسم الصورة (اختياري)") },
                        singleLine = true
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("قفل برقم سري")
                        Switch(checked = vaultLockChecked, onCheckedChange = { vaultLockChecked = it })
                    }
                    if (vaultLockChecked) {
                        OutlinedTextField(
                            value = vaultPinInput,
                            onValueChange = { vaultPinInput = it },
                            label = { Text("الرقم السري (4 أرقام فأكثر)") },
                            singleLine = true
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val uri = pendingVaultImageUri ?: return@TextButton
                        if (vaultLockChecked) {
                            if (vaultPinInput.trim().length < 4) {
                                Toast.makeText(context, "اكتب رقماً سرياً من 4 أرقام فأكثر", Toast.LENGTH_SHORT).show()
                                return@TextButton
                            }
                            if (!imageVaultEngine.hasPin()) {
                                imageVaultEngine.setOrChangePin(vaultPinInput.trim())
                            }
                            val saved = imageVaultEngine.savePhotoFromUri(uri, vaultLabelInput, true, vaultPinInput.trim())
                            if (saved != null) {
                                messages.add(ChatMsg("GitGif", "تم حفظ وقفل الصورة برقم سري: ${saved.label}", false))
                                showVaultSaveDialog = false
                            } else {
                                Toast.makeText(context, "الرقم السري غير صحيح", Toast.LENGTH_SHORT).show()
                            }
                        } else {
                            val saved = imageVaultEngine.savePhotoFromUri(uri, vaultLabelInput, false, null)
                            if (saved != null) {
                                messages.add(ChatMsg("GitGif", "تم حفظ الصورة بحالة مفتوحة:\n${saved.filePath}", false))
                            }
                            showVaultSaveDialog = false
                        }
                    }
                ) {
                    Text("حفظ")
                }
            },
            dismissButton = {
                TextButton(onClick = { showVaultSaveDialog = false }) {
                    Text("إلغاء")
                }
            }
        )
    }

    if (showVaultListDialog) {
        val vaultItems = remember(showVaultListDialog) { imageVaultEngine.getAllItems() }
        AlertDialog(
            onDismissRequest = { showVaultListDialog = false },
            title = { Text("صور الخزنة (${vaultItems.size})") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (vaultItems.isEmpty()) {
                        Text("لا توجد صور محفوظة بعد.")
                    } else {
                        vaultItems.take(8).forEach { item ->
                            val statusLabel = if (item.isLocked) "🔒 مقفولة" else "🔓 مفتوحة"
                            Text(
                                "${item.label} ($statusLabel)\n${item.filePath}",
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showVaultListDialog = false
                        pickImageForVaultLauncher.launch("image/*")
                    }
                ) {
                    Text("إضافة صورة")
                }
            },
            dismissButton = {
                TextButton(onClick = { showVaultListDialog = false }) {
                    Text("إغلاق")
                }
            }
        )
    }

    val darkBg = Color(0xFF0A0A0C)
    val cardBg = Color(0xFF14141A)
    val accent = Color(0xFF6C63FF)

    Scaffold(
        containerColor = darkBg,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        when (currentScreen) {
                            "settings" -> "الإعدادات"
                            "room" -> "الغرفة المشتركة (Wi-Fi)"
                            else -> "GateGif"
                        },
                        color = Color.White,
                        fontWeight = FontWeight.Bold
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = darkBg),
                actions = {
                    IconButton(onClick = { showVaultListDialog = true }) {
                        Icon(
                            Icons.Default.Lock,
                            contentDescription = "خزنة الصور",
                            tint = Color.White
                        )
                    }
                    IconButton(onClick = { currentScreen = if (currentScreen == "room") "chat" else "room" }) {
                        Icon(
                            Icons.Default.Devices,
                            contentDescription = "الغرفة المشتركة",
                            tint = if (currentScreen == "room") accent else Color.White
                        )
                    }
                    IconButton(onClick = { currentScreen = if (currentScreen == "settings") "chat" else "settings" }) {
                        Icon(
                            Icons.Default.Settings,
                            contentDescription = "الإعدادات",
                            tint = if (currentScreen == "settings") accent else Color.White
                        )
                    }
                }
            )
        }
    ) { padding ->
        Box(modifier = Modifier.padding(padding).fillMaxSize()) {
            when (currentScreen) {
                "settings" -> {
                    Column(
                        modifier = Modifier.fillMaxSize().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        OutlinedTextField(
                            value = persona,
                            onValueChange = { persona = it },
                            label = { Text("شخصية المساعد (System Prompt)") },
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = pinnedInstructions,
                            onValueChange = { pinnedInstructions = it },
                            label = { Text("التعليمات الثابتة والتطوير الذاتي") },
                            minLines = 3,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text("حجم الخط: ${fontSize.toInt()}sp", color = Color.White)
                        Slider(value = fontSize, onValueChange = { fontSize = it }, valueRange = 13f..24f)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("قراءة الردود صوتياً تلقائياً", color = Color.White)
                            Switch(checked = autoSpeak, onCheckedChange = { autoSpeak = it })
                        }
                        Button(
                            onClick = {
                                prefs.edit()
                                    .putString("persona", persona)
                                    .putString("pinned", pinnedInstructions)
                                    .putFloat("font_size", fontSize)
                                    .putBoolean("auto_speak", autoSpeak)
                                    .apply()
                                sdtEngine.setAssistantStyle(persona)
                                sdtEngine.setCustomInstructions(pinnedInstructions)
                                currentScreen = "chat"
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = accent),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("حفظ الإعدادات")
                        }
                    }
                }

                "room" -> {
                    Column(
                        modifier = Modifier.fillMaxSize().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Card(colors = CardDefaults.cardColors(containerColor = cardBg), modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("نقل الملفات محلياً عبر نفس شبكة Wi-Fi", color = Color.White, fontWeight = FontWeight.Bold)
                                Text("يعمل بدون إنترنت وبخصوصية كاملة بين هاتفك والتابلت واللابتوب", color = Color.Gray, fontSize = 13.sp)
                                Text("عنوان جهازك: $roomIp | المنفذ: $roomPort", color = Color.White, fontSize = 13.sp)
                                Text("الأجهزة القريبة المكتشفة: ${nearbyDevices.size}", color = Color.Gray, fontSize = 13.sp)

                                if (nearbyDevices.isNotEmpty()) {
                                    val target = nearbyDevices.first()
                                    Button(
                                        onClick = {
                                            selectedTargetDevice = target
                                            pickFileForRoomLauncher.launch("*/*")
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = accent)
                                    ) {
                                        Icon(Icons.Default.Devices, contentDescription = null)
                                        Spacer(Modifier.width(8.dp))
                                        Text("إرسال ملف إلى ${target.deviceTitle}")
                                    }
                                } else {
                                    Button(
                                        onClick = {
                                            roomIp = localDropEngine.getLocalWifiIpAddress()
                                            roomPort = localDropEngine.getListeningPort()
                                            nearbyDevices = localDropEngine.getCurrentDevices()
                                            messages.add(ChatMsg("النظام", "تم تحديث الغرفة المشتركة المحلية ($roomIp:$roomPort).", false))
                                            currentScreen = "chat"
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = accent)
                                    ) {
                                        Icon(Icons.Default.Devices, contentDescription = null)
                                        Spacer(Modifier.width(8.dp))
                                        Text("تحديث والعودة للمحادثة")
                                    }
                                }
                            }
                        }
                    }
                }

                else -> {
                    Column(modifier = Modifier.fillMaxSize()) {
                        LazyColumn(
                            modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(messages) { msg ->
                                Box(
                                    modifier = Modifier.fillMaxWidth(),
                                    contentAlignment = if (msg.isUser) Alignment.CenterEnd else Alignment.CenterStart
                                ) {
                                    Surface(
                                        color = if (msg.isUser) accent else cardBg,
                                        shape = RoundedCornerShape(16.dp),
                                        modifier = Modifier.widthIn(max = 310.dp)
                                    ) {
                                        Text(
                                            text = msg.text,
                                            color = Color.White,
                                            fontSize = fontSize.sp,
                                            modifier = Modifier.padding(12.dp)
                                        )
                                    }
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth().padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            IconButton(
                                onClick = {
                                    pickImagesForGifLauncher.launch("image/*")
                                },
                                modifier = Modifier.background(cardBg, RoundedCornerShape(12.dp))
                            ) {
                                Icon(Icons.Default.GifBox, contentDescription = "GIF", tint = Color.White)
                            }

                            OutlinedTextField(
                                value = inputText,
                                onValueChange = { inputText = it },
                                placeholder = { Text("اكتب رسالتك...", fontSize = 14.sp) },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )

                            IconButton(
                                onClick = {
                                    if (inputText.isNotBlank()) {
                                        val userPrompt = inputText.trim()
                                        messages.add(ChatMsg("أنت", userPrompt, true))
                                        val plan = sdtEngine.prepareExecutionPlan(userPrompt)
                                        val reply = "تم استلام أمرك ($userPrompt) ضمن (${plan.intentCategory}) مع ($persona) - التعليمات: $pinnedInstructions"
                                        messages.add(ChatMsg("GateGif", reply, false))
                                        if (autoSpeak) onSpeak(reply)
                                        inputText = ""
                                    }
                                },
                                modifier = Modifier.background(accent, RoundedCornerShape(12.dp))
                            ) {
                                Icon(Icons.Default.Send, contentDescription = "إرسال", tint = Color.White)
                            }
                        }
                    }
                }
            }
        }
    }
}
