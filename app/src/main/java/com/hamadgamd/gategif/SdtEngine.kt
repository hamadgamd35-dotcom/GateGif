package com.hamadgamd.gategif

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/**
 * نواة محرك نظرية المطوّر الذكي (SDT) والذاكرة المحلية الخاصة بمشروع GitGif.
 * تعمل بشكل خصوصي محلي لحفظ التعليمات المخصصة، إدارة الذاكرة،
 * وتطبيق خطوات التحليل والتخطيط والتنفيذ والتوثيق والتطوير التراكمي.
 */
class SdtEngine(context: Context) {

    // مخزن محلي خاص بالمشروع لحفظ التعليمات والذاكرة والتفضيلات
    private val prefs: SharedPreferences =
        context.getSharedPreferences("GitGif_SDT_PrivateStore", Context.MODE_PRIVATE)

    // أمر معلق ينتظر موافقة صريحة من المستخدم (عبر الكتابة أو الإدخال الصوتي) قبل التنفيذ
    data class PendingApprovalAction(
        val actionId: String,
        val actionType: String,
        val summary: String,
        val payload: String = "",
        val createdAtMillis: Long = System.currentTimeMillis()
    )

    // وحدة تطوير أو مهارة أو قاعدة قابلة للإضافة والتطوير بواسطة المساعد محلياً
    data class AssistantExtensionModule(
        val id: String,
        val name: String,
        val category: String,
        val instructionRule: String,
        val triggerKeyword: String = "",
        val enabled: Boolean = true,
        val updatedAt: Long = System.currentTimeMillis()
    )

    // أنواع الأدوار الداخلية عند تقسيم المهام وتوزيع الأدوار
    enum class SdtRole(val label: String) {
        UI_ARCHITECT("مهندس الواجهات"),
        CORE_ENGINEER("مطور المنطق والنظام"),
        MEMORY_KEEPER("حارس الذاكرة والتعليمات"),
        MEDIA_SPECIALIST("مختص الصور والصوت والـ GIF"),
        WELLNESS_ADVISOR("الطبيب الداخلي")
    }

    // خطة تنفيذ منظمة تنتج عن تحليل الأمر وتقسيم المهام وتوزيع الأدوار
    data class SdtExecutionPlan(
        val rawCommand: String,
        val normalizedCommand: String,
        val intentCategory: String,
        val tasks: List<String>,
        val assignedRoles: List<SdtRole>,
        val dependenciesNote: String,
        val enrichedPrompt: String
    )

    // تقرير الفحص والمعالجة الذاتية للنظام (الطبيب الداخلي)
    data class SelfHealingReport(
        val checkedAtMillis: Long,
        val detectedIssues: List<String>,
        val appliedFixes: List<String>,
        val isHealthyNow: Boolean
    ) {
        fun toReadableSummary(): String {
            return buildString {
                append("حالة النظام بعد الفحص: ")
                append(if (isHealthyNow) "سليم ومستقر ✅\n" else "يحتاج متابعة ⚠️\n")
                append("المشكلات المكتشفة (${detectedIssues.size}):\n")
                if (detectedIssues.isEmpty()) {
                    append("- لا توجد أعطال أو تعارضات.\n")
                } else {
                    detectedIssues.forEach { append("- $it\n") }
                }
                append("\nالإصلاحات المنفذة تلقائياً (${appliedFixes.size}):\n")
                if (appliedFixes.isEmpty()) {
                    append("- لم تكن هناك حاجة لإصلاحات.\n")
                } else {
                    appliedFixes.forEach { append("- $it\n") }
                }
            }.trim()
        }
    }

