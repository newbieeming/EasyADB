package me.newbieeming.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

fun builtInTokensFor(preset: ThemePreset, dark: Boolean): DesktopTokens = when (preset) {
    ThemePreset.PrecisionRuled -> if (dark) {
        DesktopTokens(
            themeId = preset.name,
            isDark = true,
            canvas = Color(0xFF1B1B19),
            chrome = Color(0xFF22211F),
            panel = Color(0xFF201F1D),
            card = Color(0xFF262522),
            controlFill = Color(0xFF2E2D29),
            rule = Color(0xFF3A3833),
            ink = Color(0xFFF3F0E9),
            muted = Color(0xFFA8A39A),
            accent = Color(0xFFEE7056),
            onAccent = Color(0xFFFFFFFF),
            accentSoft = Color(0xFF3B241E),
            statusOnline = Color(0xFF4ADE80),
            statusOnlineSoft = Color(0xFF1B3426),
            statusWarn = Color(0xFFF5B041),
            statusWarnSoft = Color(0xFF362916),
            statusDanger = Color(0xFFF46E5D),
            statusDangerSoft = Color(0xFF3A201E),
            fileIcons = FileIconPalette(
                folder = Color(0xFFE8A85A),
                apk = Color(0xFF6DD49A),
                image = Color(0xFFEE8268),
                media = Color(0xFFE88AA3),
                archive = Color(0xFFDFAC5C),
                code = Color(0xFF66C9BE),
                document = Color(0xFF8FB0DE),
                log = Color(0xFFB0AAA0),
                favorite = Color(0xFFF4C152)
            ),
            controlRadius = 6.dp,
            surfaceRadius = 10.dp
        )
    } else {
        DesktopTokens(
            themeId = preset.name,
            isDark = false,
            canvas = Color(0xFFF8F6F1),
            chrome = Color(0xFFEFECE5),
            panel = Color(0xFFF2EFE8),
            card = Color(0xFFFFFFFF),
            controlFill = Color(0xFFF5F2EB),
            rule = Color(0xFFDCD7CC),
            ink = Color(0xFF1A1917),
            muted = Color(0xFF68635A),
            accent = Color(0xFFD14B34),
            onAccent = Color(0xFFFFFFFF),
            accentSoft = Color(0xFFF9E6E2),
            statusOnline = Color(0xFF15803D),
            statusOnlineSoft = Color(0xFFE2F5E9),
            statusWarn = Color(0xFFB45309),
            statusWarnSoft = Color(0xFFFEF3C7),
            statusDanger = Color(0xFFDC2626),
            statusDangerSoft = Color(0xFFFEECEB),
            fileIcons = FileIconPalette(
                folder = Color(0xFFC97A2B),
                apk = Color(0xFF2B8A56),
                image = Color(0xFFC84B31),
                media = Color(0xFFB84366),
                archive = Color(0xFFB4691E),
                code = Color(0xFF1A8479),
                document = Color(0xFF476DA3),
                log = Color(0xFF736D63),
                favorite = Color(0xFFD48806)
            ),
            controlRadius = 6.dp,
            surfaceRadius = 10.dp
        )
    }

    ThemePreset.ObsidianBlue -> if (dark) {
        DesktopTokens(
            themeId = preset.name,
            isDark = true,
            canvas = Color(0xFF14141A),
            chrome = Color(0xFF1B1B23),
            panel = Color(0xFF191921),
            card = Color(0xFF20202A),
            controlFill = Color(0xFF282836),
            rule = Color(0xFF333244),
            ink = Color(0xFFECEAF5),
            muted = Color(0xFF9E9BB0),
            accent = Color(0xFF5694FF),
            onAccent = Color(0xFFFFFFFF),
            accentSoft = Color(0xFF21314F),
            statusOnline = Color(0xFF34D399),
            statusOnlineSoft = Color(0xFF17302A),
            statusWarn = Color(0xFFF59E0B),
            statusWarnSoft = Color(0xFF302615),
            statusDanger = Color(0xFFF87171),
            statusDangerSoft = Color(0xFF341E23),
            fileIcons = FileIconPalette(
                folder = Color(0xFF5BA4FF),
                apk = Color(0xFF34D399),
                image = Color(0xFFA78BFA),
                media = Color(0xFFF472B6),
                archive = Color(0xFFFBBF24),
                code = Color(0xFF38BDF8),
                document = Color(0xFF818CF8),
                log = Color(0xFF9CA3B8),
                favorite = Color(0xFFFACC15)
            ),
            controlRadius = 8.dp,
            surfaceRadius = 12.dp
        )
    } else {
        DesktopTokens(
            themeId = preset.name,
            isDark = false,
            canvas = Color(0xFFF6F7FA),
            chrome = Color(0xFFECEFF5),
            panel = Color(0xFFF0F2F7),
            card = Color(0xFFFFFFFF),
            controlFill = Color(0xFFF3F5FA),
            rule = Color(0xFFDCE0EB),
            ink = Color(0xFF181A24),
            muted = Color(0xFF5D6275),
            accent = Color(0xFF2563EB),
            onAccent = Color(0xFFFFFFFF),
            accentSoft = Color(0xFFE4EDFE),
            statusOnline = Color(0xFF16A34A),
            statusOnlineSoft = Color(0xFFE3F7EA),
            statusWarn = Color(0xFFD97706),
            statusWarnSoft = Color(0xFFFEF3C7),
            statusDanger = Color(0xFFDC2626),
            statusDangerSoft = Color(0xFFFEECEC),
            fileIcons = FileIconPalette(
                folder = Color(0xFF2563EB),
                apk = Color(0xFF16A34A),
                image = Color(0xFF7C3AED),
                media = Color(0xFFDB2777),
                archive = Color(0xFFD97706),
                code = Color(0xFF0284C7),
                document = Color(0xFF4F46E5),
                log = Color(0xFF64748B),
                favorite = Color(0xFFCA8A04)
            ),
            controlRadius = 8.dp,
            surfaceRadius = 12.dp
        )
    }

    ThemePreset.TransitIndigo -> if (dark) {
        DesktopTokens(
            themeId = preset.name,
            isDark = true,
            canvas = Color(0xFF101622),
            chrome = Color(0xFF161E2E),
            panel = Color(0xFF141C2A),
            card = Color(0xFF1A2436),
            controlFill = Color(0xFF212E44),
            rule = Color(0xFF2A3954),
            ink = Color(0xFFECF2FA),
            muted = Color(0xFF8FA1BD),
            accent = Color(0xFF2DD4BF),
            onAccent = Color(0xFF082220),
            accentSoft = Color(0xFF173536),
            statusOnline = Color(0xFF34D399),
            statusOnlineSoft = Color(0xFF15322A),
            statusWarn = Color(0xFFF59E0B),
            statusWarnSoft = Color(0xFF2E2514),
            statusDanger = Color(0xFFF87171),
            statusDangerSoft = Color(0xFF321D24),
            fileIcons = FileIconPalette(
                folder = Color(0xFF2DD4BF),
                apk = Color(0xFF4ADE80),
                image = Color(0xFF60A5FA),
                media = Color(0xFFFB7185),
                archive = Color(0xFFF59E0B),
                code = Color(0xFF22D3EE),
                document = Color(0xFF93A8F4),
                log = Color(0xFF8FA3BF),
                favorite = Color(0xFFFBBF24)
            ),
            controlRadius = 7.dp,
            surfaceRadius = 10.dp
        )
    } else {
        DesktopTokens(
            themeId = preset.name,
            isDark = false,
            canvas = Color(0xFFF2F6FA),
            chrome = Color(0xFFE6EDF5),
            panel = Color(0xFFEBF1F8),
            card = Color(0xFFFFFFFF),
            controlFill = Color(0xFFF1F5FA),
            rule = Color(0xFFCFD9E6),
            ink = Color(0xFF0F172A),
            muted = Color(0xFF55657D),
            accent = Color(0xFF059669),
            onAccent = Color(0xFFFFFFFF),
            accentSoft = Color(0xFFDCF5EC),
            statusOnline = Color(0xFF059669),
            statusOnlineSoft = Color(0xFFDCF5EC),
            statusWarn = Color(0xFFD97706),
            statusWarnSoft = Color(0xFFFEF3C7),
            statusDanger = Color(0xFFDC2626),
            statusDangerSoft = Color(0xFFFEECEC),
            fileIcons = FileIconPalette(
                folder = Color(0xFF0D9488),
                apk = Color(0xFF15803D),
                image = Color(0xFF2563EB),
                media = Color(0xFFE11D48),
                archive = Color(0xFFD97706),
                code = Color(0xFF0891B2),
                document = Color(0xFF4338CA),
                log = Color(0xFF52657D),
                favorite = Color(0xFFD97706)
            ),
            controlRadius = 7.dp,
            surfaceRadius = 10.dp
        )
    }

    ThemePreset.TitaniumMono -> if (dark) {
        DesktopTokens(
            themeId = preset.name,
            isDark = true,
            canvas = Color(0xFF121315),
            chrome = Color(0xFF181A1D),
            panel = Color(0xFF16171A),
            card = Color(0xFF1E2024),
            controlFill = Color(0xFF272A30),
            rule = Color(0xFF343841),
            ink = Color(0xFFF2F4F7),
            muted = Color(0xFF9AA2AF),
            accent = Color(0xFFE4E7EC),
            onAccent = Color(0xFF121315),
            accentSoft = Color(0xFF2C3038),
            statusOnline = Color(0xFF3FD08B),
            statusOnlineSoft = Color(0xFF153024),
            statusWarn = Color(0xFFEAB308),
            statusWarnSoft = Color(0xFF302812),
            statusDanger = Color(0xFFF16A6A),
            statusDangerSoft = Color(0xFF371E20),
            fileIcons = FileIconPalette(
                folder = Color(0xFFC8CED8),
                apk = Color(0xFF5CD69C),
                image = Color(0xFF94A3B8),
                media = Color(0xFFD49BAE),
                archive = Color(0xFFD6B46C),
                code = Color(0xFF7CC4E0),
                document = Color(0xFF9FB0CC),
                log = Color(0xFF8F98A6),
                favorite = Color(0xFFEAB308)
            ),
            controlRadius = 6.dp,
            surfaceRadius = 10.dp
        )
    } else {
        DesktopTokens(
            themeId = preset.name,
            isDark = false,
            canvas = Color(0xFFF5F6F8),
            chrome = Color(0xFFEBEDF0),
            panel = Color(0xFFF0F2F4),
            card = Color(0xFFFFFFFF),
            controlFill = Color(0xFFF1F3F6),
            rule = Color(0xFFD6DBE2),
            ink = Color(0xFF14161A),
            muted = Color(0xFF5C6470),
            accent = Color(0xFF1E2229),
            onAccent = Color(0xFFFFFFFF),
            accentSoft = Color(0xFFE2E6EC),
            statusOnline = Color(0xFF137538),
            statusOnlineSoft = Color(0xFFE6F6EC),
            statusWarn = Color(0xFFB45309),
            statusWarnSoft = Color(0xFFFEF3C7),
            statusDanger = Color(0xFFC82626),
            statusDangerSoft = Color(0xFFFDECEC),
            fileIcons = FileIconPalette(
                folder = Color(0xFF3B4250),
                apk = Color(0xFF15803D),
                image = Color(0xFF526074),
                media = Color(0xFFA34565),
                archive = Color(0xFF9E6B14),
                code = Color(0xFF1E6E8C),
                document = Color(0xFF45597A),
                log = Color(0xFF646D7A),
                favorite = Color(0xFFCA8A04)
            ),
            controlRadius = 6.dp,
            surfaceRadius = 10.dp
        )
    }

    ThemePreset.NordicMist -> if (dark) {
        DesktopTokens(
            themeId = preset.name,
            isDark = true,
            canvas = Color(0xFF171B21),
            chrome = Color(0xFF1D222A),
            panel = Color(0xFF1B2027),
            card = Color(0xFF222832),
            controlFill = Color(0xFF2A313D),
            rule = Color(0xFF36404F),
            ink = Color(0xFFEBF0F6),
            muted = Color(0xFF99A6B8),
            accent = Color(0xFF7CC2DC),
            onAccent = Color(0xFF0D1C24),
            accentSoft = Color(0xFF1D313C),
            statusOnline = Color(0xFF58CF95),
            statusOnlineSoft = Color(0xFF173228),
            statusWarn = Color(0xFFE8B85A),
            statusWarnSoft = Color(0xFF332B19),
            statusDanger = Color(0xFFED7272),
            statusDangerSoft = Color(0xFF382024),
            fileIcons = FileIconPalette(
                folder = Color(0xFF7CC2DC),
                apk = Color(0xFF58CF95),
                image = Color(0xFF8FAEE8),
                media = Color(0xFFD98AA8),
                archive = Color(0xFFE5B869),
                code = Color(0xFF6AD0D0),
                document = Color(0xFF9AAFD4),
                log = Color(0xFF8D9BAE),
                favorite = Color(0xFFECC25A)
            ),
            controlRadius = 5.dp,
            surfaceRadius = 9.dp
        )
    } else {
        DesktopTokens(
            themeId = preset.name,
            isDark = false,
            canvas = Color(0xFFF4F7FA),
            chrome = Color(0xFFE8EEF4),
            panel = Color(0xFFEDF2F7),
            card = Color(0xFFFFFFFF),
            controlFill = Color(0xFFEFF4F8),
            rule = Color(0xFFD1DCE6),
            ink = Color(0xFF16202A),
            muted = Color(0xFF556575),
            accent = Color(0xFF246680),
            onAccent = Color(0xFFFFFFFF),
            accentSoft = Color(0xFFE2F0F6),
            statusOnline = Color(0xFF157A48),
            statusOnlineSoft = Color(0xFFE2F5EB),
            statusWarn = Color(0xFFA65A0A),
            statusWarnSoft = Color(0xFFFEF3D6),
            statusDanger = Color(0xFFC52B33),
            statusDangerSoft = Color(0xFFFDECEE),
            fileIcons = FileIconPalette(
                folder = Color(0xFF246680),
                apk = Color(0xFF157A48),
                image = Color(0xFF3E66A8),
                media = Color(0xFFA63F68),
                archive = Color(0xFFA66A14),
                code = Color(0xFF187A82),
                document = Color(0xFF455D8C),
                log = Color(0xFF5C6D80),
                favorite = Color(0xFFC27B0A)
            ),
            controlRadius = 5.dp,
            surfaceRadius = 9.dp
        )
    }

    ThemePreset.KyotoSage -> if (dark) {
        DesktopTokens(
            themeId = preset.name,
            isDark = true,
            canvas = Color(0xFF151916),
            chrome = Color(0xFF1B201C),
            panel = Color(0xFF191E1A),
            card = Color(0xFF212722),
            controlFill = Color(0xFF29302A),
            rule = Color(0xFF363F38),
            ink = Color(0xFFEDF2EC),
            muted = Color(0xFF9DA89E),
            accent = Color(0xFF7AC495),
            onAccent = Color(0xFF0D1F14),
            accentSoft = Color(0xFF1E3326),
            statusOnline = Color(0xFF68D38D),
            statusOnlineSoft = Color(0xFF173221),
            statusWarn = Color(0xFFE5B756),
            statusWarnSoft = Color(0xFF332B18),
            statusDanger = Color(0xFFEB7268),
            statusDangerSoft = Color(0xFF38201E),
            fileIcons = FileIconPalette(
                folder = Color(0xFF88C999),
                apk = Color(0xFF68D38D),
                image = Color(0xFFD99B78),
                media = Color(0xFFD48A9A),
                archive = Color(0xFFDFB868),
                code = Color(0xFF6EC4B8),
                document = Color(0xFF8FB0C9),
                log = Color(0xFF929E94),
                favorite = Color(0xFFE5BD58)
            ),
            controlRadius = 7.dp,
            surfaceRadius = 11.dp
        )
    } else {
        DesktopTokens(
            themeId = preset.name,
            isDark = false,
            canvas = Color(0xFFF5F7F4),
            chrome = Color(0xFFEAEFE8),
            panel = Color(0xFFEFF3ED),
            card = Color(0xFFFFFFFF),
            controlFill = Color(0xFFF0F4EE),
            rule = Color(0xFFD3DCD0),
            ink = Color(0xFF19211B),
            muted = Color(0xFF58665B),
            accent = Color(0xFF2B6B46),
            onAccent = Color(0xFFFFFFFF),
            accentSoft = Color(0xFFE3F2E8),
            statusOnline = Color(0xFF1C7A43),
            statusOnlineSoft = Color(0xFFE3F5EA),
            statusWarn = Color(0xFFA35A0A),
            statusWarnSoft = Color(0xFFFEF3D6),
            statusDanger = Color(0xFFC42B2B),
            statusDangerSoft = Color(0xFFFDECEC),
            fileIcons = FileIconPalette(
                folder = Color(0xFF2B6B46),
                apk = Color(0xFF1C7A43),
                image = Color(0xFFA85B32),
                media = Color(0xFFA3435B),
                archive = Color(0xFFA36E16),
                code = Color(0xFF1C7D72),
                document = Color(0xFF3E6685),
                log = Color(0xFF5E6B60),
                favorite = Color(0xFFBD7A0A)
            ),
            controlRadius = 7.dp,
            surfaceRadius = 11.dp
        )
    }

    ThemePreset.VelvetHolly -> if (dark) {
        DesktopTokens(
            themeId = preset.name,
            isDark = true,
            canvas = Color(0xFF181112),
            chrome = Color(0xFF201618),
            panel = Color(0xFF1D1416),
            card = Color(0xFF261B1D),
            controlFill = Color(0xFF312326),
            rule = Color(0xFF433034),
            ink = Color(0xFFF6F0E8),
            muted = Color(0xFFB4A4A0),
            accent = Color(0xFF4AD28F),
            onAccent = Color(0xFF072115),
            accentSoft = Color(0xFF173324),
            statusOnline = Color(0xFF58DCA0),
            statusOnlineSoft = Color(0xFF153225),
            statusWarn = Color(0xFFF2C65E),
            statusWarnSoft = Color(0xFF352B15),
            statusDanger = Color(0xFFF27368),
            statusDangerSoft = Color(0xFF3E1E1E),
            fileIcons = FileIconPalette(
                folder = Color(0xFFF2C65E),
                apk = Color(0xFF58DCA0),
                image = Color(0xFFF27368),
                media = Color(0xFFE88AA8),
                archive = Color(0xFFE4B25E),
                code = Color(0xFF64D0BF),
                document = Color(0xFFA3B9DB),
                log = Color(0xFFA89A96),
                favorite = Color(0xFFF5CB64)
            ),
            controlRadius = 7.dp,
            surfaceRadius = 11.dp,
            atmosphere = ThemeAtmosphere(
                backdrop = ThemeBackdropSpec(
                    source = ThemeAssetSource.Classpath(
                        resourcePath = "theme/backdrop/velvet_holly_dark.png",
                        exportAssetPath = "assets/backdrop_dark.png"
                    ),
                    alpha = 0.68f
                ),
                ambientGlow = ThemeAmbientGlowSpec(
                    primary = Color(0xFFC9343E),
                    secondary = Color(0xFF2FA36A),
                    alpha = 0.16f
                ),
                decorPreset = ThemeDecorPreset.Christmas,
                tabBadge = ThemeTabBadgeSpec(preset = ThemeTabBadgePreset.SantaHat),
                divider = ThemeDividerSpec(
                    shimmerColor = Color(0xFFF2C65E),
                    secondaryColor = Color(0xFF4AD28F),
                    ornament = ThemeDividerOrnament.Holly,
                    ornamentColor = Color(0xFFE0525A)
                ),
                okHalo = ThemeOkHaloSpec(enabled = true, ringColor = Color(0xFFF2C65E)),
                progressSpark = ThemeProgressSparkSpec(enabled = true, highlightColor = Color(0xFF85ECB8))
            )
        )
    } else {
        DesktopTokens(
            themeId = preset.name,
            isDark = false,
            canvas = Color(0xFFF6F1EC),
            chrome = Color(0xFFECE4DC),
            panel = Color(0xFFF0EAE3),
            card = Color(0xFFFCF9F5),
            controlFill = Color(0xFFEEE6DD),
            rule = Color(0xFFDACDC0),
            ink = Color(0xFF241918),
            muted = Color(0xFF63524E),
            accent = Color(0xFFB32028),
            onAccent = Color(0xFFFFFFFF),
            accentSoft = Color(0xFFF6DFE1),
            statusOnline = Color(0xFF1A6F46),
            statusOnlineSoft = Color(0xFFDEEFE6),
            statusWarn = Color(0xFF8E5B08),
            statusWarnSoft = Color(0xFFFAF0D8),
            statusDanger = Color(0xFFB81D24),
            statusDangerSoft = Color(0xFFF9DFE0),
            fileIcons = FileIconPalette(
                folder = Color(0xFF1A6F46),
                apk = Color(0xFF167A4B),
                image = Color(0xFFB32028),
                media = Color(0xFFA43A5E),
                archive = Color(0xFF9C6510),
                code = Color(0xFF1A7872),
                document = Color(0xFF44628A),
                log = Color(0xFF695A56),
                favorite = Color(0xFFBA820A)
            ),
            controlRadius = 7.dp,
            surfaceRadius = 11.dp,
            atmosphere = ThemeAtmosphere(
                backdrop = ThemeBackdropSpec(
                    source = ThemeAssetSource.Classpath(
                        resourcePath = "theme/backdrop/velvet_holly_light.png",
                        exportAssetPath = "assets/backdrop_light.png"
                    ),
                    alpha = 0.48f
                ),
                ambientGlow = ThemeAmbientGlowSpec(
                    primary = Color(0xFFB32028),
                    secondary = Color(0xFF1A6F46),
                    alpha = 0.08f
                ),
                decorPreset = ThemeDecorPreset.Christmas,
                tabBadge = ThemeTabBadgeSpec(preset = ThemeTabBadgePreset.SantaHat),
                divider = ThemeDividerSpec(
                    shimmerColor = Color(0xFFBA820A),
                    secondaryColor = Color(0xFF1A6F46),
                    ornament = ThemeDividerOrnament.Holly,
                    ornamentColor = Color(0xFFB32028)
                ),
                okHalo = ThemeOkHaloSpec(enabled = true, ringColor = Color(0xFFBA820A)),
                progressSpark = ThemeProgressSparkSpec(enabled = true, highlightColor = Color(0xFFE0525A))
            )
        )
    }

    ThemePreset.NewYearGala -> if (dark) {
        DesktopTokens(
            themeId = preset.name,
            isDark = true,
            canvas = Color(0xFF111521),
            chrome = Color(0xFF161C2C),
            panel = Color(0xFF151B2A),
            card = Color(0xFF1B2235),
            controlFill = Color(0xFF242D45),
            rule = Color(0xFF313C5A),
            ink = Color(0xFFF4F1EA),
            muted = Color(0xFFA3ADC4),
            accent = Color(0xFFE8BA5A),
            onAccent = Color(0xFF1E1605),
            accentSoft = Color(0xFF342C1B),
            statusOnline = Color(0xFF4FD1A0),
            statusOnlineSoft = Color(0xFF153229),
            statusWarn = Color(0xFFF2B84B),
            statusWarnSoft = Color(0xFF352B17),
            statusDanger = Color(0xFFF0737B),
            statusDangerSoft = Color(0xFF391E26),
            fileIcons = FileIconPalette(
                folder = Color(0xFFE8BA5A),
                apk = Color(0xFF4FD1A0),
                image = Color(0xFF88A8EE),
                media = Color(0xFFE48AA8),
                archive = Color(0xFFE4AE5B),
                code = Color(0xFF64CBE0),
                document = Color(0xFF9AB0E0),
                log = Color(0xFF9AA5BD),
                favorite = Color(0xFFF5CA62)
            ),
            controlRadius = 6.dp,
            surfaceRadius = 12.dp,
            atmosphere = ThemeAtmosphere(
                backdrop = ThemeBackdropSpec(
                    source = ThemeAssetSource.Classpath(
                        resourcePath = "theme/backdrop/new_year_gala_dark.png",
                        exportAssetPath = "assets/backdrop_dark.png"
                    ),
                    alpha = 0.68f
                ),
                ambientGlow = ThemeAmbientGlowSpec(
                    primary = Color(0xFFE8BA5A),
                    secondary = Color(0xFF5A7AD8),
                    alpha = 0.16f
                ),
                decorPreset = ThemeDecorPreset.NewYear,
                tabBadge = ThemeTabBadgeSpec(preset = ThemeTabBadgePreset.Starburst),
                divider = ThemeDividerSpec(
                    shimmerColor = Color(0xFFE8BA5A),
                    secondaryColor = Color(0xFFE8BA5A),
                    ornament = ThemeDividerOrnament.Diamond,
                    ornamentColor = Color(0xFFE8BA5A)
                ),
                okHalo = ThemeOkHaloSpec(enabled = true, ringColor = Color(0xFFE8BA5A)),
                progressSpark = ThemeProgressSparkSpec(enabled = true, highlightColor = Color(0xFFF7D98C))
            )
        )
    } else {
        DesktopTokens(
            themeId = preset.name,
            isDark = false,
            canvas = Color(0xFFEEF1F7),
            chrome = Color(0xFFE3E7F0),
            panel = Color(0xFFE7EBF3),
            card = Color(0xFFF8F9FC),
            controlFill = Color(0xFFE4E8F2),
            rule = Color(0xFFCBD2E0),
            ink = Color(0xFF161C2B),
            muted = Color(0xFF505A70),
            accent = Color(0xFF8B5A0E),
            onAccent = Color(0xFFFFFFFF),
            accentSoft = Color(0xFFF3E8D0),
            statusOnline = Color(0xFF14735B),
            statusOnlineSoft = Color(0xFFDCEDE8),
            statusWarn = Color(0xFF965608),
            statusWarnSoft = Color(0xFFF7EAD0),
            statusDanger = Color(0xFFB52338),
            statusDangerSoft = Color(0xFFF5DEE2),
            fileIcons = FileIconPalette(
                folder = Color(0xFF8B5A0E),
                apk = Color(0xFF14735B),
                image = Color(0xFF3B5EA8),
                media = Color(0xFFA63D68),
                archive = Color(0xFF9E6212),
                code = Color(0xFF15788C),
                document = Color(0xFF4B5D8C),
                log = Color(0xFF5E687D),
                favorite = Color(0xFFB27A0A)
            ),
            controlRadius = 6.dp,
            surfaceRadius = 12.dp,
            atmosphere = ThemeAtmosphere(
                backdrop = ThemeBackdropSpec(
                    source = ThemeAssetSource.Classpath(
                        resourcePath = "theme/backdrop/new_year_gala_light.png",
                        exportAssetPath = "assets/backdrop_light.png"
                    ),
                    alpha = 0.52f
                ),
                ambientGlow = ThemeAmbientGlowSpec(
                    primary = Color(0xFFD49E32),
                    secondary = Color(0xFF6B88C4),
                    alpha = 0.08f
                ),
                decorPreset = ThemeDecorPreset.NewYear,
                tabBadge = ThemeTabBadgeSpec(preset = ThemeTabBadgePreset.Starburst),
                divider = ThemeDividerSpec(
                    shimmerColor = Color(0xFFB88424),
                    secondaryColor = Color(0xFFB88424),
                    ornament = ThemeDividerOrnament.Diamond,
                    ornamentColor = Color(0xFFB88424)
                ),
                okHalo = ThemeOkHaloSpec(enabled = true, ringColor = Color(0xFF8B5A0E)),
                progressSpark = ThemeProgressSparkSpec(enabled = true, highlightColor = Color(0xFFD6A235))
            )
        )
    }
}

val builtInThemeDefinitions: List<ThemeDefinition> by lazy {
    ThemePreset.entries.map { preset ->
        ThemeDefinition(
            id = preset.name,
            name = preset.name,
            description = "",
            light = builtInTokensFor(preset, dark = false),
            dark = builtInTokensFor(preset, dark = true),
            isBuiltIn = true,
            builtInPreset = preset,
            badgeKey = preset.badgeKey,
            titleKey = preset.titleKey,
            descKey = preset.descKey
        )
    }
}

fun builtInThemeDefinition(preset: ThemePreset): ThemeDefinition =
    builtInThemeDefinitions.first { it.builtInPreset == preset }

fun builtInThemeById(id: String): ThemeDefinition? =
    builtInThemeDefinitions.firstOrNull { it.id == id }
