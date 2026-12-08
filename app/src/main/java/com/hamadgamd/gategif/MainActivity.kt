package com.hamadgamd.gategif

import android.net.Uri
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.util.Log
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

        // تهيئة المحركات الأساسية مع حماية ضد أي استثناء عند التشغيل
        try {
            sdtEngine = SdtEngine(applicationContext)
            sdtEngine.ensureFreeExecutionAndBuildPolicy()
            sdtEngine.runInternalDoctor(forceRepair = true)
        } catch (e: Exception) {
            Log.e("GateGifInit", "SdtEngine init warning: ${e.message}")
            sdtEngine = SdtEngine(applicationContext)
        }

        try {
            gifMediaEngine = GifMediaEngine(applicationContext)
            imageVaultEngine = ImageVaultEngine(applicationContext)
            localDropEngine = LocalDropEngine(applicationContext)
        } catch (e: Exception) {
            Log.e("GateGifInit", "Media/Vault/Drop init error: ${e.message}")
        }

        // تهيئة القراءة الصوتية النصية بأمان
        try {
            tts = TextToSpeech(applicationContext) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    try {
                        val res = tts?.setLanguage(Locale("ar"))
                        if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
                            tts?.language = Locale.US
                        }
                    } catch (e: Exception) {
                        Log.e("GateGifTTS", "TTS language error: ${e.message}")
                    }
                }
            }
        } catch (e: Exception) {
            Log.e("GateGifTTS", "TTS init failed: ${e.message}")
        }

        setContent {
            GateGifApp(
                sdtEngine = sdtEngine,
                gifMediaEngine = gifMediaEngine,
                imageVaultEngine = imageVaultEngine,
                localDropEngine = localDropEngine,
                onSpeak = { msg ->
                    try {
                        tts?.speak(msg, TextToSpeech.QUEUE_FLUSH, null, "gategif_tts")
                    } catch (e: Exception) {
                        Log.e("GateGifTTS", "Speak error: ${e.message}")
                    }
                }
            )
        }
    }

    override fun onDestroy() {
        try {
            tts?.stop()
            tts?.shutdown()
        } catch (_: Exception) {}
        try {
            if (::localDropEngine.isInitialized) {
                localDropEngine.stopSharedRoom()
            }
        } catch (_: Exception) {}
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
        mutableStateOf(prefs.getString("persona", "مساعد شخصي ذكي وسريع") ?: "مساعد شخصي ذكي وسريع")
    }
    var pinnedInstructions by remember {
        mutableStateOf(
            try {
                sdtEngine.getCustomInstructions().ifBlank {
                    prefs.getString("pinned", "ردود واضحة ومباشرة بدون إنترنت") ?: "ردود واضحة ومباشرة بدون إنترنت"
                }
            } catch (_: Exception) {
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
    var vaultLabelInput by remember { mutableStateOf("") }
    var vaultPinInput by remember { mutableStateOf("") }

    var roomIp by remember { mutableStateOf("127.0.0.1") }
    var roomPort by remember { mutableIntStateOf(0) }
    var nearbyDevices by remember { mutableStateOf<List<LocalDropEngine.NearbyDevice>>(emptyList()) }
    var selectedTargetDevice by remember { mutableStateOf<LocalDropEngine.NearbyDevice?>(null) }

    // تشغيل الغرفة المشتركة المحلية بأمان في الخلفية
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            try {
                localDropEngine.startSharedRoom(
                    deviceTitle = android.os.Build.MODEL ?: "GateGif-Device",
                    onFileReceived = { file, sender ->
                        coroutineScope.launch(Dispatchers.Main) {
                            messages.add(ChatMsg("النظام", "تم استلام ملف (${file.name}) من $sender", false))
                        }
                    },
                    onDevicesChanged = { devices ->
                        coroutineScope.launch(Dispatchers.Main) {
                            nearbyDevices = devices
                        }
                    }
                )
                val ip = localDropEngine.getLocalWifiIpAddress()
                val port = localDropEngine.getListeningPort()
                withContext(Dispatchers.Main) {
                    roomIp = ip
                    roomPort = port
                }
            } catch (e: Exception) {
                Log.e("GateGifRoom", "Shared room safe fallback: ${e.message}")
            }
        }
    }

    val pickImagesForGifLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetMultipleContents()
    ) { uris ->
        if (uris.isNotEmpty()) {
            pendingGifImages = uris
            showGifStudioDialog = true
        }
    }

    val pickImageForVaultLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            pendingVaultImageUri = uri
            showVaultSaveDialog = true
        }
    }

    val pickFileForRoomLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        val target = selectedTargetDevice
        if (uri != null && target != null) {
            coroutineScope.launch(Dispatchers.IO) {
                try {
                    val ok = localDropEngine.sendFileToDevice(target, uri)
                    withContext(Dispatchers.Main) {
                        Toast.makeText(
                            context,
                            if (ok) "تم إرسال الملف بنجاح إلى ${target.deviceTitle}" else "تعذر إرسال الملف",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                } catch (e: Exception) {
                    withContext(Dispatchers.Main) {
                        Toast.makeText(context, "خطأ في الإرسال: ${e.message}", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    }

    val darkBg = Color(0xFF0F172A)
    val cardBg = Color(0xFF1E293B)
    val accent = Color(0xFF38BDF8)

    Surface(modifier = Modifier.fillMaxSize(), color = darkBg) {
        Column(modifier = Modifier.fillMaxSize()) {
            // الشريط العلوي للتنقل بين المحادثة والغرفة والإعدادات
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(cardBg)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("GateGif", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    IconButton(onClick = { pickImagesForGifLauncher.launch("image/*") }) {
                        Icon(Icons.Default.GifBox, contentDescription = "GIF", tint = accent)
                    }
                    IconButton(onClick = { pickImageForVaultLauncher.launch("image/*") }) {
                        Icon(Icons.Default.Lock, contentDescription = "Vault", tint = accent)
                    }
                    IconButton(onClick = { currentScreen = if (currentScreen == "room") "chat" else "room" }) {
                        Icon(Icons.Default.Devices, contentDescription = "Room", tint = accent)
                    }
                    IconButton(onClick = { currentScreen = if (currentScreen == "settings") "chat" else "settings" }) {
                        Icon(Icons.Default.Settings, contentDescription = "Settings", tint = accent)
                    }
                }
            }

            when (currentScreen) {
                "settings" -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text("إعدادات المساعد المحلي", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        OutlinedTextField(
                            value = persona,
                            onValueChange = { persona = it },
                            label = { Text("شخصية المساعد") },
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = pinnedInstructions,
                            onValueChange = { pinnedInstructions = it },
                            label = { Text("التعليمات المثبتة") },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = autoSpeak, onCheckedChange = { autoSpeak = it })
                            Text("قراءة الردود صوتياً تلقائياً", color = Color.White)
                        }
                        Button(
                            onClick = {
                                prefs.edit()
                                    .putString("persona", persona)
                                    .putString("pinned", pinnedInstructions)
                                    .putFloat("font_size", fontSize)
                                    .putBoolean("auto_speak", autoSpeak)
                                    .apply()
                                try {
                                    sdtEngine.setAssistantStyle(persona)
                                    sdtEngine.setCustomInstructions(pinnedInstructions)
                                } catch (_: Exception) {}
                                currentScreen = "chat"
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = accent),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("حفظ الإعدادات", color = Color.Black, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                "room" -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = cardBg),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text("نقل الملفات محلياً عبر نفس شبكة Wi-Fi", color = Color.White, fontWeight = FontWeight.Bold)
                                Text("يعمل بدون إنترنت وبخصوصية تامة بين هواتفك والتابلت واللابتوب.", color = Color.Gray, fontSize = 13.sp)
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
                                        Icon(Icons.Default.Devices, contentDescription = null, tint = Color.Black)
                                        Spacer(Modifier.width(8.dp))
                                        Text("إرسال ملف إلى ${target.deviceTitle}", color = Color.Black)
                                    }
                                } else {
                                    Button(
                                        onClick = {
                                            try {
                                                roomIp = localDropEngine.getLocalWifiIpAddress()
                                                roomPort = localDropEngine.getListeningPort()
                                                nearbyDevices = localDropEngine.getCurrentDevices()
                                                messages.add(ChatMsg("النظام", "تم تحديث الغرفة المشتركة المحلية ($roomIp:$roomPort).", false))
                                            } catch (_: Exception) {}
                                            currentScreen = "chat"
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = accent)
                                    ) {
                                        Icon(Icons.Default.Devices, contentDescription = null, tint = Color.Black)
                                        Spacer(Modifier.width(8.dp))
                                        Text("تحديث والعودة للمحادثة", color = Color.Black)
                                    }
                                }
                            }
                        }
                    }
                }

                else -> {
                    Column(modifier = Modifier.fillMaxSize()) {
                        LazyColumn(
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 12.dp, vertical = 8.dp),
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
                                            color = if (msg.isUser) Color.Black else Color.White,
                                            fontSize = fontSize.sp,
                                            modifier = Modifier.padding(12.dp)
                                        )
                                    }
                                }
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            IconButton(
                                onClick = { pickImagesForGifLauncher.launch("image/*") },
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
                                        val reply = try {
                                            val plan = sdtEngine.prepareExecutionPlan(userPrompt)
                                            "تم استلام أمرك ($userPrompt) ضمن (${plan.intentCategory}) مع ($persona) - التعليمات: $pinnedInstructions"
                                        } catch (_: Exception) {
                                            "تم استلام رسالتك: $userPrompt ($persona)"
                                        }
                                        messages.add(ChatMsg("GateGif", reply, false))
                                        if (autoSpeak) onSpeak(reply)
                                        inputText = ""
                                    }
                                },
                                modifier = Modifier.background(accent, RoundedCornerShape(12.dp))
                            ) {
                                Icon(Icons.Default.Send, contentDescription = "إرسال", tint = Color.Black)
                            }
                        }
                    }
                }
            }
        }
    }

    // نافذة تحويل الصور إلى GIF
    if (showGifStudioDialog && pendingGifImages.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = { showGifStudioDialog = false },
            title = { Text("استوديو GIF المحلي") },
            text = { Text("تم اختيار ${pendingGifImages.size} صور. هل تريد دمجها في ملف GIF الآن؟") },
            confirmButton = {
                TextButton(onClick = {
                    val imgs = pendingGifImages
                    showGifStudioDialog = false
                    coroutineScope.launch(Dispatchers.IO) {
                        try {
                            val gifFile = gifMediaEngine.createAnimatedGifFromUris(imgs, 500)
                            withContext(Dispatchers.Main) {
                                if (gifFile != null) {
                                    messages.add(ChatMsg("GateGif", "تم إنشاء ملف GIF بنجاح: ${gifFile.absolutePath}", false))
                                } else {
                                    Toast.makeText(context, "تعذر إنشاء GIF", Toast.LENGTH_SHORT).show()
                                }
                            }
                        } catch (e: Exception) {
                            withContext(Dispatchers.Main) {
                                Toast.makeText(context, "خطأ في إنشاء GIF: ${e.message}", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                }) { Text("إنشاء GIF") }
            },
            dismissButton = {
                TextButton(onClick = { showGifStudioDialog = false }) { Text("إلغاء") }
            }
        )
    }

    // نافذة حفظ صورة في الخزنة المشفرة
    if (showVaultSaveDialog && pendingVaultImageUri != null) {
        AlertDialog(
            onDismissRequest = { showVaultSaveDialog = false },
            title = { Text("حفظ في خزنة الصور المشفرة") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = vaultLabelInput,
                        onValueChange = { vaultLabelInput = it },
                        label = { Text("اسم الصورة") }
                    )
                    OutlinedTextField(
                        value = vaultPinInput,
                        onValueChange = { vaultPinInput = it },
                        label = { Text("رمز PIN (اختياري)") }
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val uri = pendingVaultImageUri
                    val label = vaultLabelInput.ifBlank { "صورة محفوظة" }
                    val pin = vaultPinInput
                    showVaultSaveDialog = false
                    if (uri != null) {
                        coroutineScope.launch(Dispatchers.IO) {
                            try {
                                val saved = imageVaultEngine.saveImageToVault(uri, label, pin, true)
                                withContext(Dispatchers.Main) {
                                    Toast.makeText(
                                        context,
                                        if (saved != null) "تم حفظ الصورة في الخزنة بأمان" else "فشل الحفظ",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            } catch (e: Exception) {
                                withContext(Dispatchers.Main) {
                                    Toast.makeText(context, "خطأ في الخزنة: ${e.message}", Toast.LENGTH_SHORT).show()
                                }
                            }
                        }
                    }
                }) { Text("حفظ") }
            },
            dismissButton = {
                TextButton(onClick = { showVaultSaveDialog = false }) { Text("إلغاء") }
            }
        )
    }
}
