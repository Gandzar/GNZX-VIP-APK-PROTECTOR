package com.example.domain.model

enum class ProtectionCategory(val title: String, val isRequiredSingleSelect: Boolean = false) {
    WALL_PROTECTION("Wall Protection", isRequiredSingleSelect = true),
    RESOURCES_CONFUSING("Resources Confusing"),
    CONFIGURATION("Configuration"),
    ADVANCED_SETTINGS("Advanced Settings"),
    ANTI_DECOMPILE_EXTREME("Anti-Decompile Extreme (DEX & ARSC)"),
    PERFORMANCE_BOOST("Zero-Overhead & Performance Boost (+1-5% Speed)")
}

data class ProtectionOption(
    val id: String,
    val label: String,
    val category: ProtectionCategory,
    val isVip: Boolean
)

data class EnvironmentChecks(
    val checkEmulator: Boolean = false,
    val checkRoot: Boolean = false,
    val checkXposed: Boolean = false,
    val checkVpn: Boolean = false
)

data class ProtectionConfig(
    val envChecks: EnvironmentChecks = EnvironmentChecks(),
    val selectedWallOptionId: String = "wall_v1",
    val selectedResourceOptionId: String? = null,
    val selectedConfigOptionId: String? = null,
    val selectedAdvancedOptionId: String? = null,
    val selectedExtremeOptionId: String? = null,
    val selectedPerfOptionId: String? = null,
    val customToastText: String = "Protected by GNZX VIP PROTECTOR"
) {
    fun selectedOptionFor(category: ProtectionCategory): String? = when (category) {
        ProtectionCategory.WALL_PROTECTION -> selectedWallOptionId
        ProtectionCategory.RESOURCES_CONFUSING -> selectedResourceOptionId
        ProtectionCategory.CONFIGURATION -> selectedConfigOptionId
        ProtectionCategory.ADVANCED_SETTINGS -> selectedAdvancedOptionId
        ProtectionCategory.ANTI_DECOMPILE_EXTREME -> selectedExtremeOptionId
        ProtectionCategory.PERFORMANCE_BOOST -> selectedPerfOptionId
    }

    fun activeOptionsSummary(): List<String> {
        val list = mutableListOf<String>()
        ProtectionCatalog.findById(selectedWallOptionId)?.let { list.add(it.label) }
        selectedResourceOptionId?.let { ProtectionCatalog.findById(it)?.let { opt -> list.add(opt.label) } }
        selectedConfigOptionId?.let { ProtectionCatalog.findById(it)?.let { opt -> list.add(opt.label) } }
        selectedAdvancedOptionId?.let { ProtectionCatalog.findById(it)?.let { opt -> list.add(opt.label) } }
        selectedExtremeOptionId?.let { ProtectionCatalog.findById(it)?.let { opt -> list.add(opt.label) } }
        selectedPerfOptionId?.let { ProtectionCatalog.findById(it)?.let { opt -> list.add(opt.label) } }
        if (envChecks.checkEmulator) list.add("Check Emulator")
        if (envChecks.checkRoot) list.add("Check Root")
        if (envChecks.checkXposed) list.add("Check Xposed")
        if (envChecks.checkVpn) list.add("Check VPN")
        return list
    }
}

data class SelectedApkInfo(
    val uriString: String,
    val fileName: String,
    val sizeBytes: Long,
    val entryCount: Int,
    val dexCount: Int,
    val hasArsc: Boolean,
    val hasManifest: Boolean,
    val nativeLibCount: Int
)

enum class LogLevel {
    INFO,
    SUCCESS,
    WARN,
    ERROR,
    HEX
}

data class TerminalLogEntry(
    val timestamp: String,
    val level: LogLevel,
    val message: String
)

data class ProcessingResult(
    val outputFileName: String,
    val outputFilePath: String,
    val originalSizeBytes: Long,
    val protectedSizeBytes: Long,
    val dexChecksumsFixed: Int,
    val arscChunksPatched: Int,
    val zipalignEntries: Int,
    val appliedOptionsSummary: String,
    val signedScheme: String
)