    companion object {
        private const val KEY_CUSTOM_INSTRUCTIONS = "sdt_custom_instructions"
        private const val KEY_MEMORY_ENTRIES = "sdt_memory_entries"
        private const val KEY_ASSISTANT_GENDER = "sdt_assistant_gender"
        private const val KEY_ASSISTANT_STYLE = "sdt_assistant_style"
        private const val KEY_THEME_MODE = "sdt_theme_mode"
        private const val KEY_FONT_SCALE = "sdt_font_scale"
        private const val KEY_PROJECTS_JSON = "sdt_projects_json"
        private const val KEY_ACTIVE_PROJECT_ID = "sdt_active_project_id"
        private const val KEY_LAST_DOCTOR_REPORT = "sdt_last_doctor_report"
        private const val KEY_PENDING_APPROVAL = "sdt_pending_approval"
        private const val KEY_ASSISTANT_EXTENSIONS = "sdt_assistant_extensions"
        private const val KEY_FREE_BUILD_EXECUTION = "sdt_free_build_execution"
    }

    // نموذج مشروع محلي يدعم الحفظ والأرشفة والاستئناف والتوثيق
    data class GitGifProject(
        val id: String,
        val title: String,
        val description: String,
        val notes: String,
        val isArchived: Boolean = false,
        val updatedAt: Long = System.currentTimeMillis()
    )

    // 1. استقبال الأمر وتحليله وبناء خطة تنفيذ واضحة
    fun prepareExecutionPlan(command: String): SdtExecutionPlan {
        val cleaned = command.trim()
        val lower = cleaned.lowercase(Locale.ROOT)

        val intentCategory: String
        val tasks: List<String>
        val roles: List<SdtRole>
        val dependencies: String

        when {
            lower.contains("احذف كل المحادثات") ||
                lower.contains("امسح المحادثات") ||
                lower.contains("حذف المحادثات") ||
                lower.contains("تنظيف") -> {
                intentCategory = "إدارة الجلسة والذاكرة المؤقتة"
                tasks = listOf(
                    "التحقق من أمر المسح",
                    "تنظيف سجل المحادثة الحالي",
                    "إعادة ضبط الواجهة الرئيسية وحفظ الاستمرارية"
                )
                roles = listOf(SdtRole.MEMORY_KEEPER, SdtRole.UI_ARCHITECT)
                dependencies = "لا يتطلب اتصالاً خارجياً؛ ينفذ مباشرة على واجهة العرض الحالية."
            }

            lower.startsWith("ارسم ") ||
                lower.startsWith("ولد صورة ") ||
                lower.contains("gif") ||
                lower.contains("صورة") ||
                lower.contains("معرض") -> {
                intentCategory = "معالجة الصور والوسائط"
                tasks = listOf(
                    "استخراج وصف الصورة أو تحديد مصدر الوسائط",
                    "التحقق من جاهزية المسار المحلي أو مفتاح الخدمة",
                    "توليد أو تجهيز الملف وحفظه في مجلد المشروع المحلي"
                )
                roles = listOf(SdtRole.MEDIA_SPECIALIST, SdtRole.CORE_ENGINEER)
                dependencies = "يتطلب صلاحية الوصول للوسائط المحلية أو مفتاح خدمة التوليد."
            }

            lower.contains("تعليمات") ||
                lower.contains("احفظ") ||
                lower.contains("تذكر") ||
                lower.contains("ذاكرة") -> {
                intentCategory = "التطوير الذاتي والذاكرة المحلية"
                tasks = listOf(
                    "استخلاص القاعدة أو المعلومة الجديدة",
                    "تحديث الذاكرة المحلية الخاصة بالمستخدم",
                    "تفعيل القاعدة في السياق القادم"
                )
                roles = listOf(SdtRole.MEMORY_KEEPER, SdtRole.CORE_ENGINEER)
                dependencies = "يعتمد على التخزين المحلي المشترك GitGif_SDT_PrivateStore."
            }

            else -> {
                intentCategory = "تطوير واستجابة ذكية"
                tasks = listOf(
                    "فهم السياق والهدف من الطلب",
                    "دمج التعليمات المخصصة والذاكرة المحلية",
                    "توليد استجابة دقيقة ومراجعة الجودة قبل الاعتماد"
                )
                roles = listOf(SdtRole.CORE_ENGINEER, SdtRole.MEMORY_KEEPER)
                dependencies = "يعتمد على السياق المحفوظ محلياً ووضع التشغيل المختار."
            }
        }

        autoLearnFromCommand(cleaned)
        val enrichedPrompt = buildEnrichedPrompt(cleaned, intentCategory)

        return SdtExecutionPlan(
            rawCommand = cleaned,
            normalizedCommand = lower,
            intentCategory = intentCategory,
            tasks = tasks,
            assignedRoles = roles,
            dependenciesNote = dependencies,
            enrichedPrompt = enrichedPrompt
        )
    }

    // بناء النص النهائي الممزوج بالتعليمات المخصصة وشخصية المساعد والذاكرة المحلية
    fun buildEnrichedPrompt(userMessage: String, category: String = "عام"): String {
        val builder = StringBuilder()
        val instructions = getCustomInstructions()
        val style = getAssistantStyle()
        val gender = getAssistantGender()
        val memories = getMemoryEntries()

        builder.append("أنت مساعد ذكي داخل تطبيق GitGif تعمل وفق أسلوب منظم ودقيق.\n")
        builder.append("نوع المهمة الحالية: $category\n")
        builder.append("أسلوب التواصل المطلوب: $style\n")
        builder.append("تفضيل الشخصية الصوتية/الجنس: $gender\n")

        if (instructions.isNotBlank()) {
            builder.append("\n[التعليمات المخصصة للمستخدم - يجب الالتزام بها بدقة]:\n")
            builder.append(instructions).append("\n")
        }

        if (memories.isNotEmpty()) {
            builder.append("\n[الذاكرة المحلية المحفوظة]:\n")
            memories.takeLast(10).forEach { item ->
                builder.append("- ").append(item).append("\n")
            }
        }

        val activeExtensions = getAssistantExtensions().filter { it.enabled }
        if (activeExtensions.isNotEmpty()) {
            builder.append("\n[وحدات التطوير والمهارات المضافة بواسطة المساعد]:\n")
            activeExtensions.takeLast(10).forEach { ext ->
                builder.append("- (${ext.name}) [${ext.category}]: ").append(ext.instructionRule)
                if (ext.triggerKeyword.isNotBlank()) {
                    builder.append(" | مفتاح التفعيل: ").append(ext.triggerKeyword)
                }
                builder.append("\n")
            }
        }

        builder.append("\n[رسالة المستخدم الحالية]:\n").append(userMessage)
        return builder.toString()
    }

    // استخراج التفضيلات أو التعليمات السريعة وحفظها تلقائياً في الذاكرة المحلية
    private fun autoLearnFromCommand(command: String) {
        try {
            val trimmed = command.trim()
            if (trimmed.startsWith("تذكر أن ") || trimmed.startsWith("احفظ أن ")) {
                val fact = trimmed.removePrefix("تذكر أن ").removePrefix("احفظ أن ").trim()
                if (fact.isNotEmpty()) {
                    addMemoryEntry(fact)
                }
            }
        } catch (_: Exception) {
        }
    }

    // --- إدارة التعليمات المخصصة ---
    fun setCustomInstructions(instructions: String) {
        prefs.edit().putString(KEY_CUSTOM_INSTRUCTIONS, instructions.trim()).apply()
    }

    fun getCustomInstructions(): String {
        return prefs.getString(KEY_CUSTOM_INSTRUCTIONS, "") ?: ""
    }

    // --- إدارة الذاكرة المحلية ---
    fun addMemoryEntry(entry: String) {
        val cleaned = entry.trim()
        if (cleaned.isEmpty()) return
        val current = getMemoryEntries().toMutableList()
        if (!current.contains(cleaned)) {
            current.add(cleaned)
            saveMemoryList(current)
        }
    }