object ProtectionCatalog {
    val allOptions: List<ProtectionOption> = listOf(
        // Wall Protection
        ProtectionOption("wall_v1", "Protection V1", ProtectionCategory.WALL_PROTECTION, isVip = false),
        ProtectionOption("wall_v2", "Protection V2", ProtectionCategory.WALL_PROTECTION, isVip = true),
        ProtectionOption("wall_v3", "Protection V3", ProtectionCategory.WALL_PROTECTION, isVip = true),
        ProtectionOption("wall_v4", "Protection V4", ProtectionCategory.WALL_PROTECTION, isVip = true),
        ProtectionOption("wall_360", "Protection 360加固", ProtectionCategory.WALL_PROTECTION, isVip = true),
        ProtectionOption("wall_kiwii", "Protection 几维安全", ProtectionCategory.WALL_PROTECTION, isVip = true),
        ProtectionOption("wall_ijm", "Protection 爱加密", ProtectionCategory.WALL_PROTECTION, isVip = true),
        ProtectionOption("wall_tencent", "Protection 腾讯加固", ProtectionCategory.WALL_PROTECTION, isVip = true),
        ProtectionOption("wall_bangcle", "Protection 梆梆加固", ProtectionCategory.WALL_PROTECTION, isVip = true),

        // Resources Confusing
        ProtectionOption("res_shrink", "Shrink Resources", ProtectionCategory.RESOURCES_CONFUSING, isVip = false),
        ProtectionOption("res_anim", "Shrink Anim", ProtectionCategory.RESOURCES_CONFUSING, isVip = true),
        ProtectionOption("res_drawable", "Shrink Drawable", ProtectionCategory.RESOURCES_CONFUSING, isVip = true),
        ProtectionOption("res_color", "Shrink Color", ProtectionCategory.RESOURCES_CONFUSING, isVip = true),
        ProtectionOption("res_layout", "Shrink Layout", ProtectionCategory.RESOURCES_CONFUSING, isVip = true),
        ProtectionOption("res_raw", "Shrink Raw", ProtectionCategory.RESOURCES_CONFUSING, isVip = true),
        ProtectionOption("res_font", "Shrink Font", ProtectionCategory.RESOURCES_CONFUSING, isVip = true),
        ProtectionOption("res_menu", "Shrink Menu", ProtectionCategory.RESOURCES_CONFUSING, isVip = true),
        ProtectionOption("res_mipmap", "Shrink Mipmap", ProtectionCategory.RESOURCES_CONFUSING, isVip = true),
        ProtectionOption("res_interpolator", "Shrink Interpolator", ProtectionCategory.RESOURCES_CONFUSING, isVip = true),
        ProtectionOption("res_navigation", "Shrink Navigation", ProtectionCategory.RESOURCES_CONFUSING, isVip = true),
        ProtectionOption("res_transition", "Shrink Transition", ProtectionCategory.RESOURCES_CONFUSING, isVip = true),
        ProtectionOption("res_xml", "Shrink XML", ProtectionCategory.RESOURCES_CONFUSING, isVip = true),
        ProtectionOption("res_xml_v1", "Shrink Resource XML V1", ProtectionCategory.RESOURCES_CONFUSING, isVip = true),
        ProtectionOption("res_xml_v2", "Shrink Resource XML V2", ProtectionCategory.RESOURCES_CONFUSING, isVip = true),

        // Configuration
        ProtectionOption("cfg_toast", "Add Custom Toast", ProtectionCategory.CONFIGURATION, isVip = false),
        ProtectionOption("cfg_httpcanary", "Detect HttpCanary", ProtectionCategory.CONFIGURATION, isVip = true),
        ProtectionOption("cfg_dialog_cancel", "Dialog Cancelable", ProtectionCategory.CONFIGURATION, isVip = true),
        ProtectionOption("cfg_emulator", "Detect Emulator", ProtectionCategory.CONFIGURATION, isVip = true),
        ProtectionOption("cfg_internet", "Check Internet", ProtectionCategory.CONFIGURATION, isVip = true),
        ProtectionOption("cfg_rm_vpn", "Remove Detect Vpn Proxy", ProtectionCategory.CONFIGURATION, isVip = true),
        ProtectionOption("cfg_rm_httpcanary", "Remove Detect HttpCanary", ProtectionCategory.CONFIGURATION, isVip = true),
        ProtectionOption("cfg_rm_bundle", "Remove Bundling Software", ProtectionCategory.CONFIGURATION, isVip = true),
        ProtectionOption("cfg_rm_update", "Remove Update AlertDialog", ProtectionCategory.CONFIGURATION, isVip = true),
        ProtectionOption("cfg_hide_root", "Hide Root", ProtectionCategory.CONFIGURATION, isVip = true),
        ProtectionOption("cfg_anti_ss", "Anti Screenshots", ProtectionCategory.CONFIGURATION, isVip = true),
        ProtectionOption("cfg_vpn", "Detect VPN Proxy", ProtectionCategory.CONFIGURATION, isVip = true),
        ProtectionOption("cfg_xposed", "Detect Xposed Framework", ProtectionCategory.CONFIGURATION, isVip = true),

        // Advanced Settings
        ProtectionOption("adv_login_v1", "Add Login Validate V1", ProtectionCategory.ADVANCED_SETTINGS, isVip = true),
        ProtectionOption("adv_login_v2", "Add Login Validate V2", ProtectionCategory.ADVANCED_SETTINGS, isVip = true),

        // Anti-Decompile Extreme (DEX & ARSC)
        ProtectionOption("ext_arsc_padding", "ARSC Header & Chunk Padding Poisoning", ProtectionCategory.ANTI_DECOMPILE_EXTREME, isVip = true),
        ProtectionOption("ext_arsc_nullbyte", "ARSC StringPool Null-Byte Overflow", ProtectionCategory.ANTI_DECOMPILE_EXTREME, isVip = true),
        ProtectionOption("ext_arsc_strip", "ARSC Resource Name Stripping", ProtectionCategory.ANTI_DECOMPILE_EXTREME, isVip = true),
        ProtectionOption("ext_fake_zip_enc", "Fake ZIP Encryption Flag (Bit 0)", ProtectionCategory.ANTI_DECOMPILE_EXTREME, isVip = true),
        ProtectionOption("ext_dex_illegal", "DEX Dead-Code & Illegal Opcode Injection", ProtectionCategory.ANTI_DECOMPILE_EXTREME, isVip = true),
        ProtectionOption("ext_dex_cff", "DEX Control Flow Flattening", ProtectionCategory.ANTI_DECOMPILE_EXTREME, isVip = true),
        ProtectionOption("ext_inmemory_dex", "InMemoryDexClassLoader Stub Packing", ProtectionCategory.ANTI_DECOMPILE_EXTREME, isVip = true),
        ProtectionOption("ext_jni_obf", "Native JNI Bridge Obfuscation", ProtectionCategory.ANTI_DECOMPILE_EXTREME, isVip = true),

        // Zero-Overhead & Performance Boost (+1-5% Speed)
        ProtectionOption("perf_baseline", "Baseline Profile Injection (ART AOT)", ProtectionCategory.PERFORMANCE_BOOST, isVip = true),
        ProtectionOption("perf_locality", "DEX Hot-Method Locality Ordering", ProtectionCategory.PERFORMANCE_BOOST, isVip = true),
        ProtectionOption("perf_zipalign", "Uncompressed ARSC & 4-Byte Zipalign", ProtectionCategory.PERFORMANCE_BOOST, isVip = true),
        ProtectionOption("perf_deadbranch", "Dead-Branch & Unreachable Trap (0 CPU Cost)", ProtectionCategory.PERFORMANCE_BOOST, isVip = true)
    )

    val byCategory: Map<ProtectionCategory, List<ProtectionOption>> =
        allOptions.groupBy { it.category }

    fun findById(id: String): ProtectionOption? = allOptions.firstOrNull { it.id == id }
}