    fun getMemoryEntries(): List<String> {
        val rawJson = prefs.getString(KEY_MEMORY_ENTRIES, "[]") ?: "[]"
        return try {
            val array = JSONArray(rawJson)
            val list = mutableListOf<String>()
            for (i in 0 until array.length()) {
                val item = array.optString(i)
                if (!item.isNullOrBlank()) {
                    list.add(item)
                }
            }
            list
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun clearMemoryEntries() {
        prefs.edit().putString(KEY_MEMORY_ENTRIES, "[]").apply()
    }

    private fun saveMemoryList(items: List<String>) {
        val array = JSONArray()
        items.forEach { array.put(it) }
        prefs.edit().putString(KEY_MEMORY_ENTRIES, array.toString()).apply()
    }

    // --- إعدادات الشخصية والجنس والمظهر وحجم الخط ---
    fun setAssistantGender(gender: String) {
        prefs.edit().putString(KEY_ASSISTANT_GENDER, gender).apply()
    }

    fun getAssistantGender(): String {
        return prefs.getString(KEY_ASSISTANT_GENDER, "افتراضي") ?: "افتراضي"
    }

    fun setAssistantStyle(style: String) {
        prefs.edit().putString(KEY_ASSISTANT_STYLE, style).apply()
    }

    fun getAssistantStyle(): String {
        return prefs.getString(KEY_ASSISTANT_STYLE, "واضح، عملي، ومباشر") ?: "واضح، عملي، ومباشر"
    }

    fun setThemeMode(themeMode: String) {
        prefs.edit().putString(KEY_THEME_MODE, themeMode).apply()
    }

    fun getThemeMode(): String {
        return prefs.getString(KEY_THEME_MODE, "أبيض") ?: "أبيض"
    }

    fun setFontScale(scale: Float) {
        val safeScale = scale.coerceIn(0.85f, 1.4f)
        prefs.edit().putFloat(KEY_FONT_SCALE, safeScale).apply()
    }

    fun getFontScale(): Float {
        return prefs.getFloat(KEY_FONT_SCALE, 1.0f)
    }

    // --- نظام إدارة المشاريع ---
    fun getAllProjects(): List<GitGifProject> {
        val raw = prefs.getString(KEY_PROJECTS_JSON, "[]") ?: "[]"
        return try {
            val arr = JSONArray(raw)
            val result = mutableListOf<GitGifProject>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id")
                val title = obj.optString("title")
                if (id.isNotBlank() && title.isNotBlank()) {
                    result.add(
                        GitGifProject(
                            id = id,
                            title = title,
                            description = obj.optString("description"),
                            notes = obj.optString("notes"),
                            isArchived = obj.optBoolean("isArchived", false),
                            updatedAt = obj.optLong("updatedAt", System.currentTimeMillis())
                        )
                    )
                }
            }
            result.sortedByDescending { it.updatedAt }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun saveProjectsList(projects: List<GitGifProject>) {
        val arr = JSONArray()
        projects.forEach { p ->
            arr.put(
                JSONObject().apply {
                    put("id", p.id)
                    put("title", p.title)
                    put("description", p.description)
                    put("notes", p.notes)
                    put("isArchived", p.isArchived)
                    put("updatedAt", p.updatedAt)
                }
            )
        }
        prefs.edit().putString(KEY_PROJECTS_JSON, arr.toString()).apply()
    }

    fun createProject(title: String, description: String, initialNotes: String = ""): GitGifProject? {
        val cleanTitle = title.trim()
        if (cleanTitle.isEmpty()) return null

        val newProject = GitGifProject(
            id = "proj_${System.currentTimeMillis()}",
            title = cleanTitle,
            description = description.trim(),
            notes = initialNotes.trim(),
            isArchived = false,
            updatedAt = System.currentTimeMillis()
        )
        val updated = getAllProjects().toMutableList().apply {
            add(0, newProject)
        }
        saveProjectsList(updated)
        setActiveProjectId(newProject.id)
        return newProject
    }

    fun updateProjectNotes(projectId: String, newNotes: String): Boolean {
        val list = getAllProjects().toMutableList()
        val idx = list.indexOfFirst { it.id == projectId }
        if (idx == -1) return false

        val current = list[idx]
        list[idx] = current.copy(
            notes = newNotes,
            isArchived = false,
            updatedAt = System.currentTimeMillis()
        )
        saveProjectsList(list)
        return true
    }

    fun setProjectArchived(projectId: String, archived: Boolean): Boolean {
        val list = getAllProjects().toMutableList()
        val idx = list.indexOfFirst { it.id == projectId }
        if (idx == -1) return false

        list[idx] = list[idx].copy(
            isArchived = archived,
            updatedAt = System.currentTimeMillis()
        )
        saveProjectsList(list)
        if (archived && getActiveProjectId() == projectId) {
            prefs.edit().remove(KEY_ACTIVE_PROJECT_ID).apply()
        }
        return true
    }

    fun deleteProject(projectId: String): Boolean {
        val list = getAllProjects().toMutableList()
        val removed = list.removeAll { it.id == projectId }
        if (!removed) return false

        saveProjectsList(list)
        if (getActiveProjectId() == projectId) {
            prefs.edit().remove(KEY_ACTIVE_PROJECT_ID).apply()
        }
        return true
    }

    fun setActiveProjectId(projectId: String?) {
        if (projectId.isNullOrBlank()) {
            prefs.edit().remove(KEY_ACTIVE_PROJECT_ID).apply()
        } else {
            prefs.edit().putString(KEY_ACTIVE_PROJECT_ID, projectId).apply()
        }
    }

    fun getActiveProjectId(): String? {
        return prefs.getString(KEY_ACTIVE_PROJECT_ID, null)
    }

    fun getActiveProject(): GitGifProject? {
        val activeId = getActiveProjectId() ?: return null
        return getAllProjects().firstOrNull { it.id == activeId && !it.isArchived }
    }

    // --- الطبيب الداخلي ---
    fun runInternalDoctor(forceRepair: Boolean = true): SelfHealingReport {
        val issues = mutableListOf<String>()
        val fixes = mutableListOf<String>()

        val rawScale = prefs.getFloat(KEY_FONT_SCALE, 1.0f)
        if (rawScale.isNaN() || rawScale.isInfinite() || rawScale < 0.85f || rawScale > 1.4f) {
            issues.add("قيمة حجم الخط خارج النطاق الآمن ($rawScale)")
            if (forceRepair) {
                prefs.edit().putFloat(KEY_FONT_SCALE, 1.0f).apply()
                fixes.add("تمت إعادة ضبط حجم الخط إلى القيمة الطبيعية الآمنة (1.0x)")
            }
        }

        val validThemes = setOf("أبيض", "رمادي", "داكن")
        val currentTheme = prefs.getString(KEY_THEME_MODE, "أبيض").orEmpty()
        if (currentTheme !in validThemes) {
            issues.add("قيمة ثيم غير معروفة أو فارغة ('$currentTheme')")
            if (forceRepair) {
                prefs.edit().putString(KEY_THEME_MODE, "أبيض").apply()
                fixes.add("تمت استعادة الثيم الافتراضي (أبيض)")
            }
        }

        val rawMemory = prefs.getString(KEY_MEMORY_ENTRIES, "[]").orEmpty()
        try {
            val arr = JSONArray(rawMemory)
            val cleanedList = mutableListOf<String>()
            var hadCorruptItem = false
            for (i in 0 until arr.length()) {
                val entry = arr.optString(i, "").trim()
                if (entry.isNotEmpty() && !cleanedList.contains(entry)) {
                    cleanedList.add(entry)
                } else if (entry.isEmpty()) {
                    hadCorruptItem = true
                }
            }
            if (hadCorruptItem && forceRepair) {
                issues.add("وجود مدخلات فارغة أو مكررة في الذاكرة المحلية")
                saveMemoryList(cleanedList)
                fixes.add("تم تنظيف وتنظيم سجل الذاكرة المحلية (${cleanedList.size} عنصر سليم)")
            }
        } catch (_: Exception) {
            issues.add("تلف في بنية بيانات الذاكرة المحلية")
            if (forceRepair) {
                prefs.edit().putString(KEY_MEMORY_ENTRIES, "[]").apply()
                fixes.add("تمت إعادة تهيئة ملف الذاكرة المحلية بأمان دون تعطيل التطبيق")
            }
        }

        val rawProjects = prefs.getString(KEY_PROJECTS_JSON, "[]").orEmpty()
        var repairedProjects: List<GitGifProject>? = null
        try {
            val arr = JSONArray(rawProjects)
            val validProjects = mutableListOf<GitGifProject>()
            var hadInvalidProject = false
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i)
                val id = obj?.optString("id").orEmpty().trim()
                val title = obj?.optString("title").orEmpty().trim()
                if (id.isNotEmpty() && title.isNotEmpty()) {
                    validProjects.add(
                        GitGifProject(
                            id = id,
                            title = title,
                            description = obj?.optString("description").orEmpty(),
                            notes = obj?.optString("notes").orEmpty(),
                            isArchived = obj?.optBoolean("isArchived", false) ?: false,
                            updatedAt = obj?.optLong("updatedAt", System.currentTimeMillis())
                                ?: System.currentTimeMillis()
                        )
                    )
                } else {
                    hadInvalidProject = true
                }
            }
            if (hadInvalidProject && forceRepair) {
                issues.add("العثور على سجل مشروع غير مكتمل أو تالف")
                saveProjectsList(validProjects)
                repairedProjects = validProjects
                fixes.add("تمت إزالة السجلات التالفة وحفظ ${validProjects.size} مشروعاً سليماً")
            }
        } catch (_: Exception) {
            issues.add("تلف في قاعدة بيانات المشاريع المحلية")
            if (forceRepair) {
                prefs.edit().putString(KEY_PROJECTS_JSON, "[]").apply()
                repairedProjects = emptyList()
                fixes.add("تمت إعادة بناء مخزن المشاريع المحلية لضمان استمرارية العمل")
            }
        }

        val activeId = getActiveProjectId()
        if (activeId != null) {
            val currentList = repairedProjects ?: getAllProjects()
            val activeProject = currentList.firstOrNull { it.id == activeId }
            if (activeProject == null || activeProject.isArchived) {
                issues.add("المشروع النشط المسجل غير موجود أو مؤرشف")
                if (forceRepair) {
                    setActiveProjectId(null)
                    fixes.add("تمت إزالة الربط المعلّق بالمشروع النشط ومنع أي تعارض")
                }
            }
        }

        val report = SelfHealingReport(
            checkedAtMillis = System.currentTimeMillis(),
            detectedIssues = issues,
            appliedFixes = fixes,
            isHealthyNow = true
        )
        saveLastDoctorReport(report)
        return report
    }

    private fun saveLastDoctorReport(report: SelfHealingReport) {
        val json = JSONObject().apply {
            put("checkedAtMillis", report.checkedAtMillis)
            put("issuesCount", report.detectedIssues.size)
            put("fixesCount", report.appliedFixes.size)
            put("summary", report.toReadableSummary())
        }
        prefs.edit().putString(KEY_LAST_DOCTOR_REPORT, json.toString()).apply()
    }

    fun getLastDoctorReportSummary(): String {
        val raw = prefs.getString(KEY_LAST_DOCTOR_REPORT, null) ?: return "لم يتم تشغيل الطبيب الداخلي بعد."
        return try {
            JSONObject(raw).optString("summary", "لا يوجد تقرير متاح.")
        } catch (_: Exception) {
            "تعذر قراءة التقرير السابق."
        }
    }

    // --- نظام الموافقة الصريحة ---
    fun setPendingApproval(action: PendingApprovalAction) {
        val json = JSONObject().apply {
            put("actionId", action.actionId)
            put("actionType", action.actionType)
            put("summary", action.summary)
            put("payload", action.payload)
            put("createdAtMillis", action.createdAtMillis)
        }
        prefs.edit().putString(KEY_PENDING_APPROVAL, json.toString()).apply()
    }

    fun getPendingApproval(): PendingApprovalAction? {
        val raw = prefs.getString(KEY_PENDING_APPROVAL, null) ?: return null
        return try {
            val obj = JSONObject(raw)
            val actionId = obj.optString("actionId")
            val actionType = obj.optString("actionType")
            val summary = obj.optString("summary")
            if (actionId.isBlank() || actionType.isBlank()) null
            else PendingApprovalAction(
                actionId = actionId,
                actionType = actionType,
                summary = summary,
                payload = obj.optString("payload"),
                createdAtMillis = obj.optLong("createdAtMillis", System.currentTimeMillis())
            )
        } catch (_: Exception) {
            null
        }
    }

    fun clearPendingApproval() {
        prefs.edit().remove(KEY_PENDING_APPROVAL).apply()
    }

    fun isExplicitApprovalText(input: String): Boolean {
        val normalized = input.trim().lowercase(Locale.ROOT)
        if (normalized.isEmpty()) return false
        val approvalTokens = listOf(
            "موافق", "موافقة", "أوافق", "اوافق", "نعم", "تم", "نفذ", "ينفذ",
            "تمام", "اوكي", "ok", "okay", "yes", "اي", "إي", "ايوه", "أجل", "اجل", "صح"
        )
        return approvalTokens.any { token ->
            normalized == token ||
                normalized.startsWith("$token ") ||
                normalized.endsWith(" $token") ||
                normalized.contains(" $token ")
        }
    }

    fun isExplicitRejectionText(input: String): Boolean {
        val normalized = input.trim().lowercase(Locale.ROOT)
        if (normalized.isEmpty()) return false
        val rejectTokens = listOf(
            "لا", "رفض", "ارفض", "إلغاء", "الغاء", "الغي", "ألغ", "تراجع", "no", "cancel"
        )
        return rejectTokens.any { token ->
            normalized == token ||
                normalized.startsWith("$token ") ||
                normalized.endsWith(" $token") ||
                normalized.contains(" $token ")
        }
    }

    fun ensureFreeExecutionAndBuildPolicy() {
        val policyText = "مجاني التنفيذ والبناء بالكامل (Free Execution & Full Build)"
        prefs.edit().putBoolean(KEY_FREE_BUILD_EXECUTION, true).apply()
        addMemoryEntry(policyText)
    }

    fun isFreeExecutionAndBuildEnabled(): Boolean {
        return prefs.getBoolean(KEY_FREE_BUILD_EXECUTION, true)
    }

    // --- وحدات التطوير والمهارات ---
    fun getAssistantExtensions(): List<AssistantExtensionModule> {
        val raw = prefs.getString(KEY_ASSISTANT_EXTENSIONS, "[]") ?: "[]"
        return try {
            val arr = JSONArray(raw)
            val list = mutableListOf<AssistantExtensionModule>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id")
                val name = obj.optString("name")
                val rule = obj.optString("instructionRule")
                if (id.isNotBlank() && name.isNotBlank() && rule.isNotBlank()) {
                    list.add(
                        AssistantExtensionModule(
                            id = id,
                            name = name,
                            category = obj.optString("category", "مهارة مطوّرة"),
                            instructionRule = rule,
                            triggerKeyword = obj.optString("triggerKeyword", ""),
                            enabled = obj.optBoolean("enabled", true),
                            updatedAt = obj.optLong("updatedAt", System.currentTimeMillis())
                        )
                    )
                }
            }
            list.sortedByDescending { it.updatedAt }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun saveAssistantExtensions(extensions: List<AssistantExtensionModule>) {
        val arr = JSONArray()
        extensions.forEach { ext ->
            arr.put(
                JSONObject().apply {
                    put("id", ext.id)
                    put("name", ext.name)
                    put("category", ext.category)
                    put("instructionRule", ext.instructionRule)
                    put("triggerKeyword", ext.triggerKeyword)
                    put("enabled", ext.enabled)
                    put("updatedAt", ext.updatedAt)
                }
            )
        }
        prefs.edit().putString(KEY_ASSISTANT_EXTENSIONS, arr.toString()).apply()
    }

    fun upsertAssistantExtension(
        name: String,
        instructionRule: String,
        category: String = "تطوير عبر المساعد",
        triggerKeyword: String = ""
    ): AssistantExtensionModule? {
        val cleanName = name.trim()
        val cleanRule = instructionRule.trim()
        if (cleanName.isEmpty() || cleanRule.isEmpty()) return null

        val list = getAssistantExtensions().toMutableList()
        val existingIdx = list.indexOfFirst { it.name.equals(cleanName, ignoreCase = true) }
        val module = if (existingIdx >= 0) {
            val prev = list[existingIdx]
            prev.copy(
                category = category.trim().ifEmpty { prev.category },
                instructionRule = cleanRule,
                triggerKeyword = triggerKeyword.trim().ifEmpty { prev.triggerKeyword },
                enabled = true,
                updatedAt = System.currentTimeMillis()
            ).also { list[existingIdx] = it }
        } else {
            AssistantExtensionModule(
                id = "ext_${System.currentTimeMillis()}",
                name = cleanName,
                category = category.trim().ifEmpty { "تطوير عبر المساعد" },
                instructionRule = cleanRule,
                triggerKeyword = triggerKeyword.trim(),
                enabled = true,
                updatedAt = System.currentTimeMillis()
            ).also { list.add(0, it) }
        }

        saveAssistantExtensions(list)
        addMemoryEntry("وحدة مطوّرة عبر المساعد [${module.name}]: ${module.instructionRule}")
        return module
    }

    fun toggleAssistantExtension(extensionId: String): Boolean {
        val list = getAssistantExtensions().toMutableList()
        val idx = list.indexOfFirst { it.id == extensionId }
        if (idx == -1) return false
        val item = list[idx]
        list[idx] = item.copy(enabled = !item.enabled, updatedAt = System.currentTimeMillis())
        saveAssistantExtensions(list)
        return true
    }

    fun deleteAssistantExtension(extensionId: String): Boolean {
        val list = getAssistantExtensions().toMutableList()
        val removed = list.removeAll { it.id == extensionId }
        if (!removed) return false
        saveAssistantExtensions(list)
        return true
    }

    fun findMatchingExtension(userMessage: String): AssistantExtensionModule? {
        val lower = userMessage.trim().lowercase(Locale.ROOT)
        if (lower.isEmpty()) return null
        return getAssistantExtensions().firstOrNull { ext ->
            ext.enabled && ext.triggerKeyword.isNotBlank() &&
                lower.contains(ext.triggerKeyword.trim().lowercase(Locale.ROOT))
        }
    }

    fun getEngineStatusSummary(): String {
        val memoriesCount = getMemoryEntries().size
        val extensionsCount = getAssistantExtensions().size
        val hasInstructions = getCustomInstructions().isNotBlank()
        val info = JSONObject().apply {
            put("engine", "SDT Private Core")
            put("freeExecutionAndBuild", isFreeExecutionAndBuildEnabled())
            put("theme", getThemeMode())
            put("fontScale", getFontScale())
            put("gender", getAssistantGender())
            put("style", getAssistantStyle())
            put("hasCustomInstructions", hasInstructions)
            put("memoryEntriesCount", memoriesCount)
            put("assistantExtensionsCount", extensionsCount)
        }
        return info.toString(2)
    }
}
